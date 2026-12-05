import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { RefreshCw } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { Badge, Button, Card, EmptyState, ErrorBanner, InputField, LoadingState } from '../../components/ui';
import type { ApiResponse } from '../../types/api';

interface K8sOverview {
  providerStatus: string;
  namespace: string;
  diagnostic?: string;
  deployments: Array<{ name: string; desiredReplicas: number; readyReplicas: number; availableReplicas: number }>;
  pods: Array<{ name: string; phase: string; restarts: number; waitingReasons: string[]; nodeName?: string }>;
  services: Array<{ name: string; type: string; clusterIp: string }>;
}

export function KubernetesResourcesPage() {
  const [namespace, setNamespace] = useState('cloudops-apps');

  const k8sQuery = useQuery({
    queryKey: ['k8s-resources', namespace],
    queryFn: async () =>
      (await apiClient.get<ApiResponse<K8sOverview>>('/infrastructure/k8s/resources', { params: { namespace } })).data.data,
  });

  if (k8sQuery.isLoading) return <LoadingState label="Querying Kubernetes cluster..." />;
  if (k8sQuery.isError) return <ErrorBanner message={extractErrorMessage(k8sQuery.error)} />;

  const data = k8sQuery.data!;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-white">Kubernetes Resources</h1>
          <p className="text-sm text-slate-400">Live Deployments, Pods, and Services queried via Python Kubernetes client</p>
        </div>
        <div className="flex items-end gap-2">
          <InputField label="Namespace" value={namespace} onChange={(e) => setNamespace(e.target.value)} />
          <Button variant="secondary" onClick={() => k8sQuery.refetch()}>
            <RefreshCw className="h-4 w-4" /> Refresh
          </Button>
        </div>
      </div>

      <Card title="Cluster Connection Status">
        <div className="flex flex-wrap items-center gap-3">
          <Badge status={data.providerStatus} />
          <span className="text-xs text-slate-300">Namespace: <span className="font-mono">{data.namespace}</span></span>
        </div>
        {data.diagnostic && <p className="mt-2 text-xs text-amber-300">{data.diagnostic}</p>}
      </Card>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card title="Deployments">
          {data.deployments.length === 0 ? (
            <EmptyState title="No Deployments" description="No Kubernetes Deployments found in this namespace." />
          ) : (
            <div className="space-y-2 text-xs">
              {data.deployments.map((d) => (
                <div key={d.name} className="flex items-center justify-between rounded-lg border border-slate-800 p-3">
                  <span className="font-mono font-semibold text-slate-200">{d.name}</span>
                  <span className="text-slate-300">Ready {d.readyReplicas}/{d.desiredReplicas}</span>
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card title="Pods">
          {data.pods.length === 0 ? (
            <EmptyState title="No Pods" description="No Pods running in this namespace." />
          ) : (
            <div className="space-y-2 text-xs">
              {data.pods.map((p) => (
                <div key={p.name} className="flex items-center justify-between rounded-lg border border-slate-800 p-3">
                  <div>
                    <p className="font-mono font-semibold text-slate-200">{p.name}</p>
                    <p className="text-slate-400">Restarts: {p.restarts} {p.waitingReasons.length > 0 ? `• ${p.waitingReasons.join(', ')}` : ''}</p>
                  </div>
                  <Badge status={p.phase} />
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      <Card title="Services">
        {data.services.length === 0 ? (
          <EmptyState title="No Services" description="No Kubernetes Services found in this namespace." />
        ) : (
          <div className="grid grid-cols-1 gap-3 md:grid-cols-3 text-xs">
            {data.services.map((s) => (
              <div key={s.name} className="rounded-lg border border-slate-800 p-3">
                <p className="font-mono font-semibold text-slate-200">{s.name}</p>
                <p className="mt-1 text-slate-400">Type: {s.type} • ClusterIP: {s.clusterIp}</p>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  );
}
