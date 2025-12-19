import React, { useEffect, useRef, useState } from 'react';

// 全局缓存，用于存储已渲染的组件实例
const routeCache = new Map<string, React.ReactNode>();

interface RouteCacheContainerProps {
  children: React.ReactNode;
  cacheKey: string;
  isActive: boolean;
}

/**
 * 路由缓存容器组件
 * 首次渲染时缓存组件，之后切换回来时直接使用缓存的组件
 * 通过 display: none 来隐藏组件而不是卸载它
 */
const RouteCacheContainer: React.FC<RouteCacheContainerProps> = ({ children, cacheKey, isActive }) => {
  const [cachedChildren, setCachedChildren] = useState<React.ReactNode>(() => {
    // 如果缓存中已有，使用缓存的；否则使用当前的
    const cached = routeCache.get(cacheKey);
    if (cached) {
      return cached;
    }
    // 首次渲染，缓存当前组件
    routeCache.set(cacheKey, children);
    return children;
  });
  const containerRef = useRef<HTMLDivElement>(null);
  const hasInitializedRef = useRef(false);

  // 当路由激活时，更新缓存和显示状态
  useEffect(() => {
    if (isActive) {
      // 路由激活时，更新缓存（以防组件有更新）
      routeCache.set(cacheKey, children);
      setCachedChildren(children);
      hasInitializedRef.current = true;
      if (containerRef.current) {
        containerRef.current.style.display = 'block';
      }
    } else if (hasInitializedRef.current) {
      // 路由未激活但已初始化过，隐藏组件但保留DOM
      if (containerRef.current) {
        containerRef.current.style.display = 'none';
      }
    }
  }, [isActive, children, cacheKey]);

  // 初始化时设置显示状态
  useEffect(() => {
    if (containerRef.current) {
      containerRef.current.style.display = isActive ? 'block' : 'none';
    }
  }, [isActive]);

  return (
    <div
      ref={containerRef}
      style={{
        display: isActive ? 'block' : 'none',
        width: '100%',
        height: '100%',
      }}
    >
      {cachedChildren}
    </div>
  );
};

export default RouteCacheContainer;

