package com.cloudops.platform.infrastructure.service;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.build.service.WorkerDispatchClient;
import com.cloudops.platform.common.exception.CloudIntegrationException;
import com.cloudops.platform.config.CloudOpsProperties;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ecr.EcrClient;
import software.amazon.awssdk.services.ecr.model.DescribeRepositoriesRequest;
import software.amazon.awssdk.services.ecs.EcsClient;
import software.amazon.awssdk.services.ecs.model.DescribeClustersRequest;
import software.amazon.awssdk.services.ecs.model.ListServicesRequest;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.sts.StsClient;

import java.time.Instant;
import java.util.*;

@Service
public class InfrastructureService {

    private final WorkerDispatchClient workerClient;
    private final CloudOpsProperties properties;

    public InfrastructureService(WorkerDispatchClient workerClient, CloudOpsProperties properties) {
        this.workerClient = workerClient;
        this.properties = properties;
    }

    public Map<String, Object> getKubernetesResources(String namespace, UserPrincipal principal) {
        String ns = (namespace != null && !namespace.isBlank())
                ? namespace.trim()
                : properties.kubernetes().defaultNamespace();
        try {
            Map<String, Object> result = workerClient.getSigned("/internal/v1/k8s/resources?namespace=" + ns);
            Map<String, Object> response = new LinkedHashMap<>(result);
            response.putIfAbsent("providerStatus", "CONNECTED");
            response.putIfAbsent("namespace", ns);
            response.put("checkedAt", Instant.now().toString());
            return response;
        } catch (CloudIntegrationException ex) {
            return Map.of(
                    "providerStatus", "WORKER_OR_CLUSTER_UNAVAILABLE",
                    "namespace", ns,
                    "diagnostic", ex.getMessage(),
                    "deployments", List.of(),
                    "pods", List.of(),
                    "services", List.of(),
                    "hpas", List.of(),
                    "checkedAt", Instant.now().toString()
            );
        }
    }

    public Map<String, Object> getKubernetesPodLogs(String namespace, String podName, int tailLines) {
        String ns = (namespace != null && !namespace.isBlank())
                ? namespace.trim()
                : properties.kubernetes().defaultNamespace();
        try {
            return workerClient.getSigned(
                    "/internal/v1/k8s/pods/" + podName + "/logs?namespace=" + ns + "&tail=" + tailLines);
        } catch (CloudIntegrationException ex) {
            return Map.of(
                    "providerStatus", "WORKER_OR_CLUSTER_UNAVAILABLE",
                    "podName", podName,
                    "namespace", ns,
                    "diagnostic", ex.getMessage(),
                    "lines", List.of()
            );
        }
    }

    public Map<String, Object> getAwsOverview() {
        String regionName = properties.aws().region();
        Region region = Region.of(regionName);
        Map<String, Object> overview = new LinkedHashMap<>();
        String awsEndpoint = System.getenv("AWS_ENDPOINT_URL");
        overview.put("region", regionName);
        overview.put("endpointMode", (awsEndpoint != null && !awsEndpoint.isBlank())
                ? "AWS_COMPATIBLE_ENDPOINT (" + awsEndpoint.trim() + ")"
                : "AWS_PUBLIC_CLOUD");
        overview.put("storageProvider", properties.storage().provider());
        overview.put("configuredS3Bucket", properties.storage().s3Bucket());
        overview.put("configuredEcsCluster", properties.aws().ecsClusterName());
        overview.put("configuredEcrRegistry", properties.aws().ecrRegistry());
        overview.put("checkedAt", Instant.now().toString());

        try (StsClient sts = StsClient.builder().region(region).build()) {
            var identity = sts.getCallerIdentity();
            overview.put("providerStatus", "CONNECTED");
            overview.put("accountId", identity.account());
            overview.put("callerArn", identity.arn());
        } catch (SdkClientException ex) {
            overview.put("providerStatus", "CREDENTIALS_MISSING");
            overview.put("diagnostic", "AWS credentials are not configured on the Control Plane host. "
                    + "Set AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY (or attach an IAM Task/Instance Role) to query live STS, ECS, ECR, and S3 resources.");
            overview.put("ecsClusters", List.of());
            overview.put("ecsServices", List.of());
            overview.put("ecrRepositories", List.of());
            overview.put("s3Status", Map.of("status", "UNCHECKED"));
            return overview;
        } catch (Exception ex) {
            overview.put("providerStatus", "AWS_ERROR");
            overview.put("diagnostic", ex.getMessage());
            overview.put("ecsClusters", List.of());
            overview.put("ecsServices", List.of());
            overview.put("ecrRepositories", List.of());
            overview.put("s3Status", Map.of("status", "ERROR"));
            return overview;
        }

        // Query ECS cluster and services
        try (EcsClient ecs = EcsClient.builder().region(region).build()) {
            String cluster = properties.aws().ecsClusterName();
            var desc = ecs.describeClusters(DescribeClustersRequest.builder().clusters(cluster).build());
            var clusters = desc.clusters().stream().map(c -> Map.<String, Object>of(
                    "clusterName", c.clusterName(),
                    "status", c.status(),
                    "runningTasksCount", c.runningTasksCount(),
                    "pendingTasksCount", c.pendingTasksCount(),
                    "activeServicesCount", c.activeServicesCount()
            )).toList();
            overview.put("ecsClusters", clusters);

            var servicesResp = ecs.listServices(ListServicesRequest.builder().cluster(cluster).maxResults(25).build());
            overview.put("ecsServices", servicesResp.serviceArns());
        } catch (Exception ex) {
            overview.put("ecsClusters", List.of());
            overview.put("ecsServices", List.of());
            overview.put("ecsDiagnostic", ex.getMessage());
        }

        // Query ECR repositories
        try (EcrClient ecr = EcrClient.builder().region(region).build()) {
            var repos = ecr.describeRepositories(DescribeRepositoriesRequest.builder().maxResults(20).build());
            overview.put("ecrRepositories", repos.repositories().stream().map(r -> Map.<String, Object>of(
                    "repositoryName", r.repositoryName(),
                    "repositoryUri", r.repositoryUri(),
                    "createdAt", r.createdAt() != null ? r.createdAt().toString() : ""
            )).toList());
        } catch (Exception ex) {
            overview.put("ecrRepositories", List.of());
            overview.put("ecrDiagnostic", ex.getMessage());
        }

        // Check S3 bucket reachability
        String bucket = properties.storage().s3Bucket();
        if (bucket != null && !bucket.isBlank()) {
            boolean customEndpoint = awsEndpoint != null && !awsEndpoint.isBlank();
            try (S3Client s3 = S3Client.builder()
                    .region(region)
                    .forcePathStyle(customEndpoint)
                    .build()) {
                s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
                overview.put("s3Status", Map.of("bucket", bucket, "status", "ACCESSIBLE"));
            } catch (Exception ex) {
                overview.put("s3Status", Map.of("bucket", bucket, "status", "ERROR", "diagnostic", ex.getMessage()));
            }
        } else {
            overview.put("s3Status", Map.of("status", "NOT_CONFIGURED", "note", "Using STORAGE_PROVIDER=" + properties.storage().provider()));
        }

        return overview;
    }
}
