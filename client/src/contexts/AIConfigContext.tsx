import React, { createContext, useContext, useState, useEffect, ReactNode } from 'react';
import api from '../utils/api';

interface AIFeatureFlags {
  sqlGeneration: boolean;
  sqlOptimization: boolean;
  queryAnalysis: boolean;
  chat: boolean;
  // @AI-Begin Af1FE 20261015 Claude Code
  agent: boolean;
  // @AI-End Af1FE 20261015 Claude Code
  sqlAudit: boolean;
  errorFix: boolean;
  autocomplete: boolean;
  insights: boolean;
}

const DEFAULT_FEATURE_FLAGS: AIFeatureFlags = {
  sqlGeneration: false,
  sqlOptimization: false,
  queryAnalysis: false,
  chat: false,
  // @AI-Begin Af2FE 20261015 Claude Code
  agent: false,
  // @AI-End Af2FE 20261015 Claude Code
  sqlAudit: false,
  errorFix: false,
  autocomplete: false,
  insights: false,
};

const sanitizeFeatures = (source?: Partial<AIFeatureFlags>): AIFeatureFlags => ({
  sqlGeneration: !!source?.sqlGeneration,
  sqlOptimization: !!source?.sqlOptimization,
  queryAnalysis: !!source?.queryAnalysis,
  chat: !!source?.chat,
  // @AI-Begin Af3FE 20261015 Claude Code
  agent: !!source?.agent,
  // @AI-End Af3FE 20261015 Claude Code
  sqlAudit: !!source?.sqlAudit,
  errorFix: !!source?.errorFix,
  autocomplete: !!source?.autocomplete,
  insights: !!source?.insights,
});

interface AIConfigContextType {
  aiEnabled: boolean;
  features: AIFeatureFlags;
  auditEnforceOnExecute: boolean;
  insightsMaxTablesWithoutSelection: number;
  loading: boolean;
  refresh: () => Promise<void>;
}

const AIConfigContext = createContext<AIConfigContextType | undefined>(undefined);

export const useAIConfig = () => {
  const context = useContext(AIConfigContext);
  if (context === undefined) {
    console.warn('useAIConfig must be used within an AIConfigProvider, using default values');
    return {
      aiEnabled: false,
      features: DEFAULT_FEATURE_FLAGS,
      auditEnforceOnExecute: false,
      insightsMaxTablesWithoutSelection: 10,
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
  const [auditEnforceOnExecute, setAuditEnforceOnExecute] = useState<boolean>(false);
  const [insightsMaxTablesWithoutSelection, setInsightsMaxTablesWithoutSelection] =
    useState<number>(10);
  const [loading, setLoading] = useState<boolean>(false);

  const fetchAIStatus = async () => {
    try {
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
      setAuditEnforceOnExecute(!!status.auditEnforceOnExecute);
      setInsightsMaxTablesWithoutSelection(status.insightsMaxTablesWithoutSelection ?? 10);
    } catch (error: any) {
      if (error?.response?.status === 401) {
        return;
      }
      console.warn('获取AI功能状态失败，默认禁用AI功能:', error?.message || error);
      setAiEnabled(false);
      setFeatures(DEFAULT_FEATURE_FLAGS);
      setAuditEnforceOnExecute(false);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    const timer = setTimeout(() => {
      fetchAIStatus();
    }, 100);

    return () => clearTimeout(timer);
  }, []);

  const refresh = async () => {
    await fetchAIStatus();
  };

  return (
    <AIConfigContext.Provider
      value={{
        aiEnabled,
        features,
        auditEnforceOnExecute,
        insightsMaxTablesWithoutSelection,
        loading,
        refresh,
      }}
    >
      {children}
    </AIConfigContext.Provider>
  );
};
