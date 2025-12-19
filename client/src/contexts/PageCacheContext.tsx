import React, { createContext, useContext, useState, useRef, ReactNode } from 'react';

interface PageCacheContextType {
  cachePage: (path: string, element: ReactNode) => void;
  getCachedPage: (path: string) => ReactNode | null;
  clearCache: (path?: string) => void;
}

const PageCacheContext = createContext<PageCacheContextType | undefined>(undefined);

export const PageCacheProvider: React.FC<{ children: ReactNode }> = ({ children }) => {
  const cacheRef = useRef<Map<string, ReactNode>>(new Map());
  const [cacheVersion, setCacheVersion] = useState(0);

  const cachePage = (path: string, element: ReactNode) => {
    cacheRef.current.set(path, element);
    setCacheVersion(v => v + 1);
  };

  const getCachedPage = (path: string): ReactNode | null => {
    return cacheRef.current.get(path) || null;
  };

  const clearCache = (path?: string) => {
    if (path) {
      cacheRef.current.delete(path);
    } else {
      cacheRef.current.clear();
    }
    setCacheVersion(v => v + 1);
  };

  return (
    <PageCacheContext.Provider value={{ cachePage, getCachedPage, clearCache }}>
      {children}
    </PageCacheContext.Provider>
  );
};

export const usePageCache = () => {
  const context = useContext(PageCacheContext);
  if (!context) {
    throw new Error('usePageCache must be used within PageCacheProvider');
  }
  return context;
};

