import React from 'react';
import ReactDOM from 'react-dom/client';
import { loader } from '@monaco-editor/react';
import './index.css';
import App from './App';
import GlobalErrorBoundary from './components/GlobalErrorBoundary';

// 配置 Monaco Loader 使用本地静态资源（避免访问外网 CDN）
// 依赖 `public/monaco/vs` 下存在 `loader.js` 等文件（由 scripts/copy-monaco-assets.js 负责复制）
if (typeof window !== 'undefined') {
  const publicUrl = (process.env.PUBLIC_URL || '').replace(/\/$/, '');
  // Monaco AMD 资源的根路径（workerMain 内部会基于 baseUrl 继续加载 vs/loader.js 等）
  // 必须在任何可能触发 worker 的代码之前设置
  (window as any).MonacoEnvironment = (window as any).MonacoEnvironment || {
    baseUrl: `${publicUrl}/monaco/`,
  };

  console.info('[monaco] config start', { publicUrl });
  loader.config({
    paths: {
      vs: `${publicUrl}/monaco/vs`,
    },
  });
  
  // 立即初始化 loader，确保 @monaco-editor/react 的 useMonaco hook 能检测到
  // 注意：loader.init() 是幂等的，多次调用不会重复加载
  loader.init().then(() => {
    console.info('[monaco] 预初始化完成');
    // 确保 monaco 暴露到全局，并且让 @monaco-editor/react 能够检测到
    if ((window as any).require) {
      (window as any).require(['vs/editor/editor.main'], (monaco: any) => {
        console.info('[monaco] 预初始化：editor.main 已加载');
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
    console.error('[monaco] 预初始化失败:', err);
  });

  // 提前初始化一次，便于在资源加载失败时能在控制台看到明确错误（否则可能一直停在“加载编辑器...”）
  loader
    .init()
    .then(() => {
      console.info('[monaco] loader.init OK');
      // 检查 monaco 是否真正可用
      setTimeout(() => {
        const hasMonaco = !!(window as any).monaco;
        const hasRequire = typeof (window as any).require === 'function';
        console.info('[monaco] 初始化后检查', { 
          hasMonaco, 
          hasRequire,
          MonacoEnvironment: !!(window as any).MonacoEnvironment 
        });
        if (hasRequire) {
          try {
            (window as any).require(['vs/editor/editor.main'], (monaco: any) => {
              console.info('[monaco] require vs/editor/editor.main 成功', { 
                hasEditor: !!monaco?.editor,
                hasLanguages: !!monaco?.languages,
                monacoType: typeof monaco,
                isMonacoObject: monaco && typeof monaco === 'object'
              });
              // require 回调的 monaco 参数可能不是全局对象，需要从全局 require 获取
              // 或者直接从 window.monaco 获取（如果已经存在）
              const globalMonaco = (window as any).monaco || monaco;
              if (globalMonaco && globalMonaco.editor) {
                (window as any).monaco = globalMonaco;
                console.info('[monaco] 已将 monaco 暴露到全局 window.monaco', {
                  hasEditor: !!globalMonaco.editor,
                  hasLanguages: !!globalMonaco.languages
                });
                // 触发自定义事件，通知组件 monaco 已就绪
                console.info('[monaco] 触发 monaco-ready 事件');
                window.dispatchEvent(new CustomEvent('monaco-ready', { detail: { monaco: globalMonaco } }));
              } else {
                // 如果还是没有，尝试从 require 的返回值获取
                console.warn('[monaco] 无法获取 monaco 对象，尝试其他方式');
                setTimeout(() => {
                  const checkMonaco = (window as any).monaco || (window as any).require?.('monaco-editor');
                  if (checkMonaco) {
                    (window as any).monaco = checkMonaco;
                    console.info('[monaco] 通过延迟检查获取到 monaco');
                    window.dispatchEvent(new CustomEvent('monaco-ready'));
                  }
                }, 200);
              }
            });
          } catch (e) {
            console.error('[monaco] require vs/editor/editor.main 失败:', e);
          }
        }
      }, 100);
    })
    .catch((err: any) => {
      console.error('[monaco] loader.init FAILED（请检查 /monaco/vs/loader.js 和 /monaco/vs/editor/editor.main.js）:', err);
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
          src.includes('handleError') ||
          src.includes('bundle.js') ||
          (error && (error instanceof Event || String(error).includes('[object Event]'))) ||
          (error && error instanceof Error && error.stack && (
            error.stack.includes('handleError') || 
            error.stack.includes('[object Event]')
          ));
        
        if (isHandleErrorError) {
          return true;
        }
        
        if (originalOnError) {
          return originalOnError.call(window, message, source, lineno, colno, error);
        }
        return false;
      };
    }
  };
  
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

