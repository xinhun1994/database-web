import React from 'react';
import { Navigate } from 'react-router-dom';
import { Spin } from 'antd';
import { useAuth } from '../contexts/AuthContext';

interface ProtectedRouteProps {
  children: React.ReactElement;
  requiredRoles?: string[];
  /** 仅在当前路由处于激活状态时才进行权限校验，避免被隐藏的路由也触发重定向 */
  active?: boolean;
}

const ProtectedRoute: React.FC<ProtectedRouteProps> = ({ children, requiredRoles, active = true }) => {
  const { isAuthenticated, isLoading, hasAnyRole } = useAuth();

  // 非激活路由：不做任何权限跳转，直接渲染子节点（配合 RouteCacheContainer 只用于缓存）
  if (!active) {
    return children;
  }

  // 如果正在加载用户信息，显示加载状态
  if (isLoading) {
    return (
      <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', height: '100vh' }}>
        <Spin size="large" />
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (requiredRoles && requiredRoles.length > 0 && !hasAnyRole(requiredRoles)) {
    return <Navigate to="/explorer" replace />;
  }

  return children;
};

export default ProtectedRoute;

