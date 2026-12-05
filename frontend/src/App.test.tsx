import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, expect, it, vi, beforeEach } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthProvider } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import { LoginPage } from './features/auth/LoginPage';
import { RegisterPage } from './features/auth/RegisterPage';
import { ProjectsPage } from './features/projects/ProjectsPage';
import { Badge, EmptyState, ErrorBanner } from './components/ui';
import { apiClient, TOKEN_STORAGE_KEY } from './api/client';

describe('CloudOps Frontend UI & Workflow Tests', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('renders reusable Badge, EmptyState, and ErrorBanner components', () => {
    render(
      <div>
        <Badge status="HEALTHY" />
        <EmptyState title="No items" description="Create an item first" />
        <ErrorBanner title="Error" message="Credentials missing" />
      </div>
    );
    expect(screen.getByText('HEALTHY')).toBeInTheDocument();
    expect(screen.getByText('No items')).toBeInTheDocument();
    expect(screen.getByText('Credentials missing')).toBeInTheDocument();
  });

  it('validates login form and displays API errors cleanly', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValueOnce({
      isAxiosError: true,
      response: { data: { error: { message: 'Invalid or expired authentication credentials.' } } },
    });

    const qc = new QueryClient();
    render(
      <QueryClientProvider client={qc}>
        <AuthProvider>
          <ToastProvider>
            <MemoryRouter initialEntries={['/login']}>
              <Routes>
                <Route path="/login" element={<LoginPage />} />
              </Routes>
            </MemoryRouter>
          </ToastProvider>
        </AuthProvider>
      </QueryClientProvider>
    );

    fireEvent.change(screen.getByLabelText(/Email or Username/i), { target: { value: 'dev@cloudops.local' } });
    fireEvent.change(screen.getByLabelText(/Password/i), { target: { value: 'wrongpass' } });
    fireEvent.click(screen.getByRole('button', { name: /Sign in/i }));

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent(/Invalid or expired authentication credentials/i);
    });
  });

  it('validates short password on registration form before API call', async () => {
    const postSpy = vi.spyOn(apiClient, 'post');
    const qc = new QueryClient();
    render(
      <QueryClientProvider client={qc}>
        <AuthProvider>
          <ToastProvider>
            <MemoryRouter initialEntries={['/register']}>
              <Routes>
                <Route path="/register" element={<RegisterPage />} />
              </Routes>
            </MemoryRouter>
          </ToastProvider>
        </AuthProvider>
      </QueryClientProvider>
    );

    fireEvent.change(screen.getByLabelText(/Full Name/i), { target: { value: 'Alex' } });
    fireEvent.change(screen.getByLabelText(/Username/i), { target: { value: 'alex' } });
    fireEvent.change(screen.getByLabelText(/Email Address/i), { target: { value: 'alex@cloudops.local' } });
    fireEvent.change(screen.getByLabelText(/Password/i), { target: { value: 'short' } });
    fireEvent.click(screen.getByRole('button', { name: /Create Account/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent(/at least 8 characters/i);
    expect(postSpy).not.toHaveBeenCalled();
  });

  it('fetches and displays projects from the API', async () => {
    localStorage.setItem(TOKEN_STORAGE_KEY, 'fake-token');
    vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/users/me') {
        return {
          data: {
            success: true,
            data: {
              id: 'u1',
              email: 'dev@cloudops.local',
              username: 'dev1',
              fullName: 'Dev User',
              active: true,
              roles: ['ROLE_DEVELOPER'],
              createdAt: new Date().toISOString(),
            },
          },
        };
      }
      if (url === '/projects') {
        return {
          data: {
            success: true,
            data: [
              {
                id: 'p1',
                name: 'Billing API',
                slug: 'billing-api',
                description: 'Handles invoicing',
                ownerId: 'u1',
                ownerUsername: 'dev1',
                runtimeType: 'JAVA_SPRING',
                status: 'ACTIVE',
                createdAt: new Date().toISOString(),
                updatedAt: new Date().toISOString(),
              },
            ],
          },
        };
      }
      return { data: { success: true, data: [] } };
    });

    const qc = new QueryClient();
    render(
      <QueryClientProvider client={qc}>
        <AuthProvider>
          <ToastProvider>
            <MemoryRouter initialEntries={['/projects']}>
              <Routes>
                <Route path="/projects" element={<ProjectsPage />} />
              </Routes>
            </MemoryRouter>
          </ToastProvider>
        </AuthProvider>
      </QueryClientProvider>
    );

    expect(await screen.findByText('Billing API')).toBeInTheDocument();
    expect(screen.getByText('billing-api')).toBeInTheDocument();
  });
});
