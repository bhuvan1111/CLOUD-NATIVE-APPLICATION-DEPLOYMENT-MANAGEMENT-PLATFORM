import React, { createContext, useContext, useEffect, useState } from 'react';
import { apiClient, REFRESH_STORAGE_KEY, TOKEN_STORAGE_KEY } from '../api/client';
import type { ApiResponse, AuthResponse, UserProfile } from '../types/api';

interface AuthContextValue {
  user: UserProfile | null;
  loading: boolean;
  login: (identifier: string, password: string) => Promise<void>;
  register: (email: string, username: string, password: string, fullName: string) => Promise<void>;
  logout: () => Promise<void>;
  refreshUser: () => Promise<void>;
  isAdmin: boolean;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<UserProfile | null>(null);
  const [loading, setLoading] = useState(true);

  const refreshUser = async () => {
    const token = localStorage.getItem(TOKEN_STORAGE_KEY);
    if (!token) {
      setUser(null);
      setLoading(false);
      return;
    }
    try {
      const res = await apiClient.get<ApiResponse<UserProfile>>('/users/me');
      setUser(res.data.data);
    } catch {
      localStorage.removeItem(TOKEN_STORAGE_KEY);
      localStorage.removeItem(REFRESH_STORAGE_KEY);
      setUser(null);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void refreshUser();
  }, []);

  const persistAuth = (auth: AuthResponse) => {
    localStorage.setItem(TOKEN_STORAGE_KEY, auth.accessToken);
    localStorage.setItem(REFRESH_STORAGE_KEY, auth.refreshToken);
    setUser(auth.user);
  };

  const login = async (identifier: string, password: string) => {
    const res = await apiClient.post<ApiResponse<AuthResponse>>('/auth/login', { identifier, password });
    persistAuth(res.data.data);
  };

  const register = async (email: string, username: string, password: string, fullName: string) => {
    const res = await apiClient.post<ApiResponse<AuthResponse>>('/auth/register', {
      email,
      username,
      password,
      fullName,
    });
    persistAuth(res.data.data);
  };

  const logout = async () => {
    const refreshToken = localStorage.getItem(REFRESH_STORAGE_KEY);
    try {
      await apiClient.post('/auth/logout', { refreshToken });
    } catch {
      // Clear local session regardless of network outcome
    } finally {
      localStorage.removeItem(TOKEN_STORAGE_KEY);
      localStorage.removeItem(REFRESH_STORAGE_KEY);
      setUser(null);
    }
  };

  const isAdmin = Boolean(user?.roles.includes('ROLE_ADMIN'));

  return (
    <AuthContext.Provider value={{ user, loading, login, register, logout, refreshUser, isAdmin }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
