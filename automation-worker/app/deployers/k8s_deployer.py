import time
from typing import Any

from kubernetes import client, config as k8s_config
from kubernetes.client.rest import ApiException

from app.core.schemas import DeployJobPayload, ScaleJobPayload


class KubernetesDeployError(RuntimeError):
    """Raised when Kubernetes API reconciliation or health verification fails."""


class KubernetesDeployer:
    def __init__(self, in_cluster: bool = False):
        self.in_cluster = in_cluster

    def _get_clients(self) -> tuple[client.AppsV1Api, client.CoreV1Api]:
        try:
            if self.in_cluster:
                k8s_config.load_incluster_config()
            else:
                k8s_config.load_kube_config()
        except Exception as exc:
            raise KubernetesDeployError(
                f"KUBERNETES_CLUSTER_UNREACHABLE: Could not load kubeconfig: {exc}"
            ) from exc
        return client.AppsV1Api(), client.CoreV1Api()

    def deploy(self, payload: DeployJobPayload, apps_api=None, core_api=None) -> dict[str, Any]:
        apps, core = (apps_api, core_api) if (apps_api and core_api) else self._get_clients()
        ns = payload.namespaceOrCluster
        app_name = f"{payload.projectSlug}-{payload.environmentName.lower()}"
        labels = {"app": app_name, "cloudops.io/project": payload.projectSlug, "cloudops.io/env": payload.environmentName}

        self._ensure_namespace(core, ns)

        env_list = [client.V1EnvVar(name=k, value=str(v)) for k, v in payload.envVars.items()]
        liveness_probe, readiness_probe = self._build_probes(payload)
        # Never allow privilege escalation. Drop all Linux capabilities when the
        # workload binds an unprivileged port; images binding :80 (e.g. nginx)
        # still need NET_BIND_SERVICE. runAsNonRoot is not forced because images
        # that declare a named (non-numeric) USER would fail kubelet validation.
        security_context = client.V1SecurityContext(
            allow_privilege_escalation=False,
            capabilities=client.V1Capabilities(drop=["ALL"]) if payload.containerPort >= 1024 else None,
        )
        container = client.V1Container(
            name=app_name,
            image=payload.imageUri,
            image_pull_policy="IfNotPresent",
            ports=[client.V1ContainerPort(container_port=payload.containerPort)],
            env=env_list,
            resources=client.V1ResourceRequirements(
                requests={"cpu": f"{payload.cpuMillicores}m", "memory": f"{payload.memoryMb}Mi"},
                limits={"cpu": f"{min(payload.cpuMillicores * 2, 8000)}m", "memory": f"{min(payload.memoryMb * 2, 16384)}Mi"},
            ),
            liveness_probe=liveness_probe,
            readiness_probe=readiness_probe,
            security_context=security_context,
        )

        dep_body = client.V1Deployment(
            metadata=client.V1ObjectMeta(
                name=app_name,
                namespace=ns,
                labels=labels,
                annotations={"cloudops.io/revision": str(payload.revisionNumber)},
            ),
            spec=client.V1DeploymentSpec(
                replicas=payload.desiredReplicas,
                selector=client.V1LabelSelector(match_labels={"app": app_name}),
                template=client.V1PodTemplateSpec(
                    metadata=client.V1ObjectMeta(labels=labels),
                    spec=client.V1PodSpec(containers=[container]),
                ),
            ),
        )

        try:
            apps.read_namespaced_deployment(app_name, ns)
            apps.replace_namespaced_deployment(app_name, ns, dep_body)
        except ApiException as exc:
            if exc.status == 404:
                apps.create_namespaced_deployment(ns, dep_body)
            else:
                raise KubernetesDeployError(f"Failed to reconcile Deployment {app_name}: {exc.reason}") from exc

        svc_body = client.V1Service(
            metadata=client.V1ObjectMeta(name=app_name, namespace=ns, labels=labels),
            spec=client.V1ServiceSpec(
                selector={"app": app_name},
                ports=[client.V1ServicePort(port=80, target_port=payload.containerPort)],
                type="ClusterIP",
            ),
        )
        try:
            core.read_namespaced_service(app_name, ns)
            core.patch_namespaced_service(
                app_name,
                ns,
                {"spec": {"ports": [{"port": 80, "targetPort": payload.containerPort}]}},
            )
        except ApiException as exc:
            if exc.status == 404:
                core.create_namespaced_service(ns, svc_body)
            else:
                raise KubernetesDeployError(f"Failed to reconcile Service {app_name}: {exc.reason}") from exc

        self._wait_for_rollout(apps, core, ns, app_name, payload.desiredReplicas)

        return {
            "status": "HEALTHY",
            "externalResourceId": f"k8s/{ns}/{app_name}",
            "serviceEndpoint": f"http://{app_name}.{ns}.svc.cluster.local",
        }

    @staticmethod
    def _build_probes(payload: DeployJobPayload) -> tuple[client.V1Probe, client.V1Probe]:
        """HTTP probes when HEALTH_CHECK_PATH is configured, otherwise TCP socket probes."""
        health_path = str(payload.envVars.get("HEALTH_CHECK_PATH", "")).strip()

        def handler() -> dict[str, Any]:
            if health_path:
                return {"http_get": client.V1HTTPGetAction(path=health_path, port=payload.containerPort)}
            return {"tcp_socket": client.V1TCPSocketAction(port=payload.containerPort)}

        liveness = client.V1Probe(initial_delay_seconds=15, period_seconds=15, **handler())
        readiness = client.V1Probe(initial_delay_seconds=3, period_seconds=5, **handler())
        return liveness, readiness

    def scale(self, payload: ScaleJobPayload, apps_api=None, core_api=None) -> dict[str, Any]:
        apps, _ = (apps_api, core_api) if (apps_api and core_api) else self._get_clients()
        app_name = f"{payload.projectSlug}-{payload.environmentName.lower()}"
        try:
            apps.patch_namespaced_deployment_scale(
                name=app_name,
                namespace=payload.namespaceOrCluster,
                body={"spec": {"replicas": payload.desiredReplicas}},
            )
            return {
                "status": "SCALED",
                "target": "KUBERNETES",
                "resource": f"k8s/{payload.namespaceOrCluster}/{app_name}",
                "desiredReplicas": payload.desiredReplicas,
            }
        except ApiException as exc:
            raise KubernetesDeployError(f"Kubernetes scale failed: {exc.reason}") from exc

    def list_resources(self, namespace: str, apps_api=None, core_api=None) -> dict[str, Any]:
        apps, core = (apps_api, core_api) if (apps_api and core_api) else self._get_clients()
        deps = apps.list_namespaced_deployment(namespace).items
        pods = core.list_namespaced_pod(namespace).items
        svcs = core.list_namespaced_service(namespace).items

        pod_list = []
        for p in pods:
            waiting_reasons = []
            restarts = 0
            for cs in (p.status.container_statuses or []):
                restarts += cs.restart_count or 0
                if cs.state and cs.state.waiting and cs.state.waiting.reason:
                    waiting_reasons.append(cs.state.waiting.reason)
            pod_list.append({
                "name": p.metadata.name,
                "phase": p.status.phase,
                "restarts": restarts,
                "waitingReasons": waiting_reasons,
                "nodeName": p.spec.node_name,
            })

        return {
            "providerStatus": "CONNECTED",
            "namespace": namespace,
            "deployments": [
                {
                    "name": d.metadata.name,
                    "desiredReplicas": d.spec.replicas,
                    "readyReplicas": d.status.ready_replicas or 0,
                    "availableReplicas": d.status.available_replicas or 0,
                }
                for d in deps
            ],
            "pods": pod_list,
            "services": [
                {
                    "name": s.metadata.name,
                    "type": s.spec.type,
                    "clusterIp": s.spec.cluster_ip,
                }
                for s in svcs
            ],
        }

    def get_pod_logs(self, namespace: str, pod_name: str, tail_lines: int = 200, core_api=None) -> dict[str, Any]:
        if core_api is None:
            _, core_api = self._get_clients()
        raw = core_api.read_namespaced_pod_log(name=pod_name, namespace=namespace, tail_lines=tail_lines)
        return {
            "providerStatus": "CONNECTED",
            "namespace": namespace,
            "podName": pod_name,
            "lines": raw.splitlines() if raw else [],
        }

    def _ensure_namespace(self, core: client.CoreV1Api, namespace: str) -> None:
        try:
            core.read_namespace(namespace)
        except ApiException as exc:
            if exc.status == 404:
                core.create_namespace(client.V1Namespace(metadata=client.V1ObjectMeta(name=namespace)))

    def _wait_for_rollout(
        self,
        apps: client.AppsV1Api,
        core: client.CoreV1Api,
        namespace: str,
        app_name: str,
        desired_replicas: int,
        timeout_seconds: int = 120,
        poll_interval: float = 2.0,
    ) -> None:
        if desired_replicas == 0:
            return
        deadline = time.time() + timeout_seconds
        while time.time() < deadline:
            dep = apps.read_namespaced_deployment(app_name, namespace)
            ready = dep.status.ready_replicas or 0
            if ready >= desired_replicas:
                return
            pods = core.list_namespaced_pod(namespace, label_selector=f"app={app_name}").items
            for pod in pods:
                for cs in (pod.status.container_statuses or []):
                    if cs.state and cs.state.waiting and cs.state.waiting.reason in (
                        "CrashLoopBackOff",
                        "ImagePullBackOff",
                        "ErrImagePull",
                    ):
                        raise KubernetesDeployError(
                            f"K8S_POD_FAILURE: Pod {pod.metadata.name} entered {cs.state.waiting.reason}: {cs.state.waiting.message}"
                        )
            time.sleep(poll_interval)
        raise KubernetesDeployError(f"Rollout timed out waiting for {desired_replicas} ready replicas of {app_name}.")
