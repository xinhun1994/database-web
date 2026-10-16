// @AI-Begin Fb1qQ 20261015 Claude Code
import React from 'react';
import { Button, Tooltip } from 'antd';
import { RobotOutlined } from '@ant-design/icons';
import type { FloatingPosition } from '../../hooks/useDraggablePosition';

interface FloatingAIButtonProps {
  position: FloatingPosition;
  /** 拖拽手柄指针事件与样式 */
  dragHandleProps: {
    onPointerDown: (event: React.PointerEvent<HTMLElement>) => void;
    onPointerMove: (event: React.PointerEvent<HTMLElement>) => void;
    onPointerUp: (event: React.PointerEvent<HTMLElement>) => void;
    onPointerCancel: (event: React.PointerEvent<HTMLElement>) => void;
    style: React.CSSProperties;
  };
  /** 拖拽松手后用于吞掉误触发 click 的标记 */
  suppressClickRef: React.MutableRefObject<boolean>;
  /** 回答进行中时在球上显示绿色提示点 */
  loading?: boolean;
  onClick: () => void;
}
// @AI-End Fb1qQ 20261015 Claude Code

// @AI-Begin Fb2wW 20261015 Claude Code
/**
 * 全局悬浮球：本体即拖拽手柄，位移不足阈值视为点击展开。
 */
const FloatingAIButton: React.FC<FloatingAIButtonProps> = ({
  position,
  dragHandleProps,
  suppressClickRef,
  loading = false,
  onClick,
}) => {
  const handleClick = () => {
    // 拖拽松手后的 click 不触发展开
    if (suppressClickRef.current) {
      suppressClickRef.current = false;
      return;
    }
    onClick();
  };

  return (
    <Tooltip title="AI 小助手（可拖动）" placement="left">
      <Button
        type="primary"
        shape="circle"
        size="large"
        aria-label="AI 小助手"
        className="floating-ai-fab"
        style={{ left: position.x, top: position.y, ...dragHandleProps.style }}
        onPointerDown={dragHandleProps.onPointerDown}
        onPointerMove={dragHandleProps.onPointerMove}
        onPointerUp={dragHandleProps.onPointerUp}
        onPointerCancel={dragHandleProps.onPointerCancel}
        onClick={handleClick}
      >
        <RobotOutlined />
        {loading && <span className="floating-ai-fab-dot" />}
      </Button>
    </Tooltip>
  );
};

export default FloatingAIButton;
// @AI-End Fb2wW 20261015 Claude Code
