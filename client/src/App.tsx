import React from 'react';
import { BrowserRouter as Router, Routes, Route } from 'react-router-dom';
import { AuthProvider } from './contexts/AuthContext';
import { AIConfigProvider } from './contexts/AIConfigContext';
// @AI-Begin Ap1Ev 20260625 Claude
import { ThemeProvider } from './contexts/ThemeContext';
import { TransactionProvider } from './contexts/TransactionContext';
import './i18n';
// @AI-End Ap1Ev 20260625 Claude
import Login from './components/Login';
import AllRoutes from './components/AllRoutes';
import './App.css';

const App: React.FC = () => {
  return (
    // @AI-Begin Ap2Ev 20260625 Claude
    <ThemeProvider>
      <AuthProvider>
        <AIConfigProvider>
          <TransactionProvider>
            <Router>
              <Routes>
                <Route path="/login" element={<Login />} />
                <Route path="/*" element={<AllRoutes />} />
              </Routes>
            </Router>
          </TransactionProvider>
        </AIConfigProvider>
      </AuthProvider>
    </ThemeProvider>
    // @AI-End Ap2Ev 20260625 Claude
  );
};

export default App;

