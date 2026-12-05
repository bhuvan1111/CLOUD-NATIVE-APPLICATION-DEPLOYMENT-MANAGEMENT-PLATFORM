import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { apiClient, extractErrorMessage } from '../../api/client';
import { Badge, Card, EmptyState, ErrorBanner, LoadingState, SelectField } from '../../components/ui';
import type { ApiResponse, DeploymentEnvironment, Project } from '../../types/api';

interface EnvMetricsResponse {
  source: string;
  telemetryStatus: string;
  diagnostic?: string;
  cpuDatapoints?: Array<{ timestamp: string; average: number }>;
  memoryDatapoints?: Array<{ timestamp: string; average: number }>;
  cpuPercentQueryResult?: unknown;
  memoryMbQueryResult?: unknown;
  cpuCoresPercent?: number | null;
  memoryUsageMb?: number | null;
  namespace?: string;
  cluster?: string;
  checkedAt?: string;
}

function latestAverage(points?: Array<{ timestamp: string; average: number }>): number | null {
  if (!points || points.length === 0) return null;
  const sorted = [...points].sort((a, b) => a.timestamp.localeCompare(b.timestamp));
  return sorted[sorted.length - 1].average;
}

function MetricTile({ label, value, hint }: { label: string; value: string; hint?: string }) {
  return (
    <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-4">
      <p className="text-xs uppercase tracking-wide text-slate-400">{label}</p>
      <p className="mt-1 text-xl font-semibold text-white">{value}</p>
      {hint && <p className="mt-1 text-[11px] text-slate-500">{hint}</p>}
    </div>
  );
}

function MetricSummary({ data }: { data: EnvMetricsResponse }) {
  const isCloudWatch = data.source === 'AWS_CLOUDWATCH';
  const cpu = isCloudWatch ? latestAverage(data.cpuDatapoints) : data.cpuCoresPercent ?? null;
  const mem = isCloudWatch ? latestAverage(data.memoryDatapoints) : data.memoryUsageMb ?? null;
  const noData = 'No samples yet';
  return (
    <div className="mb-4 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
      <MetricTile
        label="CPU Utilization"
        value={cpu != null ? `${cpu.toFixed(isCloudWatch ? 1 : 3)} %` : noData}
        hint={isCloudWatch ? 'ECS service average (5m)' : '% of one core, 5m rate'}
      />
      <MetricTile
        label={isCloudWatch ? 'Memory Utilization' : 'Working Set Memory'}
        value={mem != null ? (isCloudWatch ? `${mem.toFixed(1)} %` : `${mem.toFixed(2)} MiB`) : noData}
        hint={isCloudWatch ? 'ECS service average (5m)' : 'Sum across workload containers'}
      />
      <MetricTile label={isCloudWatch ? 'ECS Cluster' : 'Namespace'} value={(isCloudWatch ? data.cluster : data.namespace) || '—'} />
      <MetricTile
        label="Telemetry Status"
        value={data.telemetryStatus}
        hint={data.checkedAt ? `Checked ${new Date(data.checkedAt).toLocaleTimeString()}` : undefined}
      />
    </div>
  );
}

export function MonitoringPage() {
  const [projectId, setProjectId] = useState('');
  const [envId, setEnvId] = useState('');

  const projectsQuery = useQuery({
    queryKey: ['projects'],
    queryFn: async () => (await apiClient.get<ApiResponse<Project[]>>('/projects')).data.data,
  });

  const envsQuery = useQuery({
    queryKey: ['project-envs', projectId],
    enabled: Boolean(projectId),
    queryFn: async () => (await apiClient.get<ApiResponse<DeploymentEnvironment[]>>(`/projects/${projectId}/environments`)).data.data,
  });

  const metricsQuery = useQuery({
    queryKey: ['env-metrics', envId],
    enabled: Boolean(envId),
    queryFn: async () => (await apiClient.get<ApiResponse<EnvMetricsResponse>>(`/monitoring/environments/${envId}/metrics`)).data.data,
    refetchInterval: 15000,
  });

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-white">Monitoring &amp; Observability</h1>
        <p className="text-sm text-slate-400">Live CPU, memory, and availability telemetry from Prometheus (K8s) and AWS CloudWatch (ECS)</p>
      </div>

      <Card title="Select Environment">
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          <SelectField label="Project" value={projectId} onChange={(e) => { setProjectId(e.target.value); setEnvId(''); }}>
            <option value="">Choose a project...</option>
            {(projectsQuery.data || []).map((p) => (
              <option key={p.id} value={p.id}>{p.name}</option>
            ))}
          </SelectField>
          <SelectField label="Environment" value={envId} onChange={(e) => setEnvId(e.target.value)} disabled={!projectId}>
            <option value="">Choose an environment...</option>
            {(envsQuery.data || []).map((e) => (
              <option key={e.id} value={e.id}>{e.name} ({e.targetType})</option>
            ))}
          </SelectField>
        </div>
      </Card>

      {!envId ? (
        <EmptyState title="Select an environment to inspect" description="CloudOps queries real Prometheus or CloudWatch endpoints—never fabricated charts." />
      ) : metricsQuery.isLoading ? (
        <LoadingState label="Querying telemetry source..." />
      ) : metricsQuery.isError ? (
        <ErrorBanner message={extractErrorMessage(metricsQuery.error)} />
      ) : (
        <Card title={`Telemetry Source: ${metricsQuery.data!.source}`}>
          <div className="flex items-center gap-3 mb-4">
            <Badge status={metricsQuery.data!.telemetryStatus} />
          </div>
          {metricsQuery.data!.diagnostic && (
            <p className="mb-4 rounded-lg border border-amber-800/60 bg-amber-950/40 p-3 text-xs text-amber-200">
              {metricsQuery.data!.diagnostic}
            </p>
          )}
          {metricsQuery.data!.telemetryStatus === 'CONNECTED' && <MetricSummary data={metricsQuery.data!} />}
          <details className="rounded-lg bg-slate-950">
            <summary className="cursor-pointer px-4 py-2 text-xs text-slate-400">Raw telemetry payload</summary>
            <pre className="max-h-96 overflow-auto p-4 font-mono text-xs text-slate-300">
              {JSON.stringify(metricsQuery.data, null, 2)}
            </pre>
          </details>
        </Card>
      )}
    </div>
  );
}
