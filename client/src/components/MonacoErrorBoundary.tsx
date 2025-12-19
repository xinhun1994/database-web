import React, { Component, ErrorInfo, ReactNode } from 'react';

interface Props {
  children: ReactNode;
  fallback?: ReactNode;
}

interface State {
  hasError: boolean;
  error: Error | null;
}

class MonacoErrorBoundary extends Component<Props, State> {
  constructor(props: Props) {
    super(props);
    this.state = { hasError: false, error: null };
  }

  static getDerivedStateFromError(error: Error | Event): State {
    // 如果是 Event 对象，静默处理
    if (error instanceof Event) {
      console.warn('Monaco Editor 错误边界捕获到 Event 对象，已静默处理');
      return { hasError: false, error: null };
    }
    // 如果是 Error 对象，正常处理
    return { hasError: true, error: error as Error };
  }

  componentDidCatch(error: Error | Event, errorInfo: ErrorInfo) {
    // 如果是 Event 对象，静默处理，不记录错误
    if (error instanceof Event) {
      console.warn('Monaco Editor 错误边界捕获到 Event 对象:', error.type);
      return;
    }
    // 只记录真正的错误
    console.error('Monaco Editor 错误边界捕获到错误:', error, errorInfo);
  }

  render() {
    if (this.state.hasError && this.state.error) {
      return this.props.fallback || (
        <div style={{ padding: '20px', color: '#999' }}>
          <p>编辑器加载失败，请刷新页面重试</p>
        </div>
      );
    }

    return this.props.children;
  }
}

export default MonacoErrorBoundary;


