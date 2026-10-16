// @AI-Begin Dr1gH 20261015 Claude Code
import type React from 'react';
import { useCallback, useEffect, useRef, useState } from 'react';

export interface FloatingPosition {
  x: number;
  y: number;
}

interface UseDraggablePositionOptions {
  /** 位置持久化键名 */
  storageKey: string;
  /** 被拖拽元素的尺寸，用于边界夹取 */
  size: { width: number; height: number };
  /** 无历史坐标时的默认位置（如相对右下） */
  getDefaultPosition: () => FloatingPosition;
  /** 窄屏等场景禁用拖拽 */
  disabled?: boolean;
}

interface DraggableHandleProps {
  onPointerDown: (event: React.PointerEvent<HTMLElement>) => void;
  onPointerMove: (event: React.PointerEvent<HTMLElement>) => void;
  onPointerUp: (event: React.PointerEvent<HTMLElement>) => void;
  onPointerCancel: (event: React.PointerEvent<HTMLElement>) => void;
  style: React.CSSProperties;
}

const EDGE_MARGIN = 8;

/** 把坐标夹取在当前视口可见范围内 */
const clampPosition = (
  x: number,
  y: number,
  width: number,
  height: number
): FloatingPosition => {
  const maxX = Math.max(EDGE_MARGIN, window.innerWidth - width - EDGE_MARGIN);
  const maxY = Math.max(EDGE_MARGIN, window.innerHeight - height - EDGE_MARGIN);
  return {
    x: Math.min(Math.max(x, EDGE_MARGIN), maxX),
    y: Math.min(Math.max(y, EDGE_MARGIN), maxY),
  };
};

/** 读取持久化坐标，脏数据或越界一律回退默认位置 */
const readStoredPosition = (
  storageKey: string,
  width: number,
  height: number,
  getDefaultPosition: () => FloatingPosition
): FloatingPosition => {
  try {
    const raw = localStorage.getItem(storageKey);
    if (!raw) {
      return clampPosition(getDefaultPosition().x, getDefaultPosition().y, width, height);
    }
    const parsed = JSON.parse(raw) as Partial<FloatingPosition>;
    if (typeof parsed.x !== 'number' || typeof parsed.y !== 'number') {
      return clampPosition(getDefaultPosition().x, getDefaultPosition().y, width, height);
    }
    return clampPosition(parsed.x, parsed.y, width, height);
  } catch {
    return clampPosition(getDefaultPosition().x, getDefaultPosition().y, width, height);
  }
};
// @AI-End Dr1gH 20261015 Claude Code

// @AI-Begin Dr2jK 20261015 Claude Code
/**
 * 零依赖悬浮元素拖拽：
 * - 仅绑定到手柄（标题栏/悬浮球），正文区域不拦截指针；
 * - 4px 位移阈值区分点击与拖拽，拖拽松手后的 click 会被 suppressClickRef 吞掉；
 * - rAF 节流更新坐标，边界实时夹取，松手写 localStorage；
 * - 窗口缩放/移动端动态栏变化时重新夹取，外接屏拔掉后自动回到默认位。
 */
export const useDraggablePosition = ({
  storageKey,
  size,
  getDefaultPosition,
  disabled = false,
}: UseDraggablePositionOptions) => {
  const [position, setPosition] = useState<FloatingPosition>(() =>
    readStoredPosition(storageKey, size.width, size.height, getDefaultPosition)
  );
  const suppressClickRef = useRef(false);
  const dragStateRef = useRef<{
    pointerId: number;
    startX: number;
    startY: number;
    originX: number;
    originY: number;
    moved: boolean;
    rafId: number | null;
    next: FloatingPosition | null;
  } | null>(null);

  const persistPosition = useCallback((next: FloatingPosition) => {
    try {
      localStorage.setItem(storageKey, JSON.stringify(next));
    } catch {
      // localStorage 不可用时仅丢失位置记忆，不影响拖拽
    }
  }, [storageKey]);

  const handlePointerDown = useCallback(
    (event: React.PointerEvent<HTMLElement>) => {
      if (disabled) {
        return;
      }
      // 标题栏内的按钮等显式标记元素不发起拖拽
      if ((event.target as HTMLElement).closest('.floating-ai-no-drag')) {
        return;
      }
      if (event.button !== 0) {
        return;
      }
      event.preventDefault();
      const currentTarget = event.currentTarget;
      currentTarget.setPointerCapture(event.pointerId);
      dragStateRef.current = {
        pointerId: event.pointerId,
        startX: event.clientX,
        startY: event.clientY,
        originX: position.x,
        originY: position.y,
        moved: false,
        rafId: null,
        next: null,
      };
      suppressClickRef.current = false;
    },
    [disabled, position.x, position.y]
  );

  const handlePointerMove = useCallback(
    (event: React.PointerEvent<HTMLElement>) => {
      const drag = dragStateRef.current;
      if (!drag || event.pointerId !== drag.pointerId) {
        return;
      }
      const deltaX = event.clientX - drag.startX;
      const deltaY = event.clientY - drag.startY;
      if (!drag.moved && Math.hypot(deltaX, deltaY) >= 4) {
        drag.moved = true;
        document.body.classList.add('floating-ai-dragging');
      }
      if (!drag.moved) {
        return;
      }
      drag.next = clampPosition(
        drag.originX + deltaX,
        drag.originY + deltaY,
        size.width,
        size.height
      );
      if (drag.rafId === null) {
        drag.rafId = window.requestAnimationFrame(() => {
          if (dragStateRef.current === drag && drag.next) {
            setPosition(drag.next);
          }
          drag.rafId = null;
        });
      }
    },
    [size.width, size.height]
  );

  const handlePointerUp = useCallback(
    (event: React.PointerEvent<HTMLElement>) => {
      const drag = dragStateRef.current;
      if (!drag || event.pointerId !== drag.pointerId) {
        return;
      }
      if (drag.rafId !== null) {
        window.cancelAnimationFrame(drag.rafId);
      }
      if (drag.moved && drag.next) {
        setPosition(drag.next);
        persistPosition(drag.next);
      }
      // 拖拽松手后浏览器仍会派发 click，此处通知 onClick 吞掉
      suppressClickRef.current = drag.moved;
      document.body.classList.remove('floating-ai-dragging');
      try {
        event.currentTarget.releasePointerCapture(event.pointerId);
      } catch {
        // 指针已释放时忽略
      }
      dragStateRef.current = null;
    },
    [persistPosition]
  );

  // 视口尺寸变化（缩放窗口/旋转屏/拔掉外接屏/移动端动态栏）后重新夹取
  useEffect(() => {
    if (disabled) {
      return;
    }
    const reposition = () => {
      setPosition((prev) => {
        const next = clampPosition(prev.x, prev.y, size.width, size.height);
        if (next.x !== prev.x || next.y !== prev.y) {
          persistPosition(next);
        }
        return next;
      });
    };
    window.addEventListener('resize', reposition);
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', reposition);
    }
    return () => {
      window.removeEventListener('resize', reposition);
      if (window.visualViewport) {
        window.visualViewport.removeEventListener('resize', reposition);
      }
    };
  }, [disabled, size.width, size.height, persistPosition]);

  const handleProps: DraggableHandleProps = {
    onPointerDown: handlePointerDown,
    onPointerMove: handlePointerMove,
    onPointerUp: handlePointerUp,
    onPointerCancel: handlePointerUp,
    style: { touchAction: 'none' },
  };

  return { position, handleProps, suppressClickRef };
};
// @AI-End Dr2jK 20261015 Claude Code
