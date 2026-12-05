import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCheck } from 'lucide-react';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useToast } from '../../context/ToastContext';
import { Badge, Button, Card, EmptyState, ErrorBanner, LoadingState } from '../../components/ui';
import type { ApiResponse, NotificationItem } from '../../types/api';

export function NotificationsPage() {
  const qc = useQueryClient();
  const { pushToast } = useToast();

  const notifQuery = useQuery({
    queryKey: ['notifications'],
    queryFn: async () =>
      (await apiClient.get<ApiResponse<{ unreadCount: number; items: NotificationItem[] }>>('/notifications')).data.data,
  });

  const markOneMutation = useMutation({
    mutationFn: async (id: string) => apiClient.patch(`/notifications/${id}/read`),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['notifications'] }),
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  const markAllMutation = useMutation({
    mutationFn: async () => apiClient.post('/notifications/read-all'),
    onSuccess: () => {
      pushToast('All notifications marked as read.', 'success');
      void qc.invalidateQueries({ queryKey: ['notifications'] });
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  if (notifQuery.isLoading) return <LoadingState label="Loading notifications..." />;
  if (notifQuery.isError) return <ErrorBanner message={extractErrorMessage(notifQuery.error)} />;

  const items = notifQuery.data?.items || [];

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold text-white">Notifications</h1>
          <p className="text-sm text-slate-400">Build completions, deployment health alerts, and failure notices</p>
        </div>
        {items.some((i) => !i.read) && (
          <Button variant="secondary" onClick={() => markAllMutation.mutate()} loading={markAllMutation.isPending}>
            <CheckCheck className="h-4 w-4" /> Mark All Read
          </Button>
        )}
      </div>

      {items.length === 0 ? (
        <EmptyState title="No notifications" description="You're all caught up. Build and deployment alerts appear here." />
      ) : (
        <div className="space-y-3">
          {items.map((n) => (
            <Card key={n.id} className={n.read ? 'opacity-70' : 'border-brand-500/40'}>
              <div className="flex items-start justify-between gap-4">
                <div>
                  <div className="flex items-center gap-2">
                    <Badge status={n.severity} />
                    <h3 className="text-sm font-semibold text-white">{n.title}</h3>
                  </div>
                  <p className="mt-1.5 text-xs text-slate-300">{n.message}</p>
                  <p className="mt-2 text-[11px] text-slate-500">{new Date(n.createdAt).toLocaleString()}</p>
                </div>
                {!n.read && (
                  <Button size="sm" variant="ghost" onClick={() => markOneMutation.mutate(n.id)}>
                    Mark read
                  </Button>
                )}
              </div>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
}
