import React, { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { apiClient, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { Badge, Button, Card, InputField } from '../../components/ui';

export function UserProfilePage() {
  const { user, refreshUser } = useAuth();
  const { pushToast } = useToast();
  const [fullName, setFullName] = useState(user?.fullName || '');

  const updateMutation = useMutation({
    mutationFn: async () => apiClient.patch('/users/me', { fullName }),
    onSuccess: async () => {
      await refreshUser();
      pushToast('Profile updated.', 'success');
    },
    onError: (err) => pushToast(extractErrorMessage(err), 'error'),
  });

  if (!user) return null;

  return (
    <div className="space-y-6 max-w-2xl">
      <div>
        <h1 className="text-2xl font-bold text-white">User Profile</h1>
        <p className="text-sm text-slate-400">Account identity, roles, and session security</p>
      </div>

      <Card title="Account Details">
        <div className="mb-4 flex flex-wrap gap-2">
          {user.roles.map((r) => (
            <Badge key={r} status={r} />
          ))}
        </div>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            updateMutation.mutate();
          }}
          className="space-y-4"
        >
          <InputField label="Email" value={user.email} disabled />
          <InputField label="Username" value={user.username} disabled />
          <InputField label="Full Name" value={fullName} onChange={(e) => setFullName(e.target.value)} required />
          <Button type="submit" loading={updateMutation.isPending}>
            Save Profile
          </Button>
        </form>
      </Card>
    </div>
  );
}
