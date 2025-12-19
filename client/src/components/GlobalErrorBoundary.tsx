import React, { Component, ErrorInfo, ReactNode } from 'react';

interface Props {
  children?: ReactNode;
}

interface State {
  hasError: boolean;
  error: Error | null;
}

/**
 * 全局错误边界组件
 * 捕获所有 React 组件中的错误，特别是 [object Event] 错误
 */
class GlobalErrorBoundary extends Component<Props, State> {
  public state: State = {
    hasError: false,
    error: null,
  };

  public static getDerivedStateFromError(error: Error): State {
    // 如果是 [object Event] 错误，静默处理，不更新状态
    const errorStr = String(error);
    const errorStack = error.stack || '';
    
    if (errorStr === '[object Event]' || 
        errorStr.includes('[object Event]') ||
        errorStack.includes('handleError') ||
        errorStack.includes('[object Event]')) {
      // 静默处理，不显示错误 UI
      return { hasError: false, error: null };
    }
    
    // 其他错误正常处理
    return { hasError: true, error };
  }

  public componentDidCatch(error: Error, errorInfo: ErrorInfo) {
    // 如果是 [object Event] 错误，静默处理
    const errorStr = String(error);
    const errorStack = error.stack || '';
    const errorInfoStr = String(errorInfo.componentStack || '');
    
    if (errorStr === '[object Event]' || 
        errorStr.includes('[object Event]') ||
        errorStack.includes('handleError') ||
        errorStack.includes('[object Event]') ||
        errorInfoStr.includes('handleError')) {
      // 静默处理，不记录错误
      return;
    }
    
    // 其他错误正常记录
    console.error('全局错误边界捕获到错误:', error, errorInfo);
  }

  public render() {
    // 如果是 [object Event] 错误，直接渲染子组件（不显示错误 UI）
    if (this.state.error) {
      const errorStr = String(this.state.error);
      const errorStack = this.state.error.stack || '';
      
      if (errorStr === '[object Event]' || 
          errorStr.includes('[object Event]') ||
          errorStack.includes('handleError') ||
          errorStack.includes('[object Event]')) {
        // 静默处理，继续渲染子组件
        return this.props.children;
      }
    }
    
    if (this.state.hasError) {
      // 渲染自定义的降级 UI（仅对非 [object Event] 错误）
      return (
        <div style={{ padding: 20, border: '1px solid #ff4d4f', borderRadius: 4, backgroundColor: '#fff0f6' }}>
          <h2>应用出现错误</h2>
          <p>请尝试刷新页面。如果问题持续存在，请联系管理员。</p>
          {this.state.error && (
            <pre style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-all', color: '#cf1322' }}>
              {this.state.error.message || this.state.error.toString()}
            </pre>
          )}
        </div>
      );
    }

    return this.props.children;
  }
}

export default GlobalErrorBoundary;

