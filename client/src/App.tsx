import React from 'react';
import { BrowserRouter as Router, Routes, Route } from 'react-router-dom';
import { ConfigProvider } from 'antd';
import zhCN from 'antd/locale/zh_CN';
import { AuthProvider } from './contexts/AuthContext';
import { AIConfigProvider } from './contexts/AIConfigContext';
import Login from './components/Login';
import AllRoutes from './components/AllRoutes';
import './App.css';

const App: React.FC = () => {
  return (
    <ConfigProvider locale={zhCN}>
      <AuthProvider>
        <AIConfigProvider>
          <Router>
            <Routes>
              <Route path="/login" element={<Login />} />
              <Route path="/*" element={<AllRoutes />} />
            </Routes>
          </Router>
        </AIConfigProvider>
      </AuthProvider>
    </ConfigProvider>
  );
};

export default App;

