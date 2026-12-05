import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { GitBranch, Hammer, Plus, Rocket } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useToast } from '../../context/ToastContext';
import { Badge, Button, Card, EmptyState, ErrorBanner, InputField, LoadingState, SelectField } from '../../components/ui';
import type { ApiResponse, AuditEvent, BuildJob, ContainerImage, DeploymentEnvironment, Project, RepositoryInfo } from '../../types/api';

export function ProjectDetailsPage() {
  const { projectId } = useParams<{ projectId: string }>();
  const qc = useQueryClient();
  const { pushToast } = useToast();

  const [envName, setEnvName] = useState<'DEV' | 'STAGING' | 'PROD'>('DEV');
  const [targetType, setTargetType] = useState<'KUBERNETES' | 'AWS_ECS'>('KUBERNETES');
  const [cluster, setCluster] = useState('cloudops-apps');
  const [replicas, setReplicas] = useState(1);
  const [port, setPort] = useState(8080);

  const projectQuery = useQuery({
    queryKey: ['project', projectId],
    queryFn: async () => (await apiClient.get<ApiResponse<Project>>(`/projects/${projectId}`)).data.data,
  });

  const envsQuery = useQuery({
    queryKey: ['project-envs', projectId],
    queryFn: async () => (await apiClient.get<ApiResponse<DeploymentEnvironment[]>>(`/projects/${projectId}/environments`)).data.data,
  });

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

  const imagesQuery = useQuery({
    queryKey: ['project-images', projectId],
    queryFn: async () => (await apiClient.get<ApiResponse<ContainerImage[]>>(`/projects/${projectId}/images`)).data.data,
  });

  const historyQuery = useQuery({
    queryKey: ['project-history', projectId],
    queryFn: async () => (await apiClient.get<ApiResponse<AuditEvent[]>>(`/projects/${projectId}/history`)).data.data,
  });

  const createEnvMutation = useMutation({
    mutationFn: async () =>
      (
        await apiClient.post<ApiResponse<DeploymentEnvironment>>(`/projects/${projectId}/environments`, {
          name: envName,
          targetType,
          namespaceOrCluster: cluster,
          desiredReplicas: replicas,
          cpuMillicores: 250,
          memoryMb: 512,
          containerPort: port,
          envConfigNonSecret: { CLOUDOPS_ENV: envName },
          autoDeployOnPush: false,
        })
      ).data.data,
    onSuccess: () => {
      pushToast('Deployment environment configured.', 'success');
      void qc.invalidateQueries({ queryKey: ['project-envs', projectId] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  const triggerBuildMutation = useMutation({
    mutationFn: async () => (await apiClient.post<ApiResponse<BuildJob>>(`/projects/${projectId}/builds`, {})).data.data,
    onSuccess: (job) => {
      pushToast(`Build #${job.buildNumber} queued (${job.status}).`, 'success');
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  if (projectQuery.isLoading) return <LoadingState label="Loading project details..." />;
  if (projectQuery.isError) return <ErrorBanner message={extractErrorMessage(projectQuery.error)} />;

  const project = projectQuery.data!;
  const envs = envsQuery.data || [];
  const images = imagesQuery.data || [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <div className="flex items-center gap-3">
            <h1 className="text-2xl font-bold text-white">{project.name}</h1>
            <Badge status={project.status} />
          </div>
          <p className="mt-1 text-sm text-slate-400">
            Slug: <span className="font-mono text-slate-200">{project.slug}</span> • Runtime: {project.runtimeType}
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Link to={`/projects/${project.id}/repository`}>
            <Button variant="secondary">
              <GitBranch className="h-4 w-4" />
              {repoQuery.data ? 'Repository Settings' : 'Connect GitHub'}
            </Button>
          </Link>
          <Button onClick={() => triggerBuildMutation.mutate()} loading={triggerBuildMutation.isPending}>
            <Hammer className="h-4 w-4" />
            Trigger Build
          </Button>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card title="GitHub Repository" subtitle="Encrypted PAT and webhook configuration">
          {repoQuery.data ? (
            <div className="space-y-2 text-sm">
              <p className="text-slate-200 font-medium">
                {repoQuery.data.repoOwner}/{repoQuery.data.repoName}
              </p>
              <p className="text-xs text-slate-400">Branch: {repoQuery.data.defaultBranch} • Dockerfile: {repoQuery.data.dockerfilePath}</p>
              <div className="flex gap-2 pt-2">
                <Badge status={repoQuery.data.hasAccessToken ? 'CONNECTED' : 'INFO'} />
                <span className="text-xs text-slate-400">
                  {repoQuery.data.hasAccessToken ? 'Token encrypted (AES-256-GCM)' : 'Public repo mode'}
                </span>
              </div>
            </div>
          ) : (
            <EmptyState
              title="No repository linked"
              description="Connect a GitHub repository to enable builds and webhooks."
              action={
                <Link to={`/projects/${project.id}/repository`}>
                  <Button size="sm">Connect Repository</Button>
                </Link>
              }
            />
          )}
        </Card>

        <Card title="Container Images" subtitle="Versioned images with Trivy CVE scan status">
          {images.length === 0 ? (
            <EmptyState title="No images published" description="Run a successful build to publish a container image." />
          ) : (
            <div className="space-y-2">
              {images.slice(0, 5).map((img) => (
                <div key={img.id} className="flex items-center justify-between rounded-lg border border-slate-800 p-3 text-xs">
                  <div>
                    <p className="font-mono text-slate-200">{img.imageTag}</p>
                    <p className="text-slate-400">Critical: {img.criticalVulns} • High: {img.highVulns}</p>
                  </div>
                  <Badge status={img.scanStatus} />
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      <Card title="Deployment Environments" subtitle="Configure Kubernetes or AWS ECS Fargate targets">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            createEnvMutation.mutate();
          }}
          className="mb-6 grid grid-cols-1 gap-3 rounded-lg border border-slate-800 bg-slate-950/60 p-4 md:grid-cols-6"
        >
          <SelectField label="Environment" value={envName} onChange={(e) => setEnvName(e.target.value as 'DEV' | 'STAGING' | 'PROD')}>
            <option value="DEV">DEV</option>
            <option value="STAGING">STAGING</option>
            <option value="PROD">PROD</option>
          </SelectField>
          <SelectField label="Target" value={targetType} onChange={(e) => setTargetType(e.target.value as 'KUBERNETES' | 'AWS_ECS')}>
            <option value="KUBERNETES">Kubernetes</option>
            <option value="AWS_ECS">AWS ECS Fargate</option>
          </SelectField>
          <InputField label="Namespace / Cluster" value={cluster} onChange={(e) => setCluster(e.target.value)} required />
          <InputField label="Replicas" type="number" min={0} max={20} value={replicas} onChange={(e) => setReplicas(Number(e.target.value))} required />
          <InputField label="Port" type="number" min={1} max={65535} value={port} onChange={(e) => setPort(Number(e.target.value))} required />
          <div className="flex items-end">
            <Button type="submit" loading={createEnvMutation.isPending} className="w-full">
              <Plus className="h-4 w-4" /> Add Env
            </Button>
          </div>
        </form>

        {envs.length === 0 ? (
          <EmptyState title="No environments configured" description="Add DEV, STAGING, or PROD above." />
        ) : (
          <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
            {envs.map((env) => (
              <div key={env.id} className="rounded-lg border border-slate-800 bg-slate-950/40 p-4">
                <div className="flex items-center justify-between">
                  <span className="font-semibold text-white">{env.name}</span>
                  <Badge status={env.targetType} />
                </div>
                <p className="mt-2 text-xs text-slate-400">
                  Target: <span className="font-mono text-slate-200">{env.namespaceOrCluster}</span>
                </p>
                <p className="text-xs text-slate-400">
                  Replicas: {env.desiredReplicas} • Port: {env.containerPort}
                </p>
                <Link to="/deployments" className="mt-3 inline-flex items-center gap-1 text-xs text-brand-400 hover:underline">
                  <Rocket className="h-3.5 w-3.5" /> Deploy to {env.name}
                </Link>
              </div>
            ))}
          </div>
        )}
      </Card>

      <Card title="Project Audit History">
        {(historyQuery.data || []).length === 0 ? (
          <p className="text-xs text-slate-400">No history events recorded yet.</p>
        ) : (
          <div className="space-y-2 text-xs">
            {(historyQuery.data || []).slice(0, 10).map((ev) => (
              <div key={ev.id} className="flex items-center justify-between border-b border-slate-800/70 pb-2">
                <span className="text-slate-200">
                  <span className="font-mono text-brand-400">{ev.action}</span> by {ev.actorUsername || 'system'}
                </span>
                <span className="text-slate-500">{new Date(ev.createdAt).toLocaleString()}</span>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  );
}
