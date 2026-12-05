import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { RotateCcw, Rocket, Scaling } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useToast } from '../../context/ToastContext';
import { Badge, Button, Card, ConfirmDialog, EmptyState, ErrorBanner, InputField, LoadingState, SelectField } from '../../components/ui';
import type { ApiResponse, ContainerImage, Deployment, DeploymentEnvironment, Project } from '../../types/api';

export function DeploymentManagementPage() {
  const qc = useQueryClient();
  const { pushToast } = useToast();
  const [selectedProjectId, setSelectedProjectId] = useState('');
  const [selectedEnvId, setSelectedEnvId] = useState('');
  const [selectedImageId, setSelectedImageId] = useState('');
  const [scaleReplicas, setScaleReplicas] = useState(1);
  const [rollbackTarget, setRollbackTarget] = useState<Deployment | null>(null);

  const projectsQuery = useQuery({
    queryKey: ['projects'],
    queryFn: async () => (await apiClient.get<ApiResponse<Project[]>>('/projects')).data.data,
  });

  const deploymentsQuery = useQuery({
    queryKey: ['recent-deployments'],
    queryFn: async () => (await apiClient.get<ApiResponse<Deployment[]>>('/deployments')).data.data,
    refetchInterval: 8000,
  });

  const envsQuery = useQuery({
    queryKey: ['project-envs', selectedProjectId],
    enabled: Boolean(selectedProjectId),
    queryFn: async () => (await apiClient.get<ApiResponse<DeploymentEnvironment[]>>(`/projects/${selectedProjectId}/environments`)).data.data,
  });

  const imagesQuery = useQuery({
    queryKey: ['project-images', selectedProjectId],
    enabled: Boolean(selectedProjectId),
    queryFn: async () => (await apiClient.get<ApiResponse<ContainerImage[]>>(`/projects/${selectedProjectId}/images`)).data.data,
  });

  const deployMutation = useMutation({
    mutationFn: async () =>
      (await apiClient.post<ApiResponse<Deployment>>(`/environments/${selectedEnvId}/deployments`, {
        containerImageId: selectedImageId,
      })).data.data,
    onSuccess: (d) => {
      pushToast(`Deployment rev #${d.revisionNumber} triggered (${d.status}).`, 'success');
      void qc.invalidateQueries({ queryKey: ['recent-deployments'] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  const scaleMutation = useMutation({
    mutationFn: async () =>
      apiClient.patch(`/environments/${selectedEnvId}/scale`, { desiredReplicas: scaleReplicas }),
    onSuccess: () => {
      pushToast(`Scaled environment to ${scaleReplicas} replicas.`, 'success');
      void qc.invalidateQueries({ queryKey: ['project-envs', selectedProjectId] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  const rollbackMutation = useMutation({
    mutationFn: async (deploymentId: string) =>
      (await apiClient.post<ApiResponse<Deployment>>(`/deployments/${deploymentId}/rollback`)).data.data,
    onSuccess: (d) => {
      pushToast(`Rollback rev #${d.revisionNumber} initiated.`, 'success');
      setRollbackTarget(null);
      void qc.invalidateQueries({ queryKey: ['recent-deployments'] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  if (deploymentsQuery.isLoading) return <LoadingState label="Loading deployments..." />;
  if (deploymentsQuery.isError) return <ErrorBanner message={extractErrorMessage(deploymentsQuery.error)} />;

  const deployments = deploymentsQuery.data || [];

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-white">Deployment Management</h1>
        <p className="text-sm text-slate-400">Orchestrate rolling updates, scaling, and rollbacks across Kubernetes and AWS ECS Fargate</p>
      </div>

      <Card title="Deploy or Scale Environment">
        <div className="grid grid-cols-1 gap-4 md:grid-cols-4">
          <SelectField label="Project" value={selectedProjectId} onChange={(e) => { setSelectedProjectId(e.target.value); setSelectedEnvId(''); setSelectedImageId(''); }}>
            <option value="">Select project...</option>
            {(projectsQuery.data || []).map((p) => (
              <option key={p.id} value={p.id}>{p.name}</option>
            ))}
          </SelectField>

          <SelectField label="Environment" value={selectedEnvId} onChange={(e) => setSelectedEnvId(e.target.value)} disabled={!selectedProjectId}>
            <option value="">Select environment...</option>
            {(envsQuery.data || []).map((env) => (
              <option key={env.id} value={env.id}>{env.name} ({env.targetType})</option>
            ))}
          </SelectField>

          <SelectField label="Container Image" value={selectedImageId} onChange={(e) => setSelectedImageId(e.target.value)} disabled={!selectedProjectId}>
            <option value="">Select image...</option>
            {(imagesQuery.data || []).map((img) => (
              <option key={img.id} value={img.id}>{img.imageTag} ({img.scanStatus})</option>
            ))}
          </SelectField>

          <div className="flex items-end">
            <Button
              onClick={() => deployMutation.mutate()}
              disabled={!selectedEnvId || !selectedImageId}
              loading={deployMutation.isPending}
              className="w-full"
            >
              <Rocket className="h-4 w-4" /> Deploy
            </Button>
          </div>
        </div>

        {selectedEnvId && (
          <div className="mt-4 flex flex-wrap items-end gap-3 border-t border-slate-800 pt-4">
            <div className="w-40">
              <InputField label="Desired Replicas" type="number" min={0} max={20} value={scaleReplicas} onChange={(e) => setScaleReplicas(Number(e.target.value))} />
            </div>
            <Button variant="secondary" onClick={() => scaleMutation.mutate()} loading={scaleMutation.isPending}>
              <Scaling className="h-4 w-4" /> Update Replicas
            </Button>
          </div>
        )}
      </Card>

      <Card title="Deployment Revisions">
        {deployments.length === 0 ? (
          <EmptyState title="No deployments executed yet" description="Select a project, environment, and built image above to deploy." />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-slate-800 text-slate-400">
                <tr>
                  <th className="py-2 pr-4">Project / Env</th>
                  <th className="py-2 pr-4">Rev</th>
                  <th className="py-2 pr-4">Image</th>
                  <th className="py-2 pr-4">Target</th>
                  <th className="py-2 pr-4">Status</th>
                  <th className="py-2 pr-4">Duration</th>
                  <th className="py-2 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {deployments.map((d) => (
                  <tr key={d.id}>
                    <td className="py-3 pr-4">
                      <p className="font-semibold text-slate-200">{d.projectName}</p>
                      <p className="text-slate-400">{d.environmentName}</p>
                    </td>
                    <td className="py-3 pr-4 font-mono text-slate-300">#{d.revisionNumber}</td>
                    <td className="py-3 pr-4 font-mono text-slate-300">{d.imageTag}</td>
                    <td className="py-3 pr-4"><Badge status={d.targetType} /></td>
                    <td className="py-3 pr-4">
                      <Badge status={d.status} />
                      {d.failureReason && <p className="mt-1 text-[11px] text-rose-400 max-w-xs">{d.failureReason}</p>}
                    </td>
                    <td className="py-3 pr-4 text-slate-400">{d.durationSeconds != null ? `${d.durationSeconds}s` : '—'}</td>
                    <td className="py-3 text-right">
                      <Button size="sm" variant="secondary" onClick={() => setRollbackTarget(d)}>
                        <RotateCcw className="h-3.5 w-3.5" /> Rollback
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <ConfirmDialog
        open={Boolean(rollbackTarget)}
        title="Rollback Deployment"
        message={`Re-deploy image "${rollbackTarget?.imageTag}" (rev #${rollbackTarget?.revisionNumber}) to ${rollbackTarget?.environmentName}?`}
        confirmLabel="Execute Rollback"
        loading={rollbackMutation.isPending}
        onCancel={() => setRollbackTarget(null)}
        onConfirm={() => rollbackTarget && rollbackMutation.mutate(rollbackTarget.id)}
      />
    </div>
  );
}
