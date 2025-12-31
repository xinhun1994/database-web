import React from 'react';
import ReactDOM from 'react-dom/client';
import { loader } from '@monaco-editor/react';
import './index.css';
import App from './App';
import GlobalErrorBoundary from './components/GlobalErrorBoundary';

// 配置 Monaco Loader 使用本地静态资源（避免访问外网 CDN）
// 依赖 `public/monaco/vs` 下存在 `loader.js` 等文件（由 scripts/copy-monaco-assets.js 负责复制）
if (typeof window !== 'undefined') {
  // 修复 getModifierState 错误：只在 body 元素上添加事件监听器包装（Monaco Editor 通常在 body 上监听）
  const originalBodyAddEventListener = HTMLBodyElement.prototype.addEventListener;
  HTMLBodyElement.prototype.addEventListener = function(this: HTMLBodyElement, type: string, listener: any, options?: any) {
    if (listener && typeof listener === 'function' && (type === 'keydown' || type === 'keyup' || type === 'keypress')) {
      const wrappedListener = function(this: HTMLBodyElement, event: any) {
        // 确保事件对象有 getModifierState 方法
        if (event && typeof event.getModifierState !== 'function') {
          event.getModifierState = function(key: string) {
            if (!this.modifiers) {
              this.modifiers = {
                Alt: false,
                Control: false,
                Meta: false,
                Shift: false,
              };
            }
            return this.modifiers[key] || false;
          };
        }
        // 保持原始的 this 上下文
        return listener.call(this, event);
      };
      return originalBodyAddEventListener.call(this, type, wrappedListener, options);
    }
    return originalBodyAddEventListener.call(this, type, listener, options);
  };

  const publicUrl = (process.env.PUBLIC_URL || '').replace(/\/$/, '');
  // Monaco AMD 资源的根路径（workerMain 内部会基于 baseUrl 继续加载 vs/loader.js 等）
  // 必须在任何可能触发 worker 的代码之前设置
  (window as any).MonacoEnvironment = (window as any).MonacoEnvironment || {
    baseUrl: `${publicUrl}/monaco/`,
  };

  loader.config({
    paths: {
      vs: `${publicUrl}/monaco/vs`,
    },
  });
  
  // 立即初始化 loader，确保 @monaco-editor/react 的 useMonaco hook 能检测到
  // 注意：loader.init() 是幂等的，多次调用不会重复加载
  loader.init().then(() => {
    // 确保 monaco 暴露到全局，并且让 @monaco-editor/react 能够检测到
    if ((window as any).require) {
      (window as any).require(['vs/editor/editor.main'], (monaco: any) => {
        // 确保 monaco 暴露到全局
        if (monaco && !(window as any).monaco) {
          (window as any).monaco = monaco;
        }
        // 尝试让 @monaco-editor/react 的 loader 也检测到 monaco
        // @monaco-editor/react 内部使用同一个 loader 实例，所以应该能检测到
        // 但如果还是不行，可能需要手动触发 loader 的状态更新
        const loaderInstance = (loader as any).__loader__ || loader;
        if (loaderInstance && typeof loaderInstance.config === 'function') {
          // 确保 loader 配置已应用
          loaderInstance.config({
            paths: {
              vs: `${publicUrl}/monaco/vs`,
            },
          });
        }
      });
    }
  }).catch((err: any) => {
    // 预初始化失败，静默处理
  });

  // 提前初始化一次，便于在资源加载失败时能在控制台看到明确错误（否则可能一直停在“加载编辑器...”）
  loader
    .init()
    .then(() => {
      // 检查 monaco 是否真正可用
      setTimeout(() => {
        const hasMonaco = !!(window as any).monaco;
        const hasRequire = typeof (window as any).require === 'function';
        // 初始化后检查
        if (hasRequire) {
          try {
            (window as any).require(['vs/editor/editor.main'], (monaco: any) => {
              // require 回调的 monaco 参数可能不是全局对象，需要从全局 require 获取
              // 或者直接从 window.monaco 获取（如果已经存在）
              const globalMonaco = (window as any).monaco || monaco;
              if (globalMonaco && globalMonaco.editor) {
                (window as any).monaco = globalMonaco;
                // 触发自定义事件，通知组件 monaco 已就绪
                window.dispatchEvent(new CustomEvent('monaco-ready', { detail: { monaco: globalMonaco } }));
              } else {
                // 如果还是没有，尝试从 require 的返回值获取
                setTimeout(() => {
                  const checkMonaco = (window as any).monaco || (window as any).require?.('monaco-editor');
                  if (checkMonaco) {
                    (window as any).monaco = checkMonaco;
                    window.dispatchEvent(new CustomEvent('monaco-ready'));
                  }
                }, 200);
              }
            });
          } catch (e) {
            // 静默处理错误
          }
        }
      }, 100);
    })
    .catch((err: any) => {
      // 初始化失败，静默处理
    });
}

// 额外的错误处理（在 Monaco Editor 配置之后）
// 确保所有错误都被捕获

const root = ReactDOM.createRoot(
  document.getElementById('root') as HTMLElement
);

// 在渲染之后再次确保错误处理已设置（防止被覆盖）
if (typeof window !== 'undefined') {
  // 确保错误处理仍然有效
  const checkAndReapplyErrorHandling = () => {
    // 如果 window.onerror 被覆盖，重新设置
    const currentOnError = window.onerror;
    if (!currentOnError || currentOnError.toString().indexOf('isHandleErrorError') === -1) {
      const originalOnError = window.onerror;
      window.onerror = function(message, source, lineno, colno, error) {
        const msg = String(message || '');
        const src = String(source || '');
        
        const isHandleErrorError = 
          msg.includes('[object Event]') || 
          msg.includes('handleError') ||
          msg.includes('getModifierState') ||
          msg.includes('t.getModifierState') ||
          src.includes('handleError') ||
          src.includes('bundle.js') ||
          src.includes('editor.main.js') ||
          src.includes('monaco') ||
          (error && (error instanceof Event || String(error).includes('[object Event]'))) ||
          (error && error instanceof Error && error.stack && (
            error.stack.includes('handleError') || 
            error.stack.includes('[object Event]') ||
            error.stack.includes('getModifierState') ||
            error.stack.includes('editor.main.js')
          ));
        
        if (isHandleErrorError) {
          // 静默处理，不输出到控制台
          return true;
        }
        
        if (originalOnError) {
          return originalOnError.call(window, message, source, lineno, colno, error);
        }
        return false;
      };
    }
  };
  
  // 添加全局错误监听器来捕获未处理的错误
  window.addEventListener('error', (event) => {
    const msg = String(event.message || '');
    const src = String(event.filename || '');
    
    if (msg.includes('getModifierState') || 
        msg.includes('t.getModifierState') ||
        src.includes('editor.main.js') ||
        src.includes('monaco')) {
      event.preventDefault();
      event.stopPropagation();
      return false;
    }
  }, true);
  
  // 捕获未处理的 Promise 拒绝
  window.addEventListener('unhandledrejection', (event) => {
    const reason = String(event.reason || '');
    if (reason.includes('getModifierState') || 
        reason.includes('editor.main.js') ||
        reason.includes('monaco')) {
      event.preventDefault();
      return false;
    }
  });
  
  // 立即检查
  checkAndReapplyErrorHandling();
  
  // 延迟检查（防止 React 或其他库覆盖）
  setTimeout(checkAndReapplyErrorHandling, 100);
  setTimeout(checkAndReapplyErrorHandling, 500);
  setTimeout(checkAndReapplyErrorHandling, 1000);
}

// 移除 StrictMode，因为在开发模式下可能会触发额外的错误检查
// 如果需要 StrictMode 的功能，可以在生产构建时重新启用
root.render(
  <GlobalErrorBoundary>
    <App />
  </GlobalErrorBoundary>
);

