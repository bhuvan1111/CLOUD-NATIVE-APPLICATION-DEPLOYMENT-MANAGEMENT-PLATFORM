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
          <pre className="max-h-96 overflow-auto rounded-lg bg-slate-950 p-4 font-mono text-xs text-slate-300">
            {JSON.stringify(metricsQuery.data, null, 2)}
          </pre>
        </Card>
      )}
    </div>
  );
}
