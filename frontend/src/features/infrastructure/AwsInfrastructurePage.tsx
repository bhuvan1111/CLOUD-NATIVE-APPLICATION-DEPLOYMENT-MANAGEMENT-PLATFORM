import { useQuery } from '@tanstack/react-query';
import { RefreshCw } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { Badge, Button, Card, EmptyState, ErrorBanner, LoadingState } from '../../components/ui';
import type { ApiResponse } from '../../types/api';

interface AwsOverview {
  providerStatus: string;
  region: string;
  endpointMode?: string;
  accountId?: string;
  callerArn?: string;
  storageProvider: string;
  configuredS3Bucket?: string;
  configuredEcsCluster?: string;
  configuredEcrRegistry?: string;
  diagnostic?: string;
  ecsClusters: Array<{ clusterName: string; status: string; runningTasksCount: number; activeServicesCount: number }>;
  ecrRepositories: Array<{ repositoryName: string; repositoryUri: string }>;
  s3Status: Record<string, string>;
}

export function AwsInfrastructurePage() {
  const awsQuery = useQuery({
    queryKey: ['aws-overview'],
    queryFn: async () => (await apiClient.get<ApiResponse<AwsOverview>>('/infrastructure/aws/overview')).data.data,
  });

  if (awsQuery.isLoading) return <LoadingState label="Inspecting AWS ECS, ECR, and S3..." />;
  if (awsQuery.isError) return <ErrorBanner message={extractErrorMessage(awsQuery.error)} />;

  const data = awsQuery.data!;

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold text-white">AWS Infrastructure Overview</h1>
          <p className="text-sm text-slate-400">Live STS, ECS Fargate, ECR, and S3 inspection via AWS SDK v2</p>
        </div>
        <Button variant="secondary" onClick={() => awsQuery.refetch()}>
          <RefreshCw className="h-4 w-4" /> Refresh
        </Button>
      </div>

      <Card title="AWS Account & Provider Status">
        <div className="flex flex-wrap items-center gap-3 text-sm">
          <Badge status={data.providerStatus} />
          <span className="text-slate-300">Region: <span className="font-mono">{data.region}</span></span>
          <span className="text-slate-300">Storage: <span className="font-mono">{data.storageProvider}</span></span>
          {data.accountId && <span className="text-slate-300">Account: <span className="font-mono">{data.accountId}</span></span>}
          {data.s3Status?.status && (
            <span className="text-slate-300">
              S3 Bucket ({data.s3Status.bucket || data.configuredS3Bucket || 'default'}): <Badge status={data.s3Status.status} />
            </span>
          )}
        </div>
        {data.callerArn && (
          <p className="mt-2 font-mono text-xs text-slate-400">
            Identity: {data.callerArn} {data.endpointMode ? `• ${data.endpointMode}` : ''}
          </p>
        )}
        {data.diagnostic && <p className="mt-3 text-xs text-amber-300">{data.diagnostic}</p>}
      </Card>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card title="ECS Fargate Clusters">
          {data.ecsClusters.length === 0 ? (
            <EmptyState title="No ECS Clusters Reported" description={`Configured cluster: ${data.configuredEcsCluster || 'none'}`} />
          ) : (
            <div className="space-y-2 text-xs">
              {data.ecsClusters.map((c) => (
                <div key={c.clusterName} className="flex items-center justify-between rounded-lg border border-slate-800 p-3">
                  <div>
                    <p className="font-semibold text-slate-200">{c.clusterName}</p>
                    <p className="text-slate-400">Running tasks: {c.runningTasksCount} • Services: {c.activeServicesCount}</p>
                  </div>
                  <Badge status={c.status} />
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card title="ECR Container Repositories">
          {data.ecrRepositories.length === 0 ? (
            <EmptyState title="No ECR Repositories Listed" description="Configure AWS credentials and Terraform ECR modules to populate repositories." />
          ) : (
            <div className="space-y-2 text-xs">
              {data.ecrRepositories.map((r) => (
                <div key={r.repositoryName} className="rounded-lg border border-slate-800 p-3">
                  <p className="font-semibold text-slate-200">{r.repositoryName}</p>
                  <p className="mt-1 font-mono text-slate-400 break-all">{r.repositoryUri}</p>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
