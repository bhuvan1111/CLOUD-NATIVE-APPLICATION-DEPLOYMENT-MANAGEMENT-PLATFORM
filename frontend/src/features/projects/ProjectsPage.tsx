import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Plus, Trash2, ArrowRight } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useToast } from '../../context/ToastContext';
import {
  Badge,
  Button,
  Card,
  ConfirmDialog,
  EmptyState,
  ErrorBanner,
  InputField,
  LoadingState,
  SelectField,
} from '../../components/ui';
import type { ApiResponse, Project } from '../../types/api';

export function ProjectsPage() {
  const qc = useQueryClient();
  const { pushToast } = useToast();
  const [showCreate, setShowCreate] = useState(false);
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [runtimeType, setRuntimeType] = useState('JAVA_SPRING');
  const [deleteTarget, setDeleteTarget] = useState<Project | null>(null);

  const projectsQuery = useQuery({
    queryKey: ['projects'],
    queryFn: async () => (await apiClient.get<ApiResponse<Project[]>>('/projects')).data.data,
  });

  const createMutation = useMutation({
    mutationFn: async () =>
      (await apiClient.post<ApiResponse<Project>>('/projects', { name, description, runtimeType })).data.data,
    onSuccess: () => {
      pushToast('Project created successfully.', 'success');
      setShowCreate(false);
      setName('');
      setDescription('');
      void qc.invalidateQueries({ queryKey: ['projects'] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  const deleteMutation = useMutation({
    mutationFn: async (id: string) => apiClient.delete(`/projects/${id}`),
    onSuccess: () => {
      pushToast('Project deleted.', 'success');
      setDeleteTarget(null);
      void qc.invalidateQueries({ queryKey: ['projects'] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  if (projectsQuery.isLoading) return <LoadingState label="Loading projects..." />;
  if (projectsQuery.isError) return <ErrorBanner message={extractErrorMessage(projectsQuery.error)} />;

  const projects = projectsQuery.data || [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-white">Projects</h1>
          <p className="text-sm text-slate-400">Register cloud-native applications, environments, and GitHub repositories</p>
        </div>
        <Button onClick={() => setShowCreate((v) => !v)}>
          <Plus className="h-4 w-4" />
          New Project
        </Button>
      </div>

      {showCreate && (
        <Card title="Create Project">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              createMutation.mutate();
            }}
            className="grid grid-cols-1 gap-4 md:grid-cols-3"
          >
            <InputField label="Project Name" value={name} onChange={(e) => setName(e.target.value)} required placeholder="Orders API" />
            <SelectField label="Runtime Stack" value={runtimeType} onChange={(e) => setRuntimeType(e.target.value)}>
              <option value="JAVA_SPRING">Java / Spring Boot</option>
              <option value="PYTHON_FLASK">Python / Flask</option>
              <option value="NODE_EXPRESS">Node.js / Express</option>
              <option value="REACT_SPA">React SPA</option>
              <option value="DOCKER_GENERIC">Generic Dockerfile</option>
            </SelectField>
            <InputField label="Description" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Core billing microservice" />
            <div className="md:col-span-3 flex justify-end gap-2">
              <Button type="button" variant="secondary" onClick={() => setShowCreate(false)}>
                Cancel
              </Button>
              <Button type="submit" loading={createMutation.isPending}>
                Create Project
              </Button>
            </div>
          </form>
        </Card>
      )}

      {projects.length === 0 ? (
        <EmptyState
          title="No projects registered yet"
          description="Create your first project to connect a GitHub repository, configure environments, and automate deployments."
          action={<Button onClick={() => setShowCreate(true)}>Create Project</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
          {projects.map((p) => (
            <Card key={p.id} className="flex flex-col justify-between">
              <div>
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <h3 className="font-semibold text-white">{p.name}</h3>
                    <p className="text-xs font-mono text-slate-400">{p.slug}</p>
                  </div>
                  <Badge status={p.status} />
                </div>
                <p className="mt-3 text-xs text-slate-300 line-clamp-2">{p.description || 'No description provided.'}</p>
                <p className="mt-3 text-[11px] text-slate-400">Runtime: <span className="text-slate-200">{p.runtimeType}</span></p>
              </div>
              <div className="mt-5 flex items-center justify-between border-t border-slate-800 pt-3">
                <Link
                  to={`/projects/${p.id}`}
                  className="inline-flex items-center gap-1.5 text-xs font-medium text-brand-400 hover:text-brand-300"
                >
                  Manage Project <ArrowRight className="h-3.5 w-3.5" />
                </Link>
                <button
                  onClick={() => setDeleteTarget(p)}
                  aria-label={`Delete ${p.name}`}
                  className="text-slate-500 hover:text-rose-400"
                >
                  <Trash2 className="h-4 w-4" />
                </button>
              </div>
            </Card>
          ))}
        </div>
      )}

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="Delete Project"
        message={`Are you sure you want to delete "${deleteTarget?.name}"? All environments, build logs, and deployment history will be removed.`}
        confirmLabel="Delete Project"
        loading={deleteMutation.isPending}
        onCancel={() => setDeleteTarget(null)}
        onConfirm={() => deleteTarget && deleteMutation.mutate(deleteTarget.id)}
      />
    </div>
  );
}
