import React from 'react';
import { AlertTriangle, Inbox, Loader2 } from 'lucide-react';

export function Button({
  variant = 'primary',
  size = 'md',
  loading = false,
  className = '',
  children,
  disabled,
  ...props
}: React.ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: 'primary' | 'secondary' | 'danger' | 'ghost';
  size?: 'sm' | 'md';
  loading?: boolean;
}) {
  const base =
    'inline-flex items-center justify-center gap-2 rounded-lg font-medium transition focus:outline-none focus:ring-2 focus:ring-brand-500/50 disabled:opacity-50 disabled:cursor-not-allowed';
  const variants = {
    primary: 'bg-brand-600 text-white hover:bg-brand-500 shadow-sm',
    secondary: 'border border-slate-700 bg-slate-800/80 text-slate-100 hover:bg-slate-700/80',
    danger: 'bg-rose-600 text-white hover:bg-rose-500',
    ghost: 'text-slate-300 hover:bg-slate-800 hover:text-white',
  };
  const sizes = {
    sm: 'px-3 py-1.5 text-xs',
    md: 'px-4 py-2 text-sm',
  };
  return (
    <button
      disabled={disabled || loading}
      className={`${base} ${variants[variant]} ${sizes[size]} ${className}`}
      {...props}
    >
      {loading && <Loader2 className="h-4 w-4 animate-spin" />}
      {children}
    </button>
  );
}

export function Card({
  title,
  subtitle,
  action,
  className = '',
  children,
}: {
  title?: string;
  subtitle?: string;
  action?: React.ReactNode;
  className?: string;
  children: React.ReactNode;
}) {
  return (
    <section className={`rounded-xl border border-slate-800 bg-slate-900/70 p-5 shadow-sm ${className}`}>
      {(title || action) && (
        <div className="mb-4 flex flex-wrap items-start justify-between gap-2">
          <div>
            {title && <h2 className="text-base font-semibold text-slate-100">{title}</h2>}
            {subtitle && <p className="mt-0.5 text-xs text-slate-400">{subtitle}</p>}
          </div>
          {action}
        </div>
      )}
      {children}
    </section>
  );
}

export function Badge({ status }: { status: string }) {
  const normalized = (status || 'UNKNOWN').toUpperCase();
  let tone = 'border-slate-700 bg-slate-800 text-slate-300';
  if (['HEALTHY', 'SUCCEEDED', 'ACTIVE', 'CONNECTED', 'PASSED', 'ACCESSIBLE', 'ROLE_ADMIN'].includes(normalized)) {
    tone = 'border-emerald-700/60 bg-emerald-950/70 text-emerald-300';
  } else if (['IN_PROGRESS', 'BUILDING', 'CLONING', 'SCANNING', 'PUSHING', 'QUEUED', 'PENDING', 'ROLLED_BACK', 'INFO'].includes(normalized)) {
    tone = 'border-sky-700/60 bg-sky-950/70 text-sky-300';
  } else if (['WARNING', 'DEGRADED', 'CREDENTIALS_MISSING', 'CLUSTER_UNREACHABLE', 'UNAVAILABLE', 'SCANNER_UNAVAILABLE'].includes(normalized)) {
    tone = 'border-amber-700/60 bg-amber-950/70 text-amber-300';
  } else if (['FAILED', 'ROLLBACK_FAILED', 'ERROR', 'DENIED', 'BLOCKED_CRITICAL_CVE', 'AWS_ERROR'].includes(normalized)) {
    tone = 'border-rose-700/60 bg-rose-950/70 text-rose-300';
  }
  return (
    <span className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium ${tone}`}>
      {normalized}
    </span>
  );
}

export function InputField({
  label,
  error,
  id,
  ...props
}: React.InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }) {
  const inputId = id || label.toLowerCase().replace(/[^a-z0-9]+/g, '-');
  return (
    <div className="space-y-1.5">
      <label htmlFor={inputId} className="block text-xs font-medium text-slate-300">
        {label}
      </label>
      <input
        id={inputId}
        className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100 placeholder-slate-500 focus:border-brand-500 focus:outline-none focus:ring-1 focus:ring-brand-500"
        {...props}
      />
      {error && <p className="text-xs text-rose-400">{error}</p>}
    </div>
  );
}

export function SelectField({
  label,
  id,
  children,
  ...props
}: React.SelectHTMLAttributes<HTMLSelectElement> & { label: string }) {
  const selectId = id || label.toLowerCase().replace(/[^a-z0-9]+/g, '-');
  return (
    <div className="space-y-1.5">
      <label htmlFor={selectId} className="block text-xs font-medium text-slate-300">
        {label}
      </label>
      <select
        id={selectId}
        className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100 focus:border-brand-500 focus:outline-none focus:ring-1 focus:ring-brand-500"
        {...props}
      >
        {children}
      </select>
    </div>
  );
}

export function LoadingState({ label = 'Loading data...' }: { label?: string }) {
  return (
    <div className="flex flex-col items-center justify-center rounded-xl border border-slate-800 bg-slate-900/50 py-12 text-slate-400">
      <Loader2 className="h-6 w-6 animate-spin text-brand-500" />
      <p className="mt-3 text-sm">{label}</p>
    </div>
  );
}

export function EmptyState({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: React.ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-800 bg-slate-900/30 px-6 py-12 text-center">
      <Inbox className="h-8 w-8 text-slate-500" />
      <h3 className="mt-3 text-sm font-semibold text-slate-200">{title}</h3>
      <p className="mt-1 max-w-md text-xs text-slate-400">{description}</p>
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

export function ErrorBanner({ title = 'Operation Failed', message }: { title?: string; message: string }) {
  return (
    <div role="alert" className="flex items-start gap-3 rounded-xl border border-rose-800/70 bg-rose-950/60 p-4 text-sm text-rose-100">
      <AlertTriangle className="h-5 w-5 shrink-0 text-rose-400 mt-0.5" />
      <div>
        <p className="font-semibold">{title}</p>
        <p className="mt-0.5 text-xs text-rose-200/90">{message}</p>
      </div>
    </div>
  );
}

export function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel = 'Confirm',
  onConfirm,
  onCancel,
  loading = false,
}: {
  open: boolean;
  title: string;
  message: string;
  confirmLabel?: string;
  onConfirm: () => void;
  onCancel: () => void;
  loading?: boolean;
}) {
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
      <div className="w-full max-w-md rounded-xl border border-slate-800 bg-slate-900 p-6 shadow-2xl">
        <h3 className="text-base font-semibold text-white">{title}</h3>
        <p className="mt-2 text-sm text-slate-300">{message}</p>
        <div className="mt-6 flex justify-end gap-3">
          <Button variant="secondary" onClick={onCancel} disabled={loading}>
            Cancel
          </Button>
          <Button variant="danger" onClick={onConfirm} loading={loading}>
            {confirmLabel}
          </Button>
        </div>
      </div>
    </div>
  );
}
