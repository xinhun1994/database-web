// @AI-Begin Fc1aA 20261015 Claude Code
import React, { createContext, useCallback, useContext, useMemo, useState } from 'react';

interface FloatingAssistantContextValue {
  /** 浮窗是否展开 */
  open: boolean;
  /** 预填的数据库连接 ID（如从查询页 AI助手按钮唤起） */
  initialConnectionId?: number;
  openAssistant: (connectionId?: number) => void;
  closeAssistant: () => void;
}
// @AI-End Fc1aA 20261015 Claude Code

// @AI-Begin Fc2sS 20261015 Claude Code
const FloatingAssistantContext = createContext<FloatingAssistantContextValue | undefined>(
  undefined
);

export const useFloatingAssistant = (): FloatingAssistantContextValue => {
  const context = useContext(FloatingAssistantContext);
  if (!context) {
    throw new Error('useFloatingAssistant 必须在 FloatingAssistantProvider 内使用');
  }
  return context;
};
// @AI-End Fc2sS 20261015 Claude Code

// @AI-Begin Fc4gH 20261015 Claude Code
/**
 * 悬浮助手全局开合状态：只持有开合与预填连接，不持有聊天/SQL 业务状态。
 */
export const FloatingAssistantProvider: React.FC<{ children: React.ReactNode }> = ({
  children,
}) => {
  const [open, setOpen] = useState(false);
  const [initialConnectionId, setInitialConnectionId] = useState<number | undefined>(undefined);

  const openAssistant = useCallback((connectionId?: number) => {
    if (connectionId !== undefined) {
      setInitialConnectionId(connectionId);
    }
    setOpen(true);
  }, []);

  const closeAssistant = useCallback(() => {
    setOpen(false);
  }, []);

  const value = useMemo<FloatingAssistantContextValue>(
    () => ({
      open,
      initialConnectionId,
      openAssistant,
      closeAssistant,
    }),
    [open, initialConnectionId, openAssistant, closeAssistant]
  );

  return (
    <FloatingAssistantContext.Provider value={value}>
      {children}
    </FloatingAssistantContext.Provider>
  );
};
// @AI-End Fc4gH 20261015 Claude Code
