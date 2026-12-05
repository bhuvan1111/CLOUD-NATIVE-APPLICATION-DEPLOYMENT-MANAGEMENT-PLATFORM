import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Activity, FolderGit2, Hammer, Rocket, AlertCircle } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { Badge, Card, EmptyState, ErrorBanner, LoadingState } from '../../components/ui';
import type { ApiResponse, BuildJob, Deployment } from '../../types/api';

interface MonitoringSummary {
  projectCount: number;
  totalRecentBuilds: number;
  succeededBuilds: number;
  failedBuilds: number;
  totalRecentDeployments: number;
  healthyDeployments: number;
  failedDeployments: number;
  averageDeploymentDurationSeconds: number;
  prometheusStatus: string;
  failedDeploymentHistory: Array<{
    deploymentId: string;
    projectName: string;
    environment: string;
    revision: number;
    targetType: string;
    status: string;
    failureReason: string;
    startedAt: string;
  }>;
}

export function DashboardPage() {
  const summaryQuery = useQuery({
    queryKey: ['monitoring-summary'],
    queryFn: async () => (await apiClient.get<ApiResponse<MonitoringSummary>>('/monitoring/summary')).data.data,
  });

  const buildsQuery = useQuery({
    queryKey: ['recent-builds'],
    queryFn: async () => (await apiClient.get<ApiResponse<BuildJob[]>>('/builds')).data.data,
  });

  const deploymentsQuery = useQuery({
    queryKey: ['recent-deployments'],
    queryFn: async () => (await apiClient.get<ApiResponse<Deployment[]>>('/deployments')).data.data,
  });

  if (summaryQuery.isLoading) return <LoadingState label="Loading platform telemetry..." />;
  if (summaryQuery.isError) return <ErrorBanner message={extractErrorMessage(summaryQuery.error)} />;

  const summary = summaryQuery.data!;
  const stats = [
    { label: 'Active Projects', value: summary.projectCount, icon: FolderGit2, to: '/projects' },
    { label: 'Builds Succeeded / Total', value: `${summary.succeededBuilds} / ${summary.totalRecentBuilds}`, icon: Hammer, to: '/builds' },
    { label: 'Healthy Deployments', value: `${summary.healthyDeployments} / ${summary.totalRecentDeployments}`, icon: Rocket, to: '/deployments' },
    { label: 'Avg Deploy Duration', value: `${summary.averageDeploymentDurationSeconds}s`, icon: Activity, to: '/monitoring' },
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-white">Platform Overview</h1>
          <p className="text-sm text-slate-400">Real-time control plane metrics from PostgreSQL, Prometheus, and AWS</p>
        </div>
        <div className="flex items-center gap-2 text-xs text-slate-400">
          <span>Prometheus:</span>
          <Badge status={summary.prometheusStatus} />
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {stats.map((s) => {
          const Icon = s.icon;
          return (
            <Link key={s.label} to={s.to} className="block rounded-xl border border-slate-800 bg-slate-900/70 p-5 hover:border-brand-500/50 transition">
              <div className="flex items-center justify-between">
                <span className="text-xs font-medium text-slate-400">{s.label}</span>
                <Icon className="h-4 w-4 text-brand-400" />
              </div>
              <p className="mt-2 text-2xl font-bold text-white">{s.value}</p>
            </Link>
          );
        })}
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card
          title="Recent Build Jobs"
          action={<Link to="/builds" className="text-xs text-brand-400 hover:underline">View all</Link>}
        >
          {buildsQuery.isLoading ? (
            <LoadingState label="Loading builds..." />
          ) : buildsQuery.data && buildsQuery.data.length > 0 ? (
            <div className="divide-y divide-slate-800">
              {buildsQuery.data.slice(0, 5).map((b) => (
                <div key={b.id} className="flex items-center justify-between py-2.5 text-sm">
                  <div>
                    <p className="font-medium text-slate-200">{b.projectName} #{b.buildNumber}</p>
                    <p className="text-xs text-slate-400">{b.branch} • {b.triggerType}</p>
                  </div>
                  <Badge status={b.status} />
                </div>
              ))}
            </div>
          ) : (
            <EmptyState title="No builds recorded" description="Create a project, connect GitHub, and trigger your first build." />
          )}
        </Card>

        <Card
          title="Recent Deployments"
          action={<Link to="/deployments" className="text-xs text-brand-400 hover:underline">Manage</Link>}
        >
          {deploymentsQuery.isLoading ? (
            <LoadingState label="Loading deployments..." />
          ) : deploymentsQuery.data && deploymentsQuery.data.length > 0 ? (
            <div className="divide-y divide-slate-800">
              {deploymentsQuery.data.slice(0, 5).map((d) => (
                <div key={d.id} className="flex items-center justify-between py-2.5 text-sm">
                  <div>
                    <p className="font-medium text-slate-200">{d.projectName} ({d.environmentName} rev #{d.revisionNumber})</p>
                    <p className="text-xs text-slate-400">{d.targetType} • {d.imageTag}</p>
                  </div>
                  <Badge status={d.status} />
                </div>
              ))}
            </div>
          ) : (
            <EmptyState title="No deployments yet" description="Build an image and deploy to Kubernetes or AWS ECS Fargate." />
          )}
        </Card>
      </div>

      {summary.failedDeploymentHistory.length > 0 && (
        <Card title="Failed Deployment History" subtitle="Recent deployment failures requiring attention or rollback">
          <div className="space-y-2">
            {summary.failedDeploymentHistory.map((item) => (
              <div key={item.deploymentId} className="flex items-start gap-3 rounded-lg border border-rose-900/50 bg-rose-950/30 p-3 text-xs">
                <AlertCircle className="h-4 w-4 shrink-0 text-rose-400 mt-0.5" />
                <div>
                  <p className="font-semibold text-rose-200">
                    {item.projectName} / {item.environment} rev #{item.revision} ({item.targetType})
                  </p>
                  <p className="mt-0.5 text-rose-300/90">{item.failureReason}</p>
                </div>
              </div>
            ))}
          </div>
        </Card>
      )}
    </div>
  );
}
