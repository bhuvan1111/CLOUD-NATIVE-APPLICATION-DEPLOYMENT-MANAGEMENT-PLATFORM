import React, { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, RefreshCw } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useToast } from '../../context/ToastContext';
import { Badge, Button, Card, ErrorBanner, InputField, LoadingState } from '../../components/ui';
import type { ApiResponse, GitHubSyncResponse, RepositoryInfo } from '../../types/api';

export function RepositoryIntegrationPage() {
  const { projectId } = useParams<{ projectId: string }>();
  const qc = useQueryClient();
  const { pushToast } = useToast();

  const [repoOwner, setRepoOwner] = useState('');
  const [repoName, setRepoName] = useState('');
  const [cloneUrl, setCloneUrl] = useState('');
  const [defaultBranch, setDefaultBranch] = useState('main');
  const [dockerfilePath, setDockerfilePath] = useState('Dockerfile');
  const [accessToken, setAccessToken] = useState('');
  const [webhookSecret, setWebhookSecret] = useState('');
  const [syncResult, setSyncResult] = useState<GitHubSyncResponse | null>(null);

  const repoQuery = useQuery({
    queryKey: ['project-repo', projectId],
    queryFn: async () => {
      try {
        return (await apiClient.get<ApiResponse<RepositoryInfo>>(`/projects/${projectId}/repository`)).data.data;
      } catch {
        return null;
      }
    },
  });

  useEffect(() => {
    if (repoQuery.data) {
      setRepoOwner(repoQuery.data.repoOwner);
      setRepoName(repoQuery.data.repoName);
      setCloneUrl(repoQuery.data.cloneUrl);
      setDefaultBranch(repoQuery.data.defaultBranch);
      setDockerfilePath(repoQuery.data.dockerfilePath);
    }
  }, [repoQuery.data]);

  const saveMutation = useMutation({
    mutationFn: async () =>
      (
        await apiClient.put<ApiResponse<RepositoryInfo>>(`/projects/${projectId}/repository`, {
          repoOwner,
          repoName,
          cloneUrl,
          defaultBranch,
          dockerfilePath,
          accessToken: accessToken || undefined,
          webhookSecret: webhookSecret || undefined,
        })
      ).data.data,
    onSuccess: () => {
      pushToast('Repository integration saved securely (AES-256-GCM).', 'success');
      setAccessToken('');
      setWebhookSecret('');
      void qc.invalidateQueries({ queryKey: ['project-repo', projectId] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  const syncMutation = useMutation({
    mutationFn: async () =>
      (await apiClient.post<ApiResponse<GitHubSyncResponse>>(`/projects/${projectId}/repository/sync`)).data.data,
    onSuccess: (data) => {
      setSyncResult(data);
      pushToast(`Synced ${data.branches.length} branches from GitHub.`, 'success');
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  if (repoQuery.isLoading) return <LoadingState label="Loading repository integration..." />;

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <Link to={`/projects/${projectId}`} className="inline-flex items-center gap-1 text-xs text-brand-400 hover:underline">
            <ArrowLeft className="h-3.5 w-3.5" /> Back to Project
          </Link>
          <h1 className="mt-1 text-2xl font-bold text-white">GitHub Repository Integration</h1>
          <p className="text-sm text-slate-400">Tokens and webhook secrets are encrypted at rest with AES-256-GCM</p>
        </div>
        {repoQuery.data && (
          <Button variant="secondary" onClick={() => syncMutation.mutate()} loading={syncMutation.isPending}>
            <RefreshCw className="h-4 w-4" /> Sync GitHub Metadata
          </Button>
        )}
      </div>

      {syncMutation.isError && <ErrorBanner title="GitHub Sync Error" message={extractErrorMessage(syncMutation.error)} />}

      <Card title="Repository Configuration">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            saveMutation.mutate();
          }}
          className="grid grid-cols-1 gap-4 md:grid-cols-2"
        >
          <InputField label="Repository Owner / Org" value={repoOwner} onChange={(e) => setRepoOwner(e.target.value)} required placeholder="octocat" />
          <InputField label="Repository Name" value={repoName} onChange={(e) => setRepoName(e.target.value)} required placeholder="sample-service" />
          <InputField label="HTTPS Clone URL" value={cloneUrl} onChange={(e) => setCloneUrl(e.target.value)} required placeholder="https://github.com/octocat/sample-service.git" />
          <InputField label="Default Branch" value={defaultBranch} onChange={(e) => setDefaultBranch(e.target.value)} required />
          <InputField label="Dockerfile Path" value={dockerfilePath} onChange={(e) => setDockerfilePath(e.target.value)} required />
          <div />
          <InputField
            label={repoQuery.data?.hasAccessToken ? 'GitHub Personal Access Token (leave blank to keep existing)' : 'GitHub Personal Access Token'}
            type="password"
            value={accessToken}
            onChange={(e) => setAccessToken(e.target.value)}
            placeholder="ghp_..."
          />
          <InputField
            label={repoQuery.data?.hasWebhookSecret ? 'Webhook Secret (leave blank to keep existing)' : 'GitHub Webhook Secret'}
            type="password"
            value={webhookSecret}
            onChange={(e) => setWebhookSecret(e.target.value)}
            placeholder="Used to verify X-Hub-Signature-256"
          />
          <div className="md:col-span-2 flex justify-end">
            <Button type="submit" loading={saveMutation.isPending}>
              Save Repository Connection
            </Button>
          </div>
        </form>
      </Card>

      {syncResult && (
        <Card title={`Synced GitHub Branches (${syncResult.fullName})`} subtitle={`Default: ${syncResult.defaultBranch}`}>
          <div className="space-y-2 text-xs">
            {syncResult.branches.map((b) => (
              <div key={b.name} className="flex items-center justify-between rounded-lg border border-slate-800 px-3 py-2">
                <div>
                  <span className="font-mono font-semibold text-slate-200">{b.name}</span>
                  <span className="ml-3 font-mono text-slate-400">{b.commitSha.slice(0, 10)}</span>
                </div>
                {b.isProtected && <Badge status="ACTIVE" />}
              </div>
            ))}
          </div>
        </Card>
      )}
    </div>
  );
}
