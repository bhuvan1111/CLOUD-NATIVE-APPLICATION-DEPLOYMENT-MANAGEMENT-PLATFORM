package com.cloudops.platform.monitoring.service;

import com.cloudops.platform.audit.entity.AuditEvent;
import com.cloudops.platform.audit.repository.AuditEventRepository;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.build.entity.BuildJob;
import com.cloudops.platform.build.repository.BuildJobRepository;
import com.cloudops.platform.config.CloudOpsProperties;
import com.cloudops.platform.deployment.entity.Deployment;
import com.cloudops.platform.deployment.repository.DeploymentRepository;
import com.cloudops.platform.project.entity.DeploymentEnvironment;
import com.cloudops.platform.project.entity.Project;
import com.cloudops.platform.project.repository.ProjectRepository;
import com.cloudops.platform.project.service.ProjectService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatch.model.Dimension;
import software.amazon.awssdk.services.cloudwatch.model.GetMetricStatisticsRequest;
import software.amazon.awssdk.services.cloudwatch.model.Statistic;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;
import software.amazon.awssdk.services.cloudwatchlogs.model.FilterLogEventsRequest;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class MonitoringService {

    private final ProjectRepository projectRepository;
    private final BuildJobRepository buildJobRepository;
    private final DeploymentRepository deploymentRepository;
    private final AuditEventRepository auditEventRepository;
    private final ProjectService projectService;
    private final RestClient prometheusRestClient;
    private final CloudOpsProperties properties;

    public MonitoringService(ProjectRepository projectRepository,
                             BuildJobRepository buildJobRepository,
                             DeploymentRepository deploymentRepository,
                             AuditEventRepository auditEventRepository,
                             ProjectService projectService,
                             @Qualifier("prometheusRestClient") RestClient prometheusRestClient,
                             CloudOpsProperties properties) {
        this.projectRepository = projectRepository;
        this.buildJobRepository = buildJobRepository;
        this.deploymentRepository = deploymentRepository;
        this.auditEventRepository = auditEventRepository;
        this.projectService = projectService;
        this.prometheusRestClient = prometheusRestClient;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getPlatformSummary(UserPrincipal principal) {
        List<Project> projects = principal.isAdmin()
                ? projectRepository.findAllByOrderByCreatedAtDesc()
                : projectRepository.findAllByOwnerIdOrderByCreatedAtDesc(principal.getUserId());

        List<BuildJob> builds = principal.isAdmin()
                ? buildJobRepository.findTop50ByOrderByCreatedAtDesc()
                : buildJobRepository.findTop50ByProjectOwnerIdOrderByCreatedAtDesc(principal.getUserId());

        List<Deployment> deployments = principal.isAdmin()
                ? deploymentRepository.findTop50ByOrderByStartedAtDesc()
                : deploymentRepository.findTop50ByProjectOwnerIdOrderByStartedAtDesc(principal.getUserId());

        long succeededBuilds = builds.stream().filter(b -> "SUCCEEDED".equals(b.getStatus())).count();
        long failedBuilds = builds.stream().filter(b -> "FAILED".equals(b.getStatus())).count();
        long healthyDeployments = deployments.stream().filter(d -> "HEALTHY".equals(d.getStatus())).count();
        long failedDeployments = deployments.stream()
                .filter(d -> "FAILED".equals(d.getStatus()) || "ROLLBACK_FAILED".equals(d.getStatus())).count();

        double avgDeployDuration = deployments.stream()
                .map(Deployment::getDurationSeconds)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .average()
                .orElse(0.0);

        List<Map<String, Object>> failedDeploymentHistory = deployments.stream()
                .filter(d -> "FAILED".equals(d.getStatus()) || "ROLLBACK_FAILED".equals(d.getStatus()))
                .limit(10)
                .map(d -> Map.<String, Object>of(
                        "deploymentId", d.getId().toString(),
                        "projectName", d.getProject().getName(),
                        "environment", d.getEnvironment().getName(),
                        "revision", d.getRevisionNumber(),
                        "targetType", d.getTargetType(),
                        "status", d.getStatus(),
                        "failureReason", d.getFailureReason() != null ? d.getFailureReason() : "Unknown failure",
                        "startedAt", d.getStartedAt().toString()
                ))
                .toList();

        List<AuditEvent> recentErrorEvents = auditEventRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 30))
                .getContent().stream()
                .filter(e -> !"SUCCESS".equals(e.getOutcome()))
                .limit(10)
                .toList();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("projectCount", projects.size());
        summary.put("totalRecentBuilds", builds.size());
        summary.put("succeededBuilds", succeededBuilds);
        summary.put("failedBuilds", failedBuilds);
        summary.put("totalRecentDeployments", deployments.size());
        summary.put("healthyDeployments", healthyDeployments);
        summary.put("failedDeployments", failedDeployments);
        summary.put("averageDeploymentDurationSeconds", Math.round(avgDeployDuration * 10.0) / 10.0);
        summary.put("failedDeploymentHistory", failedDeploymentHistory);
        summary.put("recentErrorEvents", recentErrorEvents);
        summary.put("prometheusStatus", checkPrometheusHealth());
        summary.put("generatedAt", Instant.now().toString());
        return summary;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getEnvironmentMetrics(UUID envId, UserPrincipal principal) {
        DeploymentEnvironment env = projectService.requireAccessibleEnvironment(envId, principal);
        if ("AWS_ECS".equalsIgnoreCase(env.getTargetType())) {
            return queryCloudWatchMetrics(env);
        }
        return queryPrometheusMetrics(env);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getEnvironmentLogs(UUID envId, int limit, UserPrincipal principal) {
        DeploymentEnvironment env = projectService.requireAccessibleEnvironment(envId, principal);
        if ("AWS_ECS".equalsIgnoreCase(env.getTargetType())) {
            return queryCloudWatchLogs(env, limit);
        }
        return Map.of(
                "source", "KUBERNETES",
                "environmentId", envId.toString(),
                "namespace", env.getNamespaceOrCluster(),
                "note", "Use /api/v1/infrastructure/k8s/pods/{podName}/logs to stream live Kubernetes container logs.",
                "events", List.of()
        );
    }

    private Map<String, Object> queryPrometheusMetrics(DeploymentEnvironment env) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("source", "PROMETHEUS");
        result.put("environmentId", env.getId().toString());
        result.put("namespace", env.getNamespaceOrCluster());
        String appLabel = env.getProject().getSlug() + "-" + env.getName().toLowerCase(Locale.ROOT);

        try {
            String selector = "namespace=\"" + env.getNamespaceOrCluster() + "\",pod=~\"" + appLabel
                    + "-.*\",container!=\"\",container!=\"POD\"";
            String cpuQuery = "sum(rate(container_cpu_usage_seconds_total{" + selector + "}[5m])) * 100";
            String memQuery = "sum(container_memory_working_set_bytes{" + selector + "}) / 1048576";

            Map<String, Object> cpuResp = runPromQuery(cpuQuery);
            Map<String, Object> memResp = runPromQuery(memQuery);

            result.put("telemetryStatus", "CONNECTED");
            result.put("cpuCoresPercent", round(firstSampleValue(cpuResp), 3));
            result.put("memoryUsageMb", round(firstSampleValue(memResp), 2));
            result.put("cpuPercentQueryResult", cpuResp);
            result.put("memoryMbQueryResult", memResp);
            result.put("checkedAt", Instant.now().toString());
        } catch (Exception ex) {
            result.put("telemetryStatus", "PROMETHEUS_UNAVAILABLE");
            result.put("diagnostic", "Prometheus at " + properties.monitoring().prometheusUrl()
                    + " is unreachable: " + ex.getMessage());
            result.put("checkedAt", Instant.now().toString());
        }
        return result;
    }

    private Map<String, Object> queryCloudWatchMetrics(DeploymentEnvironment env) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("source", "AWS_CLOUDWATCH");
        result.put("environmentId", env.getId().toString());
        result.put("cluster", env.getNamespaceOrCluster());
        String serviceName = env.getProject().getSlug() + "-" + env.getName().toLowerCase(Locale.ROOT);

        try (CloudWatchClient cw = CloudWatchClient.builder()
                .region(Region.of(properties.aws().region())).build()) {
            Instant end = Instant.now();
            Instant start = end.minus(1, ChronoUnit.HOURS);

            var dims = List.of(
                    Dimension.builder().name("ClusterName").value(env.getNamespaceOrCluster()).build(),
                    Dimension.builder().name("ServiceName").value(serviceName).build()
            );

            var cpu = cw.getMetricStatistics(GetMetricStatisticsRequest.builder()
                    .namespace("AWS/ECS")
                    .metricName("CPUUtilization")
                    .dimensions(dims)
                    .startTime(start)
                    .endTime(end)
                    .period(300)
                    .statistics(Statistic.AVERAGE)
                    .build());

            var mem = cw.getMetricStatistics(GetMetricStatisticsRequest.builder()
                    .namespace("AWS/ECS")
                    .metricName("MemoryUtilization")
                    .dimensions(dims)
                    .startTime(start)
                    .endTime(end)
                    .period(300)
                    .statistics(Statistic.AVERAGE)
                    .build());

            result.put("telemetryStatus", "CONNECTED");
            result.put("cpuDatapoints", cpu.datapoints().stream().map(dp -> Map.of(
                    "timestamp", dp.timestamp().toString(),
                    "average", dp.average()
            )).toList());
            result.put("memoryDatapoints", mem.datapoints().stream().map(dp -> Map.of(
                    "timestamp", dp.timestamp().toString(),
                    "average", dp.average()
            )).toList());
        } catch (SdkClientException ex) {
            result.put("telemetryStatus", "CREDENTIALS_MISSING");
            result.put("diagnostic", "AWS credentials unavailable for CloudWatch metrics: " + ex.getMessage());
            result.put("cpuDatapoints", List.of());
            result.put("memoryDatapoints", List.of());
        } catch (Exception ex) {
            result.put("telemetryStatus", "CLOUDWATCH_ERROR");
            result.put("diagnostic", ex.getMessage());
            result.put("cpuDatapoints", List.of());
            result.put("memoryDatapoints", List.of());
        }
        return result;
    }

    private Map<String, Object> queryCloudWatchLogs(DeploymentEnvironment env, int limit) {
        String logGroup = "/ecs/" + env.getProject().getSlug() + "-" + env.getName().toLowerCase(Locale.ROOT);
        try (CloudWatchLogsClient logsClient = CloudWatchLogsClient.builder()
                .region(Region.of(properties.aws().region())).build()) {
            var resp = logsClient.filterLogEvents(FilterLogEventsRequest.builder()
                    .logGroupName(logGroup)
                    .limit(Math.min(limit, 200))
                    .build());
            var events = resp.events().stream().map(e -> Map.<String, Object>of(
                    "timestamp", Instant.ofEpochMilli(e.timestamp()).toString(),
                    "logStreamName", e.logStreamName(),
                    "message", e.message()
            )).toList();
            return Map.of("source", "AWS_CLOUDWATCH_LOGS", "telemetryStatus", "CONNECTED",
                    "logGroup", logGroup, "events", events);
        } catch (SdkClientException ex) {
            return Map.of("source", "AWS_CLOUDWATCH_LOGS", "telemetryStatus", "CREDENTIALS_MISSING",
                    "logGroup", logGroup, "diagnostic", ex.getMessage(), "events", List.of());
        } catch (Exception ex) {
            return Map.of("source", "AWS_CLOUDWATCH_LOGS", "telemetryStatus", "CLOUDWATCH_ERROR",
                    "logGroup", logGroup, "diagnostic", ex.getMessage(), "events", List.of());
        }
    }

    private Map<String, Object> runPromQuery(String promql) {
        return prometheusRestClient.get()
                .uri(b -> b.path("/api/v1/query").queryParam("query", "{q}").build(promql))
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {});
    }

    /** Extracts the first instant-vector sample value, or null when Prometheus returned no series. */
    static Double firstSampleValue(Map<String, Object> promResponse) {
        if (promResponse == null || !(promResponse.get("data") instanceof Map<?, ?> data)) {
            return null;
        }
        if (!(data.get("result") instanceof List<?> series) || series.isEmpty()) {
            return null;
        }
        if (series.get(0) instanceof Map<?, ?> first && first.get("value") instanceof List<?> value && value.size() == 2) {
            try {
                double parsed = Double.parseDouble(String.valueOf(value.get(1)));
                return Double.isFinite(parsed) ? parsed : null;
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private static Double round(Double value, int decimals) {
        if (value == null) {
            return null;
        }
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }

    private String checkPrometheusHealth() {
        try {
            prometheusRestClient.get().uri("/-/healthy").retrieve().toBodilessEntity();
            return "CONNECTED";
        } catch (Exception ex) {
            return "UNAVAILABLE";
        }
    }
}
