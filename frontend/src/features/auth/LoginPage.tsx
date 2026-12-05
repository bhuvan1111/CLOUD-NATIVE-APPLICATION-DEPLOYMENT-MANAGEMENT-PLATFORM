import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Server } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { extractErrorMessage } from '../../api/client';
import { Button, ErrorBanner, InputField } from '../../components/ui';

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    if (!identifier.trim() || !password) {
      setError('Email or username and password are required.');
      return;
    }
    setSubmitting(true);
    try {
      await login(identifier.trim(), password);
      navigate('/');
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen flex items-center justify-center bg-slate-950 p-4">
      <div className="w-full max-w-md rounded-2xl border border-slate-800 bg-slate-900/90 p-8 shadow-2xl">
        <div className="flex items-center gap-3 mb-6">
          <span className="flex h-10 w-10 items-center justify-center rounded-xl bg-brand-600 text-white">
            <Server className="h-5 w-5" />
          </span>
          <div>
            <h1 className="text-xl font-bold text-white">Sign in to CloudOps</h1>
            <p className="text-xs text-slate-400">Cloud-Native Deployment &amp; Management Platform</p>
          </div>
        </div>

        {error && (
          <div className="mb-4">
            <ErrorBanner title="Authentication Failed" message={error} />
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <InputField
            label="Email or Username"
            type="text"
            placeholder="developer@cloudops.local"
            value={identifier}
            onChange={(e) => setIdentifier(e.target.value)}
            required
          />
          <InputField
            label="Password"
            type="password"
            placeholder="••••••••"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />
          <Button type="submit" loading={submitting} className="w-full">
            Sign in
          </Button>
        </form>

        <p className="mt-6 text-center text-xs text-slate-400">
          New to CloudOps?{' '}
          <Link to="/register" className="font-medium text-brand-400 hover:text-brand-300">
            Create a developer account
          </Link>
        </p>
      </div>
    </div>
  );
}
