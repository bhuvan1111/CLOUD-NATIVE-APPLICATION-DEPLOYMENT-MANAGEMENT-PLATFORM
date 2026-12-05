import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { apiClient, extractErrorMessage } from '../../api/client';
import { Button, Card, EmptyState, ErrorBanner, InputField, LoadingState } from '../../components/ui';
import type { ApiResponse } from '../../types/api';

export function ApplicationLogsPage() {
  const [namespace, setNamespace] = useState('cloudops-apps');
  const [podName, setPodName] = useState('');
  const [submittedPod, setSubmittedPod] = useState('');

  const logsQuery = useQuery({
    queryKey: ['k8s-pod-logs', namespace, submittedPod],
    enabled: Boolean(submittedPod),
    queryFn: async () =>
      (
        await apiClient.get<ApiResponse<{ providerStatus: string; diagnostic?: string; lines: string[] }>>(
          `/infrastructure/k8s/pods/${encodeURIComponent(submittedPod)}/logs`,
          { params: { namespace, tail: 200 } }
        )
      ).data.data,
  });

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-white">Application Logs</h1>
        <p className="text-sm text-slate-400">Fetch live container stdout/stderr logs from Kubernetes pods</p>
      </div>

      <Card title="Log Query">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            setSubmittedPod(podName.trim());
          }}
          className="grid grid-cols-1 gap-4 md:grid-cols-3"
        >
          <InputField label="Namespace" value={namespace} onChange={(e) => setNamespace(e.target.value)} required />
          <InputField label="Pod Name" value={podName} onChange={(e) => setPodName(e.target.value)} required placeholder="demo-app-dev-7b9d..." />
          <div className="flex items-end">
            <Button type="submit" className="w-full">Fetch Pod Logs</Button>
          </div>
        </form>
      </Card>

      {!submittedPod ? (
        <EmptyState title="Enter a pod name" description="Inspect pod names on the Kubernetes Resources screen, then tail logs here." />
      ) : logsQuery.isLoading ? (
        <LoadingState label="Fetching container logs..." />
      ) : logsQuery.isError ? (
        <ErrorBanner message={extractErrorMessage(logsQuery.error)} />
      ) : (
        <Card title={`Logs for ${submittedPod}`} subtitle={`Status: ${logsQuery.data!.providerStatus}`}>
          {logsQuery.data!.diagnostic && <p className="mb-3 text-xs text-amber-300">{logsQuery.data!.diagnostic}</p>}
          <pre className="max-h-[460px] overflow-auto rounded-lg bg-slate-950 p-4 font-mono text-xs text-slate-300">
            {logsQuery.data!.lines.length > 0 ? logsQuery.data!.lines.join('\n') : 'No log lines returned.'}
          </pre>
        </Card>
      )}
    </div>
  );
}
