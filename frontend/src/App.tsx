import React from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import { ErrorBoundary } from './components/ErrorBoundary';
import { LoadingState } from './components/ui';
import { AppShell } from './layouts/AppShell';
import { LoginPage } from './features/auth/LoginPage';
import { RegisterPage } from './features/auth/RegisterPage';
import { DashboardPage } from './features/dashboard/DashboardPage';
import { ProjectsPage } from './features/projects/ProjectsPage';
import { ProjectDetailsPage } from './features/projects/ProjectDetailsPage';
import { RepositoryIntegrationPage } from './features/projects/RepositoryIntegrationPage';
import { BuildHistoryPage } from './features/builds/BuildHistoryPage';
import { DeploymentManagementPage } from './features/deployments/DeploymentManagementPage';
import { KubernetesResourcesPage } from './features/infrastructure/KubernetesResourcesPage';
import { AwsInfrastructurePage } from './features/infrastructure/AwsInfrastructurePage';
import { MonitoringPage } from './features/monitoring/MonitoringPage';
import { ApplicationLogsPage } from './features/logs/ApplicationLogsPage';
import { NotificationsPage } from './features/notifications/NotificationsPage';
import { UserProfilePage } from './features/profile/UserProfilePage';
import { AdministrationPage } from './features/admin/AdministrationPage';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      staleTime: 5000,
    },
  },
});

function ProtectedRoute({ children, requireAdmin = false }: { children: React.ReactNode; requireAdmin?: boolean }) {
  const { user, loading, isAdmin } = useAuth();
  if (loading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-950 p-6">
        <LoadingState label="Verifying session..." />
      </div>
    );
  }
  if (!user) {
    return <Navigate to="/login" replace />;
  }
  if (requireAdmin && !isAdmin) {
    return <Navigate to="/" replace />;
  }
  return <>{children}</>;
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />

      <Route
        path="/"
        element={
          <ProtectedRoute>
            <AppShell />
          </ProtectedRoute>
        }
      >
        <Route index element={<DashboardPage />} />
        <Route path="projects" element={<ProjectsPage />} />
        <Route path="projects/:projectId" element={<ProjectDetailsPage />} />
        <Route path="projects/:projectId/repository" element={<RepositoryIntegrationPage />} />
        <Route path="builds" element={<BuildHistoryPage />} />
        <Route path="deployments" element={<DeploymentManagementPage />} />
        <Route path="infrastructure/kubernetes" element={<KubernetesResourcesPage />} />
        <Route path="infrastructure/aws" element={<AwsInfrastructurePage />} />
        <Route path="monitoring" element={<MonitoringPage />} />
        <Route path="logs" element={<ApplicationLogsPage />} />
        <Route path="notifications" element={<NotificationsPage />} />
        <Route path="profile" element={<UserProfilePage />} />
        <Route
          path="admin"
          element={
            <ProtectedRoute requireAdmin>
              <AdministrationPage />
            </ProtectedRoute>
          }
        />
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

export default function App() {
  return (
    <ErrorBoundary>
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <ToastProvider>
            <BrowserRouter>
              <AppRoutes />
            </BrowserRouter>
          </ToastProvider>
        </AuthProvider>
      </QueryClientProvider>
    </ErrorBoundary>
  );
}
