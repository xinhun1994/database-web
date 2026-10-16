// @AI-Begin Fw1uU 20261015 Claude Code
import React, { memo } from 'react';
import { Button, Tooltip } from 'antd';
import { CloseOutlined, MinusOutlined, RobotOutlined } from '@ant-design/icons';
import AIChatPanel from '../AIChatPanel';
import { useDraggablePosition } from '../../hooks/useDraggablePosition';
import { useFloatingAssistant } from '../../contexts/FloatingAssistantContext';

interface FloatingAIWindowProps {
  onClose: () => void;
  onLoadingChange: (loading: boolean) => void;
}

const MemoAIChatPanel = memo(AIChatPanel);

const WINDOW_WIDTH = 420;
const WINDOW_HEIGHT = 620;
// @AI-End Fw1uU 20261015 Claude Code

// @AI-Begin Fw3nN 20261015 Claude Code
/**
 * 悬浮助手浮窗：标题栏为唯一拖拽热区，内容区只有一个 agent 对话面板。
 * AIChatPanel 以 memo 包裹，拖拽引起的外壳重渲染不会连带重绘对话内容。
 */
const FloatingAIWindow: React.FC<FloatingAIWindowProps> = ({ onClose, onLoadingChange }) => {
  const { initialConnectionId } = useFloatingAssistant();
  const { position, handleProps } = useDraggablePosition({
    storageKey: 'floating-ai-window-pos-v1',
    size: { width: WINDOW_WIDTH, height: WINDOW_HEIGHT },
    getDefaultPosition: () => ({
      x: window.innerWidth - WINDOW_WIDTH - 24,
      y: 96,
    }),
  });

  return (
    <div
      className="floating-ai-window"
      style={{ left: position.x, top: position.y }}
    >
      <div
        className="floating-ai-window-header"
        style={handleProps.style}
        onPointerDown={handleProps.onPointerDown}
        onPointerMove={handleProps.onPointerMove}
        onPointerUp={handleProps.onPointerUp}
        onPointerCancel={handleProps.onPointerCancel}
      >
        <div className="floating-ai-window-title">
          <RobotOutlined />
          <span>AI 小助手</span>
        </div>
        <Tooltip title="收起（对话保留）">
          <Button
            type="text"
            size="small"
            icon={<MinusOutlined />}
            className="floating-ai-no-drag"
            onClick={onClose}
            style={{ color: '#fff' }}
          />
        </Tooltip>
        <Tooltip title="关闭（对话保留）">
          <Button
            type="text"
            size="small"
            icon={<CloseOutlined />}
            className="floating-ai-no-drag"
            onClick={onClose}
            style={{ color: '#fff' }}
          />
        </Tooltip>
      </div>
      <div className="floating-ai-window-body">
        <MemoAIChatPanel
          embedded
          initialConnectionId={initialConnectionId}
          lockConnection={false}
          onLoadingChange={onLoadingChange}
        />
      </div>
    </div>
  );
};

export default FloatingAIWindow;
// @AI-End Fw3nN 20261015 Claude Code
