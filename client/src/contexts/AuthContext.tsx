import React, { createContext, useContext, useState, useEffect, useCallback, ReactNode } from 'react';
import api from '../utils/api';
import { message } from 'antd';
import type { Result } from '../types';

/** 后端统一 Result 包装；axios 拦截器返回的是整段 body，业务数据在 data 里 */
function readStoredToken(): string | null {
  const t = localStorage.getItem('token');
  if (!t || t === 'undefined') {
    if (t === 'undefined') localStorage.removeItem('token');
    return null;
  }
  return t;
}

interface LoginPayload {
  token: string;
  token_type?: string;
  userId: number;
  username: string;
  role: string;
  enabled?: boolean;
}

interface User {
  id: number;
  username: string;
  role: string;
  enabled: boolean;
}

interface AuthContextType {
  user: User | null;
  token: string | null;
  login: (username: string, password: string) => Promise<void>;
  logout: () => void;
  isAuthenticated: boolean;
  isLoading: boolean;
  hasRole: (role: string) => boolean;
  hasAnyRole: (roles: string[]) => boolean;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};

interface AuthProviderProps {
  children: ReactNode;
}

export const AuthProvider: React.FC<AuthProviderProps> = ({ children }) => {
  const [user, setUser] = useState<User | null>(null);
  const [token, setToken] = useState<string | null>(() => readStoredToken());
  const [isLoading, setIsLoading] = useState<boolean>(() => !!readStoredToken());

  const logout = useCallback(() => {
    localStorage.removeItem('token');
    setToken(null);
    setUser(null);
    setIsLoading(false);
    message.info('已退出登录');
  }, []);

  const loadUserInfo = useCallback(async () => {
    if (!token) return;

    try {
      setIsLoading(true);
      const res = (await api.get('/auth/me', {
        headers: {
          Authorization: `Bearer ${token}`,
        },
      })) as Result<User>;
      const userData = res?.data;
      if (!userData) {
        throw new Error(res?.message || '用户信息为空');
      }
      setUser(userData);
    } catch (error: any) {
      console.error('加载用户信息失败:', error);
      logout();
    } finally {
      setIsLoading(false);
    }
  }, [token, logout]);

  useEffect(() => {
    if (token) {
      loadUserInfo();
    } else {
      setIsLoading(false);
    }
  }, [token, loadUserInfo]);

  const login = async (username: string, password: string) => {
    try {
      const res = (await api.post('/auth/login', { username, password })) as Result<LoginPayload>;
      const data = res?.data;
      if (!data?.token) {
        throw new Error(res?.message || '登录响应缺少 token');
      }
      const { token: newToken, username: userUsername, role, userId } = data;

      localStorage.setItem('token', newToken);
      setToken(newToken);
      setUser({
        id: userId,
        username: userUsername,
        role,
        enabled: true,
      });
      setIsLoading(false);
      message.success('登录成功');
    } catch (error: any) {
      message.error(error.message || '登录失败');
      throw error;
    }
  };

  const hasRole = (role: string): boolean => {
    if (!user) return false;
    return user.role === role;
  };

  const hasAnyRole = (roles: string[]): boolean => {
    if (!user) return false;
    return roles.includes(user.role);
  };

  const value: AuthContextType = {
    user,
    token,
    login,
    logout,
    isAuthenticated: !!user && !!token,
    isLoading,
    hasRole,
    hasAnyRole,
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

