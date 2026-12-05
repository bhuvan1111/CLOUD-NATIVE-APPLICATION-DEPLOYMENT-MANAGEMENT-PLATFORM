import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ExternalLink, FileText } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useToast } from '../../context/ToastContext';
import { Badge, Button, Card, EmptyState, ErrorBanner, LoadingState } from '../../components/ui';
import type { ApiResponse, BuildJob, BuildLogEntry } from '../../types/api';

export function BuildHistoryPage() {
  const { pushToast } = useToast();
  const [selectedBuildId, setSelectedBuildId] = useState<string | null>(null);

  const buildsQuery = useQuery({
    queryKey: ['recent-builds'],
    queryFn: async () => (await apiClient.get<ApiResponse<BuildJob[]>>('/builds')).data.data,
    refetchInterval: 8000,
  });

  const logsQuery = useQuery({
    queryKey: ['build-logs', selectedBuildId],
    enabled: Boolean(selectedBuildId),
    queryFn: async () => (await apiClient.get<ApiResponse<BuildLogEntry[]>>(`/builds/${selectedBuildId}/logs`)).data.data,
  });

  const openDownloadUrl = async (uri: string) => {
    try {
      const res = await apiClient.get<ApiResponse<{ url: string }>>('/artifacts/download-url', { params: { uri } });
      const targetUrl = res.data.data.url;
      if (targetUrl.startsWith('http://') || targetUrl.startsWith('https://')) {
        window.open(targetUrl, '_blank', 'noopener,noreferrer');
        return;
      }
      const relativePath = targetUrl.replace(/^\/api\/v1/, '');
      const blobRes = await apiClient.get<Blob>(relativePath, { responseType: 'blob' });
      const blobUrl = URL.createObjectURL(blobRes.data);
      window.open(blobUrl, '_blank', 'noopener,noreferrer');
      window.setTimeout(() => URL.revokeObjectURL(blobUrl), 30000);
    } catch (err) {
      pushToast(extractErrorMessage(err), 'error');
    }
  };

  if (buildsQuery.isLoading) return <LoadingState label="Loading build history..." />;
  if (buildsQuery.isError) return <ErrorBanner message={extractErrorMessage(buildsQuery.error)} />;

  const builds = buildsQuery.data || [];

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-white">Build History</h1>
        <p className="text-sm text-slate-400">Isolated Docker builds, Trivy security scans, and scrubbed build logs</p>
      </div>

      {builds.length === 0 ? (
        <EmptyState title="No build jobs found" description="Trigger a build from any project with a connected GitHub repository." />
      ) : (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
          <div className="lg:col-span-7 space-y-3">
            {builds.map((b) => (
              <Card key={b.id} className={selectedBuildId === b.id ? 'border-brand-500' : ''}>
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-semibold text-white">{b.projectName} #{b.buildNumber}</span>
                      <Badge status={b.status} />
                    </div>
                    <p className="mt-1 text-xs text-slate-400">
                      Branch: <span className="font-mono text-slate-200">{b.branch}</span> • Trigger: {b.triggerType} • SHA:{' '}
                      <span className="font-mono">{b.commitSha?.slice(0, 8) || 'HEAD'}</span>
                    </p>
                    {b.errorSummary && <p className="mt-2 text-xs text-rose-400">{b.errorSummary}</p>}
                  </div>
                  <div className="flex gap-2">
                    <Button size="sm" variant="secondary" onClick={() => setSelectedBuildId(b.id)}>
                      <FileText className="h-3.5 w-3.5" /> Logs
                    </Button>
                    {b.logStorageUri && (
                      <Button size="sm" variant="ghost" onClick={() => openDownloadUrl(b.logStorageUri!)}>
                        <ExternalLink className="h-3.5 w-3.5" />
                      </Button>
                    )}
                  </div>
                </div>
              </Card>
            ))}
          </div>

          <div className="lg:col-span-5">
            <Card title="Build Log Stream" subtitle={selectedBuildId ? `Job ${selectedBuildId.slice(0, 8)}` : 'Select a build job'}>
              {!selectedBuildId ? (
                <p className="text-xs text-slate-400">Select a build on the left to inspect its step-by-step output.</p>
              ) : logsQuery.isLoading ? (
                <LoadingState label="Loading logs..." />
              ) : logsQuery.isError ? (
                <ErrorBanner message={extractErrorMessage(logsQuery.error)} />
              ) : (
                <div className="max-h-[480px] overflow-y-auto rounded-lg bg-slate-950 p-3 font-mono text-[11px] space-y-1">
                  {(logsQuery.data || []).map((l) => (
                    <div key={l.id} className={l.logLevel === 'ERROR' ? 'text-rose-400' : 'text-slate-300'}>
                      <span className="text-slate-500">[{l.stepName}]</span> {l.message}
                    </div>
                  ))}
                </div>
              )}
            </Card>
          </div>
        </div>
      )}
    </div>
  );
}
