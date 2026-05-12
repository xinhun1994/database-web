import React from 'react';
import { useLocation, Navigate } from 'react-router-dom';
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
import RedisManager from './RedisManager';
import KafkaManager from './KafkaManager';
import RouteCacheContainer from './RouteCacheContainer';
import { useAuth } from '../contexts/AuthContext';

/**
 * 所有路由组件
 * 使用 RouteCacheContainer 来缓存页面状态
 * 所有路由都会被渲染，但只显示当前匹配的路由
 */
const AllRoutes: React.FC = () => {
  const location = useLocation();
  const currentPath = location.pathname;
  const { hasRole } = useAuth();

  // 处理默认路由重定向
  if (currentPath === '/') {
    return (
      <ProtectedRoute active>
        <Layout>
          <Navigate to="/explorer" replace />
        </Layout>
      </ProtectedRoute>
    );
  }

  return (
    <div style={{ position: 'relative', width: '100%', height: '100%' }}>
      {/* 所有需要缓存的路由，都渲染但只显示当前匹配的 */}
      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/connection" isActive={currentPath === '/connection'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/connection'}>
            <Layout>
              <ConnectionManager />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
      
      <RouteCacheContainer cacheKey="/explorer" isActive={currentPath === '/explorer'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/explorer'}>
          <Layout>
            <DatabaseExplorer />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      
      <RouteCacheContainer cacheKey="/query" isActive={currentPath === '/query'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/query'}>
          <Layout>
            <QueryEditor />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      
      <RouteCacheContainer cacheKey="/query-history" isActive={currentPath === '/query-history'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/query-history'}>
          <Layout>
            <QueryHistory />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      
      <RouteCacheContainer cacheKey="/ai-chat" isActive={currentPath === '/ai-chat'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/ai-chat'}>
          <Layout>
            <AIChat />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      
      <RouteCacheContainer cacheKey="/batch-execution" isActive={currentPath === '/batch-execution'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE']} active={currentPath === '/batch-execution'}>
          <Layout>
            <BatchExecution />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      
      <RouteCacheContainer cacheKey="/statistics-query" isActive={currentPath === '/statistics-query'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/statistics-query'}>
          <Layout>
            <StatisticsQuery />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      
      <RouteCacheContainer cacheKey="/redis" isActive={currentPath === '/redis'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/redis'}>
          <Layout>
            <RedisManager />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>

      <RouteCacheContainer cacheKey="/kafka" isActive={currentPath === '/kafka'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE']} active={currentPath === '/kafka'}>
          <Layout>
            <KafkaManager />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      
      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/user" isActive={currentPath === '/user'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/user'}>
            <Layout>
              <UserManagement />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
      
      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/settings" isActive={currentPath === '/settings'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/settings'}>
            <Layout>
              <Settings />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
    </div>
  );
};

export default AllRoutes;

