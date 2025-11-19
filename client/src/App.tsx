import React from 'react';
import { BrowserRouter as Router, Routes, Route, Navigate } from 'react-router-dom';
import { ConfigProvider } from 'antd';
import zhCN from 'antd/locale/zh_CN';
import { AuthProvider } from './contexts/AuthContext';
import Layout from './components/Layout';
import Login from './components/Login';
import ProtectedRoute from './components/ProtectedRoute';
import ConnectionManager from './components/ConnectionManager';
import DatabaseExplorer from './components/DatabaseExplorer';
import QueryEditor from './components/QueryEditor';
import UserManagement from './components/UserManagement';
import QueryHistory from './components/QueryHistory';
import AIChat from './components/AIChat';
import './App.css';

const App: React.FC = () => {
  return (
    <ConfigProvider locale={zhCN}>
      <AuthProvider>
        <Router>
          <Routes>
            <Route path="/login" element={<Login />} />
            <Route
              path="/"
              element={
                <ProtectedRoute>
                  <Layout>
                    <Navigate to="/explorer" replace />
                  </Layout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/connection"
              element={
                <ProtectedRoute requiredRoles={['ADMIN']}>
                  <Layout>
                    <ConnectionManager />
                  </Layout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/explorer"
              element={
                <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']}>
                  <Layout>
                    <DatabaseExplorer />
                  </Layout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/query"
              element={
                <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']}>
                  <Layout>
                    <QueryEditor />
                  </Layout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/query-history"
              element={
                <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']}>
                  <Layout>
                    <QueryHistory />
                  </Layout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/ai-chat"
              element={
                <ProtectedRoute requiredRoles={['ADMIN', 'EXECUTE', 'QUERY']}>
                  <Layout>
                    <AIChat />
                  </Layout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/user"
              element={
                <ProtectedRoute requiredRoles={['ADMIN']}>
                  <Layout>
                    <UserManagement />
                  </Layout>
                </ProtectedRoute>
              }
            />
          </Routes>
        </Router>
      </AuthProvider>
    </ConfigProvider>
  );
};

export default App;

