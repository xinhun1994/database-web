// @AI-Begin Fa1oO 20261015 Claude Code
import React, { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import FloatingAIButton from './FloatingAIButton';
import FloatingAIWindow from './FloatingAIWindow';
import { useDraggablePosition } from '../../hooks/useDraggablePosition';
import './floating-assistant.css';
import { useAuth } from '../../contexts/AuthContext';
import { useAIConfig } from '../../contexts/AIConfigContext';
import { useFloatingAssistant } from '../../contexts/FloatingAssistantContext';

const FAB_SIZE = 52;
const NARROW_MEDIA = '(max-width: 768px)';
// @AI-End Fa1oO 20261015 Claude Code

// @AI-Begin Fa2pP 20261015 Claude Code
/**
 * 全站单例悬浮 AI 助手：
 * - 必须挂在 Router 内、Routes 外，避免被 AllRoutes 的 keep-alive 缓存出多实例；
 * - 登录页/未登录/AI 未启用时整体 return null；
 * - 首次展开才懒挂载 AIChatPanel，收起仅 display:none 保活，登出才真正卸载并停轮询；
 * - 窄屏禁用拖拽（CSS 另行把球固定右下、窗近全屏）。
 */
const FloatingAIAssistant: React.FC = () => {
  const { user, isLoading } = useAuth();
  const { aiEnabled, features } = useAIConfig();
  const { open, openAssistant, closeAssistant } = useFloatingAssistant();
  const location = useLocation();
  const [panelMounted, setPanelMounted] = useState(false);
  const [chatLoading, setChatLoading] = useState(false);
  const [isNarrow, setIsNarrow] = useState<boolean>(
    () => typeof window !== 'undefined' && window.matchMedia(NARROW_MEDIA).matches
  );

  const fabDrag = useDraggablePosition({
    storageKey: 'floating-ai-fab-pos-v1',
    size: { width: FAB_SIZE, height: FAB_SIZE },
    getDefaultPosition: () => ({
      x: window.innerWidth - FAB_SIZE - 24,
      y: window.innerHeight - FAB_SIZE - 24
    }),
    disabled: isNarrow,
  });

  // 首次展开懒挂载；之后 display:none 保活
  useEffect(() => {
    if (open) {
      setPanelMounted(true);
    }
  }, [open]);

  // 窄屏监听
  useEffect(() => {
    const media = window.matchMedia(NARROW_MEDIA);
    const onMediaChange = () => setIsNarrow(media.matches);
    media.addEventListener('change', onMediaChange);
    return () => media.removeEventListener('change', onMediaChange);
  }, []);

  if (isLoading || !user || location.pathname === '/login' || !aiEnabled || !features.agent) {
    return null;
  }

  return (
    <>
      {!open && (
        <FloatingAIButton
          position={fabDrag.position}
          dragHandleProps={fabDrag.handleProps}
          suppressClickRef={fabDrag.suppressClickRef}
          loading={chatLoading}
          onClick={() => openAssistant()}
        />
      )}
      {panelMounted && (
        <div style={open ? undefined : { display: 'none' }}>
          <FloatingAIWindow onClose={closeAssistant} onLoadingChange={setChatLoading} />
        </div>
      )}
    </>
  );
};

export default FloatingAIAssistant;
// @AI-End Fa2pP 20261015 Claude Code
