import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ShieldAlert, Sparkles } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useToast } from '../../context/ToastContext';
import { Badge, Button, Card, ErrorBanner, LoadingState } from '../../components/ui';
import type { ApiResponse, AuditEvent, UserProfile } from '../../types/api';

export function AdministrationPage() {
  const qc = useQueryClient();
  const { pushToast } = useToast();

  const usersQuery = useQuery({
    queryKey: ['admin-users'],
    queryFn: async () => (await apiClient.get<ApiResponse<UserProfile[]>>('/admin/users')).data.data,
  });

  const auditQuery = useQuery({
    queryKey: ['admin-audit'],
    queryFn: async () =>
      (await apiClient.get<ApiResponse<{ content: AuditEvent[] }>>('/admin/audit-events')).data.data.content,
  });

  const toggleRoleMutation = useMutation({
    mutationFn: async ({ userId, roles }: { userId: string; roles: string[] }) =>
      apiClient.patch(`/admin/users/${userId}/roles`, { roles }),
    onSuccess: () => {
      pushToast('User role updated.', 'success');
      void qc.invalidateQueries({ queryKey: ['admin-users'] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  const cleanupMutation = useMutation({
    mutationFn: async () =>
      (await apiClient.post<ApiResponse<{ removedExpiredOrRevokedTokens: number }>>('/admin/maintenance/cleanup')).data.data,
    onSuccess: (res) => {
      pushToast(`Maintenance completed: removed ${res.removedExpiredOrRevokedTokens} stale tokens.`, 'success');
      void qc.invalidateQueries({ queryKey: ['admin-audit'] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  if (usersQuery.isLoading) return <LoadingState label="Loading administration console..." />;
  if (usersQuery.isError) return <ErrorBanner message={extractErrorMessage(usersQuery.error)} />;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-white">Platform Administration</h1>
          <p className="text-sm text-slate-400">User RBAC governance, token maintenance, and immutable audit log</p>
        </div>
        <Button variant="secondary" onClick={() => cleanupMutation.mutate()} loading={cleanupMutation.isPending}>
          <Sparkles className="h-4 w-4" /> Run Token Maintenance
        </Button>
      </div>

      <Card title="Registered Users & Role Assignments">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-slate-800 text-slate-400">
              <tr>
                <th className="py-2 pr-4">User</th>
                <th className="py-2 pr-4">Roles</th>
                <th className="py-2 pr-4">Status</th>
                <th className="py-2 text-right">Role Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/70">
              {(usersQuery.data || []).map((u) => {
                const isUserAdmin = u.roles.includes('ROLE_ADMIN');
                return (
                  <tr key={u.id}>
                    <td className="py-3 pr-4">
                      <p className="font-semibold text-slate-200">{u.fullName}</p>
                      <p className="text-slate-400">{u.email} (@{u.username})</p>
                    </td>
                    <td className="py-3 pr-4">
                      <div className="flex flex-wrap gap-1">
                        {u.roles.map((r) => (
                          <Badge key={r} status={r} />
                        ))}
                      </div>
                    </td>
                    <td className="py-3 pr-4">
                      <Badge status={u.active ? 'ACTIVE' : 'DENIED'} />
                    </td>
                    <td className="py-3 text-right">
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() =>
                          toggleRoleMutation.mutate({
                            userId: u.id,
                            roles: isUserAdmin ? ['ROLE_DEVELOPER'] : ['ROLE_ADMIN', 'ROLE_DEVELOPER'],
                          })
                        }
                      >
                        <ShieldAlert className="h-3.5 w-3.5" />
                        {isUserAdmin ? 'Revoke Admin' : 'Grant Admin'}
                      </Button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </Card>

      <Card title="Immutable Security & Operational Audit Trail">
        {auditQuery.isLoading ? (
          <LoadingState label="Loading audit log..." />
        ) : (
          <div className="space-y-2 text-xs">
            {(auditQuery.data || []).map((ev) => (
              <div key={ev.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-800 px-3 py-2">
                <div>
                  <span className="font-mono font-semibold text-brand-400">{ev.action}</span>{' '}
                  <span className="text-slate-300">on {ev.resourceType}</span>{' '}
                  <span className="text-slate-400">by {ev.actorUsername || 'anonymous'}</span>
                </div>
                <div className="flex items-center gap-2">
                  <Badge status={ev.outcome} />
                  <span className="text-slate-500">{new Date(ev.createdAt).toLocaleString()}</span>
                </div>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  );
}
