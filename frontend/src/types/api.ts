export interface ApiErrorDetail {
  code: string;
  message: string;
  fieldErrors?: Record<string, string>;
  traceId?: string;
}

export interface ApiResponse<T> {
  success: boolean;
  data: T;
  error?: ApiErrorDetail;
  timestamp: string;
}

export interface UserProfile {
  id: string;
  email: string;
  username: string;
  fullName: string;
  active: boolean;
  roles: string[];
  lastLoginAt?: string;
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserProfile;
}

export interface Project {
  id: string;
  name: string;
  slug: string;
  description?: string;
  ownerId: string;
  ownerUsername: string;
  runtimeType: 'JAVA_SPRING' | 'PYTHON_FLASK' | 'NODE_EXPRESS' | 'REACT_SPA' | 'DOCKER_GENERIC';
  status: 'ACTIVE' | 'ARCHIVED';
  createdAt: string;
  updatedAt: string;
}

export interface DeploymentEnvironment {
  id: string;
  projectId: string;
  name: 'DEV' | 'STAGING' | 'PROD';
  targetType: 'KUBERNETES' | 'AWS_ECS';
  namespaceOrCluster: string;
  desiredReplicas: number;
  cpuMillicores: number;
  memoryMb: number;
  containerPort: number;
  envConfigNonSecret: Record<string, string>;
  autoDeployOnPush: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface RepositoryInfo {
  id: string;
  projectId: string;
  provider: string;
  repoOwner: string;
  repoName: string;
  cloneUrl: string;
  defaultBranch: string;
  dockerfilePath: string;
  hasAccessToken: boolean;
  hasWebhookSecret: boolean;
  lastSyncedAt?: string;
  createdAt: string;
}

export interface GitHubBranchInfo {
  name: string;
  commitSha: string;
  isProtected: boolean;
}

export interface GitHubSyncResponse {
  fullName: string;
  defaultBranch: string;
  isPrivate: boolean;
  htmlUrl: string;
  branches: GitHubBranchInfo[];
}

export interface BuildJob {
  id: string;
  projectId: string;
  projectName: string;
  repositoryId: string;
  buildNumber: number;
  triggerType: string;
  branch: string;
  commitSha?: string;
  commitMessage?: string;
  status: string;
  logStorageUri?: string;
  errorSummary?: string;
  startedAt?: string;
  finishedAt?: string;
  createdAt: string;
}

export interface BuildLogEntry {
  id: number;
  sequenceNo: number;
  stepName: string;
  logLevel: string;
  message: string;
  loggedAt: string;
}

export interface ContainerImage {
  id: string;
  projectId: string;
  buildJobId: string;
  registryUri: string;
  imageTag: string;
  imageDigest?: string;
  sizeBytes?: number;
  scanStatus: string;
  criticalVulns: number;
  highVulns: number;
  scanReportUri?: string;
  retained: boolean;
  pushedAt: string;
}

export interface Deployment {
  id: string;
  projectId: string;
  projectName: string;
  environmentId: string;
  environmentName: string;
  containerImageId: string;
  imageTag: string;
  rollbackFromId?: string;
  revisionNumber: number;
  targetType: string;
  status: string;
  externalResourceId?: string;
  serviceEndpoint?: string;
  failureReason?: string;
  durationSeconds?: number;
  startedAt: string;
  completedAt?: string;
}

export interface NotificationItem {
  id: string;
  severity: string;
  title: string;
  message: string;
  linkPath?: string;
  read: boolean;
  createdAt: string;
}

export interface AuditEvent {
  id: string;
  actorUserId?: string;
  actorUsername?: string;
  action: string;
  resourceType: string;
  resourceId?: string;
  outcome: string;
  ipAddress?: string;
  details: Record<string, unknown>;
  createdAt: string;
}
