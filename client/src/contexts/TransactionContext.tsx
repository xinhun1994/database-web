// @AI-Begin Tx1Ev 20260625 Claude
import React, { createContext, useCallback, useContext, useMemo, useState } from 'react';

export interface TransactionState {
  /** 当前关注的连接 ID（null 表示无） */
  connectionId: number | null;
  connectionName?: string;
  /** 是否自动提交 */
  autoCommit: boolean;
  /** 手动提交模式下是否存在未提交更改 */
  hasUncommitted: boolean;
}

interface TransactionContextValue extends TransactionState {
  updateTx: (partial: Partial<TransactionState>) => void;
}

const defaultState: TransactionState = {
  connectionId: null,
  connectionName: undefined,
  autoCommit: true,
  hasUncommitted: false,
};

const TransactionContext = createContext<TransactionContextValue>({
  ...defaultState,
  updateTx: () => {},
});

/**
 * 事务状态上下文：供 SQL 编辑器更新、全局状态条展示 autocommit 与未提交事务。
 */
export const TransactionProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [state, setState] = useState<TransactionState>(defaultState);

  const updateTx = useCallback((partial: Partial<TransactionState>) => {
    setState((prev) => ({ ...prev, ...partial }));
  }, []);

  const value = useMemo<TransactionContextValue>(() => ({ ...state, updateTx }), [state, updateTx]);
  return <TransactionContext.Provider value={value}>{children}</TransactionContext.Provider>;
};

export const useTransaction = (): TransactionContextValue => useContext(TransactionContext);
// @AI-End Tx1Ev 20260625 Claude
