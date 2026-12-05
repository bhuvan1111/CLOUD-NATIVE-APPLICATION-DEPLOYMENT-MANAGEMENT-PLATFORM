import React, { useState } from 'react';
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  Activity,
  Bell,
  Box,
  Cloud,
  FolderGit2,
  Hammer,
  LayoutDashboard,
  LogOut,
  Menu,
  Rocket,
  Server,
  Shield,
  Terminal,
  User,
  X,
} from 'lucide-react';
import { apiClient } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type { ApiResponse, NotificationItem } from '../types/api';

export function AppShell() {
  const { user, logout, isAdmin } = useAuth();
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);

  const { data: notifData } = useQuery({
    queryKey: ['notifications'],
    queryFn: async () => {
      const res = await apiClient.get<ApiResponse<{ unreadCount: number; items: NotificationItem[] }>>('/notifications');
      return res.data.data;
    },
    refetchInterval: 20000,
  });

  const navItems = [
    { to: '/', label: 'Dashboard', icon: LayoutDashboard, end: true },
    { to: '/projects', label: 'Projects', icon: FolderGit2 },
    { to: '/builds', label: 'Build History', icon: Hammer },
    { to: '/deployments', label: 'Deployments', icon: Rocket },
    { to: '/infrastructure/kubernetes', label: 'Kubernetes', icon: Box },
    { to: '/infrastructure/aws', label: 'AWS Infrastructure', icon: Cloud },
    { to: '/monitoring', label: 'Monitoring', icon: Activity },
    { to: '/logs', label: 'Application Logs', icon: Terminal },
    { to: '/notifications', label: 'Notifications', icon: Bell, badge: notifData?.unreadCount || 0 },
    { to: '/profile', label: 'Profile', icon: User },
    ...(isAdmin ? [{ to: '/admin', label: 'Administration', icon: Shield }] : []),
  ];

  const handleLogout = async () => {
    await logout();
    navigate('/login');
  };

  const sidebarContent = (
    <div className="flex h-full flex-col justify-between bg-slate-900 border-r border-slate-800">
      <div>
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-800">
          <Link to="/" className="flex items-center gap-2.5 font-bold text-white tracking-tight">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-brand-600 text-white">
              <Server className="h-4 w-4" />
            </span>
            <span>CloudOps</span>
          </Link>
          <button
            className="lg:hidden text-slate-400 hover:text-white"
            onClick={() => setMobileOpen(false)}
            aria-label="Close navigation menu"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <nav className="mt-4 space-y-1 px-3" aria-label="Main navigation">
          {navItems.map((item) => {
            const Icon = item.icon;
            return (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                onClick={() => setMobileOpen(false)}
                className={({ isActive }) =>
                  `flex items-center justify-between rounded-lg px-3 py-2 text-sm font-medium transition ${
                    isActive
                      ? 'bg-brand-600/20 text-brand-100 border border-brand-500/30'
                      : 'text-slate-300 hover:bg-slate-800 hover:text-white'
                  }`
                }
              >
                <span className="flex items-center gap-3">
                  <Icon className="h-4 w-4 shrink-0" />
                  {item.label}
                </span>
                {item.badge ? (
                  <span className="rounded-full bg-brand-600 px-2 py-0.5 text-[11px] font-semibold text-white">
                    {item.badge}
                  </span>
                ) : null}
              </NavLink>
            );
          })}
        </nav>
      </div>

      <div className="border-t border-slate-800 p-4">
        <div className="mb-3">
          <p className="text-xs font-semibold text-slate-200 truncate">{user?.fullName}</p>
          <p className="text-[11px] text-slate-400 truncate">@{user?.username}</p>
          <p className="mt-1 text-[10px] font-mono text-brand-400">
            {user?.roles.join(', ')}
          </p>
        </div>
        <button
          onClick={handleLogout}
          className="flex w-full items-center gap-2 rounded-lg border border-slate-700 px-3 py-2 text-xs font-medium text-slate-300 hover:bg-slate-800 hover:text-white"
        >
          <LogOut className="h-3.5 w-3.5" />
          Sign out
        </button>
      </div>
    </div>
  );

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 flex">
      {/* Desktop Sidebar */}
      <aside className="hidden lg:block w-64 shrink-0 sticky top-0 h-screen">
        {sidebarContent}
      </aside>

      {/* Mobile Drawer */}
      {mobileOpen && (
        <div className="fixed inset-0 z-40 flex lg:hidden">
          <div className="fixed inset-0 bg-black/60" onClick={() => setMobileOpen(false)} />
          <div className="relative z-50 w-64 h-full">{sidebarContent}</div>
        </div>
      )}

      {/* Main Content */}
      <div className="flex-1 flex flex-col min-w-0">
        <header className="sticky top-0 z-30 flex items-center justify-between border-b border-slate-800 bg-slate-950/90 backdrop-blur px-4 py-3 lg:px-8">
          <button
            className="lg:hidden rounded-lg border border-slate-800 p-2 text-slate-300 hover:text-white"
            onClick={() => setMobileOpen(true)}
            aria-label="Open navigation menu"
          >
            <Menu className="h-5 w-5" />
          </button>
          <div className="hidden lg:block text-xs text-slate-400">
            Enterprise Cloud-Native Application Deployment &amp; Management Control Plane
          </div>
          <div className="flex items-center gap-3">
            <Link
              to="/notifications"
              className="relative rounded-lg border border-slate-800 p-2 text-slate-300 hover:bg-slate-900 hover:text-white"
              aria-label="Notifications"
            >
              <Bell className="h-4 w-4" />
              {notifData && notifData.unreadCount > 0 && (
                <span className="absolute -right-1 -top-1 flex h-4 min-w-[16px] items-center justify-center rounded-full bg-brand-600 px-1 text-[10px] font-bold text-white">
                  {notifData.unreadCount}
                </span>
              )}
            </Link>
          </div>
        </header>

        <main className="flex-1 p-4 lg:p-8 max-w-7xl w-full mx-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
