import React from 'react';
import { useLocation, Navigate } from 'react-router-dom';
import Layout from './Layout';
import ProtectedRoute from './ProtectedRoute';
import ConnectionManager from './ConnectionManager';
import DatabaseExplorer from './DatabaseExplorer';
import QueryEditor from './QueryEditor';
import UserManagement from './UserManagement';
// @AI-Begin mL4wP 20260626 Claude
// QueryHistory 已嵌入 QueryEditor，此处无需独立导入
// @AI-End mL4wP 20260626 Claude
// @AI-Begin AC010 20260626 Claude
// AIChat（AI 智能问答独立页）已移除，AI 助手功能由 QueryEditor 内嵌的 AIChatPanel 提供
// @AI-End AC010 20260626 Claude
import BatchExecution from './BatchExecution';
import Settings from './Settings';
import StatisticsQuery from './StatisticsQuery';
// @AI-Begin Ar1Ev 20260625 Claude
import DashboardManager from './DashboardManager';
import PerformanceAnalysis from './PerformanceAnalysis';
import MaskingRuleManager from './MaskingRuleManager';
import SqlSnippetManager from './SqlSnippetManager';
import UserGrantManager from './UserGrantManager';
import CopilotPanel from './CopilotPanel';
import AIUsagePanel from './AIUsagePanel';
// @AI-End Ar1Ev 20260625 Claude
// @AI-Begin AC002 20260626 Claude
import AuditCenter from './AuditCenter';
// @AI-End AC002 20260626 Claude
// @AI-Begin ET002 20260626 Claude
import ExportTaskManager from './ExportTaskManager';
// @AI-End ET002 20260626 Claude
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
          {/* @AI-Begin qW8kR 20260909 Claude Code */}
          {/* 登录后默认页签统一为 SQL 查询(/query) */}
          <Navigate to="/query" replace />
          {/* @AI-End qW8kR 20260909 Claude Code */}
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
      
      {/* @AI-Begin vT8bK 20260626 Claude */}
      {/* /query-history 路由已移除，执行记录嵌入 QueryEditor */}
      {/* @AI-End vT8bK 20260626 Claude */}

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
      
      {/* @AI-Begin Ar2Ev 20260625 Claude */}
      <RouteCacheContainer cacheKey="/dashboard" isActive={currentPath === '/dashboard'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/dashboard'}>
          <Layout>
            <DashboardManager />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      {/* @AI-End Ar2Ev 20260625 Claude */}

      {/* @AI-Begin Ar3Ev 20260625 Claude */}
      {(hasRole('ADMIN') || hasRole('EXECUTE')) && (
        <RouteCacheContainer cacheKey="/performance" isActive={currentPath === '/performance'}>
          <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE']} active={currentPath === '/performance'}>
            <Layout>
              <PerformanceAnalysis />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
      {/* @AI-End Ar3Ev 20260625 Claude */}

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
      
      {/* @AI-Begin Ar4Ev 20260625 Claude */}
      <RouteCacheContainer cacheKey="/sql-snippets" isActive={currentPath === '/sql-snippets'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/sql-snippets'}>
          <Layout>
            <SqlSnippetManager />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>

      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/masking-rules" isActive={currentPath === '/masking-rules'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/masking-rules'}>
            <Layout>
              <MaskingRuleManager />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}

      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/grants" isActive={currentPath === '/grants'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/grants'}>
            <Layout>
              <UserGrantManager />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
      {/* @AI-End Ar4Ev 20260625 Claude */}

      {/* @AI-Begin Ar5Ev 20260625 Claude */}
      {(hasRole('ADMIN') || hasRole('EXECUTE')) && (
        <RouteCacheContainer cacheKey="/copilot" isActive={currentPath === '/copilot'}>
          <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE']} active={currentPath === '/copilot'}>
            <Layout>
              <CopilotPanel />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}

      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/ai-usage" isActive={currentPath === '/ai-usage'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/ai-usage'}>
            <Layout>
              <AIUsagePanel />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
      {/* @AI-End Ar5Ev 20260625 Claude */}

      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/settings" isActive={currentPath === '/settings'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/settings'}>
            <Layout>
              <Settings />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
      {/* @AI-Begin AC003 20260626 Claude */}
      {hasRole('ADMIN') && (
        <RouteCacheContainer cacheKey="/audit" isActive={currentPath === '/audit'}>
          <ProtectedRoute requiredRoles={['ADMIN']} active={currentPath === '/audit'}>
            <Layout>
              <AuditCenter />
            </Layout>
          </ProtectedRoute>
        </RouteCacheContainer>
      )}
      {/* @AI-End AC003 20260626 Claude */}
      {/* @AI-Begin ET003 20260626 Claude */}
      <RouteCacheContainer cacheKey="/export-tasks" isActive={currentPath === '/export-tasks'}>
        <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']} active={currentPath === '/export-tasks'}>
          <Layout>
            <ExportTaskManager />
          </Layout>
        </ProtectedRoute>
      </RouteCacheContainer>
      {/* @AI-End ET003 20260626 Claude */}
    </div>
  );
};

export default AllRoutes;

