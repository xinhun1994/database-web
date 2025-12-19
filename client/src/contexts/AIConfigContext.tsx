import React, { createContext, useContext, useState, useEffect, ReactNode } from 'react';
import api from '../utils/api';

interface AIFeatureFlags {
  sqlGeneration: boolean;
  sqlOptimization: boolean;
  queryAnalysis: boolean;
  chat: boolean;
  sqlAudit: boolean;
  autocomplete: boolean;
  insights: boolean;
}

const DEFAULT_FEATURE_FLAGS: AIFeatureFlags = {
  sqlGeneration: false,
  sqlOptimization: false,
  queryAnalysis: false,
  chat: false,
  sqlAudit: false,
  autocomplete: false,
  insights: false,
};

const sanitizeFeatures = (source?: Partial<AIFeatureFlags>): AIFeatureFlags => ({
  sqlGeneration: !!source?.sqlGeneration,
  sqlOptimization: !!source?.sqlOptimization,
  queryAnalysis: !!source?.queryAnalysis,
  chat: !!source?.chat,
  sqlAudit: !!source?.sqlAudit,
  autocomplete: !!source?.autocomplete,
  insights: !!source?.insights,
});

interface AIConfigContextType {
  aiEnabled: boolean;
  features: AIFeatureFlags;
  loading: boolean;
  refresh: () => Promise<void>;
}

const AIConfigContext = createContext<AIConfigContextType | undefined>(undefined);

export const useAIConfig = () => {
  const context = useContext(AIConfigContext);
  if (context === undefined) {
    // 如果不在Provider内，返回默认值而不是抛出错误，避免页面崩溃
    console.warn('useAIConfig must be used within an AIConfigProvider, using default values');
    return {
      aiEnabled: false,
      features: DEFAULT_FEATURE_FLAGS,
      loading: false,
      refresh: async () => {},
    };
  }
  return context;
};

interface AIConfigProviderProps {
  children: ReactNode;
}

export const AIConfigProvider: React.FC<AIConfigProviderProps> = ({ children }) => {
  const [aiEnabled, setAiEnabled] = useState<boolean>(true);
  const [features, setFeatures] = useState<AIFeatureFlags>(DEFAULT_FEATURE_FLAGS);
  const [loading, setLoading] = useState<boolean>(false); // 改为false，不阻塞初始渲染

  const fetchAIStatus = async () => {
    try {
      // 检查是否有token，如果没有token就不调用API（避免未登录时触发401）
      const token = localStorage.getItem('token');
      if (!token) {
        setAiEnabled(false);
        setLoading(false);
        return;
      }
      
      setLoading(true);
      const result = await api.get('/ai/status');
      const status = result?.data || {};
      setAiEnabled(status.enabled ?? false);
      setFeatures(sanitizeFeatures(status.features));
    } catch (error: any) {
      // 静默处理错误，不影响页面渲染
      // 401错误会被api拦截器处理（跳转到登录页），这里不需要特殊处理
      // 其他错误（如404、500等）默认禁用AI功能
      if (error?.response?.status === 401) {
        // 401错误会被api拦截器处理，这里不做任何操作
        return;
      }
      // 其他错误，默认禁用AI功能
      console.warn('获取AI功能状态失败，默认禁用AI功能:', error?.message || error);
      setAiEnabled(false);
      setFeatures(DEFAULT_FEATURE_FLAGS);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    // 延迟加载，避免阻塞初始渲染
    const timer = setTimeout(() => {
      fetchAIStatus();
    }, 100);
    
    return () => clearTimeout(timer);
  }, []);

  const refresh = async () => {
    await fetchAIStatus();
  };

  return (
    <AIConfigContext.Provider value={{ aiEnabled, features, loading, refresh }}>
      {children}
    </AIConfigContext.Provider>
  );
};


