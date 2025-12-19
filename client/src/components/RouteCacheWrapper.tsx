import React, { useMemo } from 'react';
import { useLocation } from 'react-router-dom';
import Layout from './Layout';
import ProtectedRoute from './ProtectedRoute';
import ConnectionManager from './ConnectionManager';
import DatabaseExplorer from './DatabaseExplorer';
import QueryEditor from './QueryEditor';
import UserManagement from './UserManagement';
import QueryHistory from './QueryHistory';
import AIChat from './AIChat';
import BatchExecution from './BatchExecution';
import Settings from './Settings';
import StatisticsQuery from './StatisticsQuery';
import CachedRoute from './CachedRoute';

/**
 * 路由缓存包装组件
 * 渲染所有路由但只显示当前匹配的路由，其他路由通过 display: none 隐藏
 * 这样可以保留页面状态，切换回来时不需要重新加载
 */
const RouteCacheWrapper: React.FC = () => {
  const location = useLocation();
  const currentPath = location.pathname;

  // 定义所有需要缓存的路由
  const routes = useMemo(() => [
    {
      path: '/connection',
      component: ConnectionManager,
      requiredRoles: ['ADMIN'],
    },
    {
      path: '/explorer',
      component: DatabaseExplorer,
      requiredRoles: ['ADMIN', 'EXECUTE', 'QUERY'],
    },
    {
      path: '/query',
      component: QueryEditor,
      requiredRoles: ['ADMIN', 'EXECUTE', 'QUERY'],
    },
    {
      path: '/query-history',
      component: QueryHistory,
      requiredRoles: ['ADMIN', 'EXECUTE', 'QUERY'],
    },
    {
      path: '/ai-chat',
      component: AIChat,
      requiredRoles: ['ADMIN', 'EXECUTE', 'QUERY'],
    },
    {
      path: '/batch-execution',
      component: BatchExecution,
      requiredRoles: ['ADMIN', 'EXECUTE'],
    },
    {
      path: '/statistics-query',
      component: StatisticsQuery,
      requiredRoles: ['ADMIN', 'EXECUTE', 'QUERY'],
    },
    {
      path: '/user',
      component: UserManagement,
      requiredRoles: ['ADMIN'],
    },
    {
      path: '/settings',
      component: Settings,
      requiredRoles: ['ADMIN'],
    },
  ], []);

  return (
    <>
      {routes.map((route) => {
        const Component = route.component;
        const isActive = currentPath === route.path;
        
        return (
          <CachedRoute key={route.path} cacheKey={route.path}>
            <ProtectedRoute requiredRoles={route.requiredRoles}>
              <Layout>
                <Component />
              </Layout>
            </ProtectedRoute>
          </CachedRoute>
        );
      })}
    </>
  );
};

export default RouteCacheWrapper;

