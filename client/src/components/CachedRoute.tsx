import React, { useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';

interface CachedRouteProps {
  children: React.ReactNode;
  cacheKey: string;
}

/**
 * 缓存路由组件，用于在切换页签时保留页面状态
 * 通过 display: none 来隐藏组件而不是卸载它
 */
const CachedRoute: React.FC<CachedRouteProps> = ({ children, cacheKey }) => {
  const location = useLocation();
  const isActive = location.pathname === cacheKey;
  const [shouldRender, setShouldRender] = useState(isActive);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (isActive) {
      // 如果当前路由匹配，显示组件
      setShouldRender(true);
      if (containerRef.current) {
        containerRef.current.style.display = 'block';
      }
    } else {
      // 如果路由不匹配，隐藏组件但保留DOM
      if (containerRef.current) {
        containerRef.current.style.display = 'none';
      }
    }
  }, [isActive]);

  // 只在首次匹配时渲染，之后一直保留DOM
  if (!shouldRender && !isActive) {
    return null;
  }

  return (
    <div ref={containerRef} style={{ display: isActive ? 'block' : 'none', width: '100%', height: '100%' }}>
      {children}
    </div>
  );
};

export default CachedRoute;

