import React from 'react';
import { Navigate, useLocation } from 'react-router-dom';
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
  const location = useLocation();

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
    // @AI-Begin DBWPASS 20260810 Claude Code
    // 跳登录页时保留 query string(如 ?auto=admin),供登录页自动登录使用
    return <Navigate to={{ pathname: '/login', search: location.search }} replace />;
    // @AI-End DBWPASS 20260810 Claude Code
  }

  if (requiredRoles && requiredRoles.length > 0 && !hasAnyRole(requiredRoles)) {
    // @AI-Begin hZ3tY 20260909 Claude Code
    // 无权限访问目标页时兜底跳转 SQL 查询(/query 对所有角色开放)，与登录后默认页签保持一致
    return <Navigate to="/query" replace />;
    // @AI-End hZ3tY 20260909 Claude Code
  }

  return children;
};

export default ProtectedRoute;

