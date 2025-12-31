/**
 * 复制文本到剪贴板的工具函数
 * 使用多种方法确保在不同浏览器和环境下都能正常工作
 */
export const copyToClipboard = async (text: string): Promise<boolean> => {
  if (!text) {
    return false;
  }

  // 方法1: 使用现代 Clipboard API (如果可用)
  if (navigator.clipboard && window.isSecureContext) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch (err) {
      console.warn('Clipboard API 复制失败，尝试备用方法:', err);
      // 继续尝试备用方法
    }
  }

  // 方法2: 使用传统的 execCommand 方法 (兼容性更好，支持非HTTPS环境)
  try {
    const textArea = document.createElement('textarea');
    textArea.value = text;
    // 设置样式使元素不可见但可选中
    textArea.style.position = 'fixed';
    textArea.style.left = '-999999px';
    textArea.style.top = '-999999px';
    textArea.style.opacity = '0';
    textArea.setAttribute('readonly', '');
    textArea.setAttribute('aria-hidden', 'true');
    document.body.appendChild(textArea);
    
    // 根据浏览器选择最佳的文本选择方法
    if (navigator.userAgent.match(/ipad|iphone/i)) {
      // iOS Safari 特殊处理
      const range = document.createRange();
      range.selectNodeContents(textArea);
      const selection = window.getSelection();
      if (selection) {
        selection.removeAllRanges();
        selection.addRange(range);
        textArea.setSelectionRange(0, text.length);
      }
    } else {
      // 标准浏览器的文本选择
      textArea.select();
      textArea.setSelectionRange(0, text.length);
    }
    
    // 执行复制命令
    const successful = document.execCommand('copy');
    
    // 清理：移除临时元素和选择范围
    document.body.removeChild(textArea);
    const selection = window.getSelection();
    if (selection && selection.rangeCount > 0) {
      selection.removeAllRanges();
    }
    
    if (successful) {
      return true;
    }
  } catch (err) {
    console.error('execCommand 复制失败:', err);
  }

  return false;
};

