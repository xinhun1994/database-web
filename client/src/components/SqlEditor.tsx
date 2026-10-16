import React, { useEffect, useRef, useState, useCallback } from 'react';
import Editor, { OnMount, useMonaco } from '@monaco-editor/react';
import type * as monaco from 'monaco-editor';
import { Button, message, Space } from 'antd';
// @AI-Begin R7kX2 20260921 Claude Code
import { BgColorsOutlined, ExpandOutlined, CompressOutlined } from '@ant-design/icons';
// @AI-End R7kX2 20260921 Claude Code
import MonacoErrorBoundary from './MonacoErrorBoundary';

// @monaco-editor/react 会自动从 node_modules 加载 Monaco Editor
// 不需要手动配置路径，它会自动处理资源加载
import { ConnectionConfig } from '../types';
import { getAllCompletions, parseTableName, getKeywords, getAISuggestions } from '../utils/sqlAutocomplete';
import { beautifySql } from '../utils/sqlFormatter';
import { useAIConfig } from '../contexts/AIConfigContext';

// @AI-Begin d2Xp8 20261016 Claude Code
// 「查看DDL」解析结果：对象名 + 表/视图类型 + 可选 schema 前缀
interface DdlTarget {
  objectName: string;
  objectType: 'table' | 'view';
  schema?: string;
}

// 标识符允许字符（字母数字、下划线、$、#，覆盖 Oracle 命名习惯）
const IDENT_CHAR_PATTERN = /[A-Za-z0-9_$#]/;

// 去除单个标识符两侧的引号（"/反引号/方括号）
const stripIdentifierQuotes = (s: string): string => {
  const t = s.trim();
  if (
    (t.startsWith('"') && t.endsWith('"')) ||
    (t.startsWith('`') && t.endsWith('`')) ||
    (t.startsWith('[') && t.endsWith(']'))
  ) {
    return t.slice(1, -1);
  }
  return t;
};

// 在一行内从结束位置（0-based，含该位置）向左读取一个标识符段，支持引号包裹
const readSegmentLeft = (
  line: string,
  endIdx: number
): { text: string; nextIdx: number } | null => {
  const ch = line.charAt(endIdx);
  // 闭引号：回找对应开引号，取引号内原文（保留原始大小写）
  if (ch === '"' || ch === '`' || ch === ']') {
    const open = ch === ']' ? '[' : ch;
    const start = line.lastIndexOf(open, endIdx - 1);
    if (start === -1) return null;
    return { text: line.substring(start + 1, endIdx), nextIdx: start - 1 };
  }
  if (!IDENT_CHAR_PATTERN.test(ch)) return null;
  let s = endIdx;
  while (s - 1 >= 0 && IDENT_CHAR_PATTERN.test(line.charAt(s - 1))) s--;
  return { text: line.substring(s, endIdx + 1), nextIdx: s - 1 };
};

// 无选区点击时，从点击位置向两侧取词并向左合并 schema. 限定符
const readQualifiedNameAt = (
  model: monaco.editor.ITextModel,
  position: monaco.Position
): string | null => {
  const line = model.getLineContent(position.lineNumber);
  // Monaco 点击列（1-based）右侧字符的 0-based 索引为 column-1，左侧为 column-2
  const rightIdx = position.column - 1;
  const leftIdx = position.column - 2;
  let first: { text: string; nextIdx: number } | null = null;
  if (rightIdx < line.length) {
    first = readSegmentLeft(line, rightIdx);
  }
  if (!first && leftIdx >= 0) {
    first = readSegmentLeft(line, leftIdx);
  }
  if (!first) return null;
  const segments: string[] = [first.text];
  let idx = first.nextIdx;
  // 最多再向左合并两层（catalog.schema.name）
  for (let depth = 0; depth < 2 && idx >= 0; depth++) {
    while (idx >= 0 && /\s/.test(line.charAt(idx))) idx--;
    if (idx < 0 || line.charAt(idx) !== '.') break;
    idx--;
    while (idx >= 0 && /\s/.test(line.charAt(idx))) idx--;
    if (idx < 0) break;
    const seg = readSegmentLeft(line, idx);
    if (!seg) break;
    segments.unshift(seg.text);
    idx = seg.nextIdx;
  }
  return segments.join('.');
};

// 规范化选中文本：只保留开头的限定标识符（截断空白/逗号/分号/括号），再拆 schema 段
const normalizeSelectedName = (raw: string): { name: string; schema?: string } | null => {
  const matched = raw.trim().match(/^["`\[\]A-Za-z0-9_$#.]+/);
  if (!matched) return null;
  const parts = matched[0]
    .split('.')
    .map(stripIdentifierQuotes)
    .filter((p) => p !== '');
  if (parts.length === 0) return null;
  return {
    name: parts[parts.length - 1],
    schema: parts.length >= 2 ? parts[parts.length - 2] : undefined,
  };
};

// 解析 DDL 目标：有选区用选区文本，否则取（点击）位置的限定名；并按表/视图名单判型（表优先，大小写不敏感）
const resolveDdlTarget = (
  editor: monaco.editor.IStandaloneCodeEditor,
  tables: string[],
  views: string[],
  clickPosition?: monaco.Position
): DdlTarget | null => {
  const model = editor.getModel();
  if (!model) return null;
  let parsed: { name: string; schema?: string } | null = null;
  if (clickPosition) {
    // Ctrl/Cmd+单击：直接以点击位置取词，忽略旧选区与旧光标
    const qualified = readQualifiedNameAt(model, clickPosition);
    if (qualified) parsed = normalizeSelectedName(qualified);
  } else {
    const selection = editor.getSelection();
    if (selection && !selection.isEmpty()) {
      parsed = normalizeSelectedName(model.getValueInRange(selection));
    } else {
      const position = editor.getPosition();
      if (!position) return null;
      const qualified = readQualifiedNameAt(model, position);
      if (qualified) parsed = normalizeSelectedName(qualified);
    }
  }
  if (!parsed || !parsed.name) return null;
  const lower = parsed.name.toLowerCase();
  if (tables.some((t) => t && t.toLowerCase() === lower)) {
    return { objectName: parsed.name, objectType: 'table', schema: parsed.schema };
  }
  if (views.some((v) => v && v.toLowerCase() === lower)) {
    return { objectName: parsed.name, objectType: 'view', schema: parsed.schema };
  }
  return null;
};
// @AI-End d2Xp8 20261016 Claude Code

const AI_SUGGESTION_TIMEOUT = 800; // ms; guard AI request latency from blocking基本补全

const withTimeout = <T,>(promise: Promise<T>, timeout: number, fallback: T): Promise<T> => {
  return new Promise((resolve) => {
    let settled = false;
    const timer = setTimeout(() => {
      if (settled) {
        return;
      }
      settled = true;
      resolve(fallback);
    }, timeout);

    promise
      .then((value) => {
        if (settled) {
          return;
        }
        settled = true;
        clearTimeout(timer);
        resolve(value);
      })
      .catch(() => {
        if (settled) {
          return;
        }
        settled = true;
        clearTimeout(timer);
        resolve(fallback);
      });
  });
};

interface SqlEditorProps {
  value: string;
  onChange: (value: string) => void;
  connectionId?: number;
  connection?: ConnectionConfig;
  height?: string;
// @AI-Begin M4qP9 20260921 Claude Code
  /** 展开态高度，默认 60vh，可由调用方覆盖 */
  expandedHeight?: string;
// @AI-End M4qP9 20260921 Claude Code
  placeholder?: string;
  onSelectionChange?: (selectedText: string) => void;
  // @AI-Begin q7Wn3 20261016 Claude Code
  /** 查看表/视图 DDL：由编辑器在右键菜单或 Ctrl+单击时回调，payload 已完成名称解析与表/视图判型 */
  onViewDdl?: (payload: { objectName: string; objectType: 'table' | 'view'; schema?: string }) => void;
  // @AI-End q7Wn3 20261016 Claude Code
}

const SqlEditor: React.FC<SqlEditorProps> = ({
  value,
  onChange,
  connectionId,
  connection,
  height = '300px',
// @AI-Begin T8wN5 20260921 Claude Code
  expandedHeight = '60vh',
// @AI-End T8wN5 20260921 Claude Code
  placeholder = '请输入SQL语句...',
  onSelectionChange,
  // @AI-Begin W2eR5 20261016 Claude Code
  onViewDdl,
  // @AI-End W2eR5 20261016 Claude Code
}) => {
  const { aiEnabled, features } = useAIConfig();
  const aiAutocompleteEnabled = aiEnabled && features.autocomplete;
  const editorRef = useRef<monaco.editor.IStandaloneCodeEditor | null>(null);
  type MonacoNS = typeof import('monaco-editor');
  const monacoRef = useRef<MonacoNS | null>(null);
  
  // 使用 useMonaco hook 检查 Monaco 加载状态
  const monacoInstance = useMonaco();
  const [, forceUpdate] = useState(0);

// @AI-Begin K3zL7 20260921 Claude Code
  // 就地放大状态：展开后编辑器撑高，页面下方内容被下推
  const [expanded, setExpanded] = useState(false);
  // 实际生效高度：展开用 expandedHeight，收起用调用方传入的 height
  const effectiveHeight = expanded ? expandedHeight : height;
// @AI-End K3zL7 20260921 Claude Code
  
  // 直接使用全局 monaco 作为后备方案
  const globalMonacoRef = useRef<any>(null);
  const editorContainerRef = useRef<HTMLDivElement>(null);
  const [useDirectMonaco, setUseDirectMonaco] = useState(false);
  
  useEffect(() => {
    // 定期检查全局 monaco
    const checkGlobalMonaco = () => {
      if ((window as any).monaco && !globalMonacoRef.current) {
        globalMonacoRef.current = (window as any).monaco;
        // 如果 useMonaco 返回 null，使用直接创建方式
        if (!monacoInstance) {
          setUseDirectMonaco(true);
        }
        forceUpdate(prev => prev + 1);
      }
    };
    
    checkGlobalMonaco();
    const interval = setInterval(checkGlobalMonaco, 500);
    return () => clearInterval(interval);
  }, [monacoInstance]);
  
  // 直接使用全局 monaco 创建 editor
  useEffect(() => {
    if (useDirectMonaco && globalMonacoRef.current && editorContainerRef.current && !editorRef.current) {
      const monaco = globalMonacoRef.current;
      
      try {
        const editor = monaco.editor.create(editorContainerRef.current, {
          value: initialValueRef.current,
          language: 'sql',
          theme: 'vs',
          minimap: { enabled: false },
          scrollBeyondLastLine: false,
          fontSize: 14,
          lineNumbers: 'on',
          wordWrap: 'on',
          automaticLayout: true,
          tabSize: 2,
          suggestOnTriggerCharacters: true,
          quickSuggestions: {
            other: true,
            comments: false,
            strings: false,
          },
        });
        
        editorRef.current = editor;
        monacoRef.current = monaco;
        
        // 监听内容变化，同步到 onChange
        const changeDisposable = editor.onDidChangeModelContent(() => {
          const currentValue = editor.getValue();
          onChange(currentValue);
        });
        
        // 存储 disposable，以便清理
        (editor as any).__changeDisposable = changeDisposable;
        
        // 调用原来的 handleEditorDidMount 逻辑
        handleEditorDidMount(editor, monaco);
      } catch (error) {
        // 静默处理错误
      }
    }
    
    return () => {
      if (editorRef.current && useDirectMonaco) {
        editorRef.current.dispose();
        editorRef.current = null;
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [useDirectMonaco]); // initialValueRef 是 ref，不会变化，不需要加入依赖
  
  // 检查组件渲染和 Monaco 状态
  useEffect(() => {
    const checkMonaco = () => {
      const hasGlobalMonaco = !!(window as any).monaco;
      
      // 如果全局 monaco 存在但 useMonaco 返回 null，尝试手动触发
      if (hasGlobalMonaco && (window as any).monaco?.editor && !monacoInstance) {
        // 强制组件重新渲染，让 Editor 有机会检测到 monaco
        forceUpdate(prev => prev + 1);
      }
    };
    
    checkMonaco();
    
    // 监听 monaco-ready 事件
    const handleMonacoReady = () => {
      forceUpdate(prev => prev + 1);
    };
    window.addEventListener('monaco-ready', handleMonacoReady);
    
    // 定期检查（作为后备方案）
    const interval = setInterval(() => {
      if ((window as any).monaco?.editor && !monacoInstance) {
        forceUpdate(prev => prev + 1);
      }
    }, 1000);
    
    return () => {
      window.removeEventListener('monaco-ready', handleMonacoReady);
      clearInterval(interval);
    };
  }, [monacoInstance]);
  const completionsRef = useRef<{
    keywords: string[];
    tables: string[];
    views: string[];
    getColumns: (tableName: string) => Promise<string[]>;
  }>({
    keywords: [],
    tables: [],
    views: [],
    getColumns: async () => [],
  });
  const [completions, setCompletions] = useState<{
    keywords: string[];
    tables: string[];
    views: string[];
    getColumns: (tableName: string) => Promise<string[]>;
  }>({
    keywords: [],
    tables: [],
    views: [],
    getColumns: async () => [],
  });
  const debounceTimerRef = useRef<NodeJS.Timeout | null>(null);
  const pendingCompletionRef = useRef<{
    resolve: (value: any) => void;
    reject: (error: any) => void;
    model: monaco.editor.ITextModel;
    position: monaco.Position;
  } | null>(null);
  const connectionIdRef = useRef<number | undefined>(connectionId);
  const initialValueRef = useRef(value || '');

  // @AI-Begin Y6tU9 20261016 Claude Code
  // 查看 DDL 回调与当前连接存 ref：onMount 只注册一次，注册体内始终读取最新值
  const onViewDdlRef = useRef<SqlEditorProps['onViewDdl']>(onViewDdl);
  const connectionRef = useRef<ConnectionConfig | undefined>(connection);
  useEffect(() => {
    onViewDdlRef.current = onViewDdl;
    connectionRef.current = connection;
  });
  // @AI-End Y6tU9 20261016 Claude Code

  useEffect(() => {
    connectionIdRef.current = connectionId;
  }, [connectionId]);

  // 同步外部 value 变更（例如 AI 优化结果、历史记录回填）
  useEffect(() => {
    if (!editorRef.current) {
      return;
    }
    const editor = editorRef.current;
    const currentValue = editor.getValue();
    const nextValue = value ?? '';

    if (currentValue === nextValue) {
      return;
    }

    const model = editor.getModel();
    if (!model) {
      editor.setValue(nextValue);
      return;
    }

    editor.pushUndoStop();
    editor.executeEdits('external-value-sync', [
      {
        range: model.getFullModelRange(),
        text: nextValue,
      },
    ]);
    editor.pushUndoStop();

    const lastLine = model.getLineCount();
    const lastColumn = model.getLineMaxColumn(lastLine);
    editor.setPosition({ lineNumber: lastLine, column: lastColumn });
  }, [value]);

  // 加载补全数据
  useEffect(() => {
    // @AI-Begin W8vO2 20261016 Claude Code
    // 多查询页签下连接切换更频繁：补全响应乱序到达时丢弃过期数据，避免在新连接上补出旧连接的表名
    let cancelled = false;
    // @AI-End W8vO2 20261016 Claude Code
    if (connectionId) {
      getAllCompletions(connectionId, connection).then((data) => {
        // @AI-Begin X9wP3 20261016 Claude Code
        if (cancelled) return;
        // @AI-End X9wP3 20261016 Claude Code
        completionsRef.current = data;
        setCompletions(data);
      });
    } else {
      // 即使没有 connectionId，也加载关键字
      const keywords = getKeywords(connection?.databaseType);
      const data = {
        keywords,
        tables: [],
        views: [],
        getColumns: async () => [],
      };
      completionsRef.current = data;
      setCompletions(data);
    }
    // @AI-Begin Y0xQ4 20261016 Claude Code
    return () => {
      cancelled = true;
    };
    // @AI-End Y0xQ4 20261016 Claude Code
  }, [connectionId, connection]);

  // 配置 Monaco Editor
  const handleEditorDidMount: OnMount = useCallback((editor, monaco) => {
    // 添加错误处理，防止 [object Event] 错误
    try {
      editorRef.current = editor;
      monacoRef.current = monaco;

    // 实际的补全逻辑
    const mapKind = (kind?: string) => {
      if (!kind) {
        return monaco.languages.CompletionItemKind.Snippet;
      }
      switch (kind.toUpperCase()) {
        case 'TABLE':
          return monaco.languages.CompletionItemKind.Class;
        case 'COLUMN':
          return monaco.languages.CompletionItemKind.Field;
        case 'KEYWORD':
          return monaco.languages.CompletionItemKind.Keyword;
        case 'FUNCTION':
          return monaco.languages.CompletionItemKind.Function;
        default:
          return monaco.languages.CompletionItemKind.Snippet;
      }
    };

    const generateCompletions = async (
      model: monaco.editor.ITextModel,
      position: monaco.Position
    ): Promise<monaco.languages.CompletionList> => {
      const word = model.getWordUntilPosition(position);
      const range = {
        startLineNumber: position.lineNumber,
        endColumn: word.endColumn,
        startColumn: word.startColumn,
        endLineNumber: position.lineNumber,
      };

      const textUntilPosition = model.getValueInRange({
        startLineNumber: 1,
        startColumn: 1,
        endLineNumber: position.lineNumber,
        endColumn: position.column,
      });

      const offset = model.getOffsetAt(position);
      const suggestions: monaco.languages.CompletionItem[] = [];

      // 检查是否在输入别名. 的情况（例如：a. 或 a.col）
      const aliasDotMatch = textUntilPosition.match(/([\w]+)\.([\w]*)$/);
      const isAliasDotContext = aliasDotMatch !== null;

      // 使用 ref 获取最新的补全数据
      const currentCompletions = completionsRef.current;

      // 尝试获取字段名补全（优先处理）
      const tableName = parseTableName(textUntilPosition, offset);
      if (tableName) {
        console.log(`[字段补全] 解析到表名: ${tableName}, 当前词: ${word.word}, 是否别名上下文: ${isAliasDotContext}`);
        try {
          // 清除该表名的缓存，强制重新获取
          const columns = await currentCompletions.getColumns(tableName);
          console.log(`[字段补全] 获取到 ${columns.length} 个字段:`, columns);
          if (columns.length > 0) {
            columns.forEach((column) => {
              if (column.toLowerCase().includes(word.word.toLowerCase()) || word.word === '') {
                suggestions.push({
                  label: column,
                  kind: monaco.languages.CompletionItemKind.Field,
                  insertText: column,
                  range,
                  detail: `字段 (${tableName})`,
                  documentation: `字段: ${column} (来自表 ${tableName})`,
                });
              }
            });
          } else {
            console.warn(`[字段补全] 表 ${tableName} 的字段列表为空，可能是API调用失败或表不存在`);
          }
        } catch (error) {
          console.error('[字段补全] 获取字段列表失败:', error);
        }
      } else {
        console.log(`[字段补全] 未解析到表名, 当前SQL: ${textUntilPosition.substring(Math.max(0, textUntilPosition.length - 100))}`);
      }

      // 如果是别名点号上下文（例如：a.），只显示字段提示，不显示其他类型的提示
      if (isAliasDotContext && tableName) {
        console.log(`[字段补全] 别名点号上下文，只显示字段提示`);
        return { suggestions };
      }

      // 如果不是别名点号上下文，显示其他类型的提示
      // 添加关键字补全
      currentCompletions.keywords.forEach((keyword) => {
        if (keyword.toLowerCase().startsWith(word.word.toLowerCase()) || word.word === '') {
          suggestions.push({
            label: keyword,
            kind: monaco.languages.CompletionItemKind.Keyword,
            insertText: keyword,
            range,
            detail: 'SQL 关键字',
          });
        }
      });

      // 添加表名补全
      currentCompletions.tables.forEach((table) => {
        if (table.toLowerCase().includes(word.word.toLowerCase()) || word.word === '') {
          suggestions.push({
            label: table,
            kind: monaco.languages.CompletionItemKind.Class,
            insertText: table,
            range,
            detail: '表',
            documentation: `表: ${table}`,
          });
        }
      });

      // 添加视图名补全
      currentCompletions.views.forEach((view) => {
        if (view.toLowerCase().includes(word.word.toLowerCase()) || word.word === '') {
          suggestions.push({
            label: view,
            kind: monaco.languages.CompletionItemKind.Interface,
            insertText: view,
            range,
            detail: '视图',
            documentation: `视图: ${view}`,
          });
        }
      });

      // AI智能补全建议（仅在AI功能启用时）
      if (aiAutocompleteEnabled && connectionIdRef.current) {
        try {
          const aiSuggestions = await withTimeout(
            getAISuggestions(
              connectionIdRef.current,
              textUntilPosition,
              { line: position.lineNumber, column: position.column },
              model.getValue()
            ),
            AI_SUGGESTION_TIMEOUT,
            []
          );
          aiSuggestions.forEach((item) => {
            if (!item.label || !item.insertText) {
              return;
            }
            suggestions.push({
              label: item.label,
              insertText: item.insertText,
              kind: mapKind(item.kind),
              range,
              detail: item.detail || 'AI补全',
              documentation: item.documentation,
            });
          });
        } catch (error) {
          console.error('AI补全失败:', error);
        }
      }

      return { suggestions };
    };

    // 注册自动补全提供者（带防抖）
    const disposable = monaco.languages.registerCompletionItemProvider('sql', {
      provideCompletionItems: async (model, position) => {
        // 清除之前的定时器
        if (debounceTimerRef.current) {
          clearTimeout(debounceTimerRef.current);
          debounceTimerRef.current = null;
          // 如果有待处理的补全请求，先解决它（返回空列表，避免显示错误）
          if (pendingCompletionRef.current) {
            pendingCompletionRef.current.resolve({ suggestions: [] });
            pendingCompletionRef.current = null;
          }
        }

        // 返回一个 Promise，在防抖延迟后解析
        return new Promise((resolve, reject) => {
          // 保存当前的 model 和 position，用于验证
          const currentModel = model;
          const currentPosition = position;
          
          pendingCompletionRef.current = { resolve, reject, model: currentModel, position: currentPosition };
          
          debounceTimerRef.current = setTimeout(async () => {
            // 验证 model 和 position 是否仍然有效（用户可能已经移动了光标）
            if (pendingCompletionRef.current && 
                pendingCompletionRef.current.model === currentModel &&
                pendingCompletionRef.current.position.lineNumber === currentPosition.lineNumber &&
                pendingCompletionRef.current.position.column === currentPosition.column) {
              try {
                const result = await generateCompletions(currentModel, currentPosition);
                pendingCompletionRef.current.resolve(result);
                pendingCompletionRef.current = null;
              } catch (error) {
                // 出错时返回空列表而不是拒绝 Promise，避免显示错误
                console.error('生成补全建议时出错:', error);
                if (pendingCompletionRef.current) {
                  pendingCompletionRef.current.resolve({ suggestions: [] });
                  pendingCompletionRef.current = null;
                }
              }
            }
            debounceTimerRef.current = null;
          }, 1500); // 1.5秒延迟
        });
      },
      triggerCharacters: ['.', ' '],
    });

    // @AI-Begin v4Kd8 20261016 Claude Code
    // 「查看DDL」公共逻辑：名单为空时兜底拉取一次（getAllCompletions 带缓存），再解析并判型
    const triggerViewDdl = async (
      ed: monaco.editor.IStandaloneCodeEditor,
      clickPosition?: monaco.Position
    ) => {
      const connId = connectionIdRef.current;
      if (!connId) {
        message.warning('请先选择连接');
        return;
      }
      let list = completionsRef.current;
      if (!list.tables.length && !list.views.length) {
        const loaded = await getAllCompletions(connId, connectionRef.current);
        completionsRef.current = loaded;
        list = loaded;
      }
      const target = resolveDdlTarget(ed, list.tables, list.views, clickPosition);
      if (!target) {
        message.warning('未在当前连接的表/视图列表中找到该对象（列表可能仍在加载，请稍后重试）');
        return;
      }
      onViewDdlRef.current?.(target);
    };

    // 右键菜单「查看DDL」：取选中文本或光标所在词
    const viewDdlAction = editor.addAction({
      id: 'view-object-ddl',
      label: '查看DDL',
      contextMenuGroupId: 'navigation',
      run: (ed) => {
        void triggerViewDdl(ed as monaco.editor.IStandaloneCodeEditor);
      },
    });
    // @AI-End v4Kd8 20261016 Claude Code

    // @AI-Begin n6Ws2 20261016 Claude Code
    // Ctrl/Cmd + 左键单击表名/视图名查看 DDL：
    // 先用已缓存名单同步判定；页面刚加载/刚切换连接名单为空时，异步兜底拉取后再判一次。
    // 未命中全程静默，不干扰普通词的 Monaco 默认行为。
    const viewDdlMouseDown = editor.onMouseDown((e) => {
      if (!(e.event.ctrlKey || e.event.metaKey)) return;
      const clickPosition = e.target.position;
      // 点击位置无法解析到文本坐标（行号、滚动条等）时直接放行
      if (!clickPosition) {
        return;
      }
      const resolveAndFire = (tables: string[], views: string[]): boolean => {
        const target = resolveDdlTarget(editor, tables, views, clickPosition);
        if (!target) return false;
        // onMouseDown 触发时 Monaco 已按修饰键处理光标，恢复为点击位置的单光标
        editor.setPosition(clickPosition);
        onViewDdlRef.current?.(target);
        return true;
      };
      if (resolveAndFire(completionsRef.current.tables, completionsRef.current.views)) {
        e.event.preventDefault?.();
        return;
      }
      const connId = connectionIdRef.current;
      if (!connId) {
        return;
      }
      // 名单非空仍未命中说明该词不是表/视图；仅在名单为空（加载未完成）时兜底请求
      if (completionsRef.current.tables.length > 0 || completionsRef.current.views.length > 0) {
        return;
      }
      void getAllCompletions(connId, connectionRef.current).then((loaded) => {
        completionsRef.current = loaded;
        resolveAndFire(loaded.tables, loaded.views);
      });
    });
    // @AI-End n6Ws2 20261016 Claude Code

    // 监听选择变化
    if (onSelectionChange) {
      const selectionDisposable = editor.onDidChangeCursorSelection(() => {
        const selection = editor.getSelection();
        if (selection) {
          const selectedText = editor.getModel()?.getValueInRange(selection) || '';
          onSelectionChange(selectedText);
        }
      });

      // 存储清理函数
      (editor as any).__disposables = (editor as any).__disposables || [];
      (editor as any).__disposables.push(disposable, selectionDisposable);
    } else {
      (editor as any).__disposables = (editor as any).__disposables || [];
      (editor as any).__disposables.push(disposable);
    }

    // @AI-Begin u2Xc6 20261016 Claude Code
    // 注册「查看DDL」右键菜单与 Ctrl/Cmd+单击监听，随编辑器卸载统一清理
    (editor as any).__disposables.push(viewDdlAction, viewDdlMouseDown);
    // @AI-End u2Xc6 20261016 Claude Code

    // 配置编辑器选项
    editor.updateOptions({
      minimap: { enabled: false },
      scrollBeyondLastLine: false,
      fontSize: 14,
      lineNumbers: 'on',
      wordWrap: 'on',
      automaticLayout: true,
      tabSize: 2,
      suggestOnTriggerCharacters: true,
      quickSuggestions: {
        other: true,
        comments: false,
        strings: false,
      },
    });
    } catch (error: any) {
      // 静默处理 Monaco Editor 初始化错误
      const errorStr = String(error || '');
      if (errorStr.includes('[object Event]') || errorStr.includes('handleError')) {
        return;
      }
      // 其他错误静默处理
    }
  }, [onSelectionChange]);

  // 清理函数
  useEffect(() => {
    return () => {
      // 清除防抖定时器
      if (debounceTimerRef.current) {
        clearTimeout(debounceTimerRef.current);
        debounceTimerRef.current = null;
      }
      // 清理待处理的补全请求
      if (pendingCompletionRef.current) {
        pendingCompletionRef.current.resolve({ suggestions: [] });
        pendingCompletionRef.current = null;
      }
      // 清理编辑器资源
      if (editorRef.current) {
        const disposables = (editorRef.current as any).__disposables;
        if (disposables) {
          disposables.forEach((d: any) => d.dispose());
        }
      }
    };
  }, []);

  // 格式化 SQL
  const handleFormat = () => {
    if (!value || !value.trim()) {
      message.warning('没有可格式化的 SQL 语句');
      return;
    }

    try {
      const formatted = beautifySql(value, connection);
      if (formatted === value) {
        message.info('SQL 已经是格式化状态');
        return;
      }
      
      // 更新编辑器内容
      onChange(formatted);
      
      // 如果编辑器已加载，直接设置内容并移动光标
      if (editorRef.current) {
        const model = editorRef.current.getModel();
        if (model) {
          editorRef.current.executeEdits('format', [{
            range: model.getFullModelRange(),
            text: formatted,
          }]);
        }
        editorRef.current.setPosition({ lineNumber: 1, column: 1 });
        editorRef.current.revealLine(1);
        editorRef.current.focus();
      }
      
      message.success('SQL 格式化成功');
    } catch (error: any) {
      console.error('格式化失败:', error);
      message.error('SQL 格式化失败: ' + (error.message || '未知错误'));
    }
  };

  return (
    <MonacoErrorBoundary>
      <div style={{ border: '1px solid #d9d9d9', borderRadius: '4px', overflow: 'hidden' }}>
      <div style={{ 
        padding: '4px 8px', 
        background: '#fafafa', 
        borderBottom: '1px solid #d9d9d9',
        display: 'flex',
        justifyContent: 'flex-end',
        alignItems: 'center'
      }}>
        <Space size="small">
          <Button
            type="text"
            size="small"
            icon={<BgColorsOutlined />}
            onClick={handleFormat}
            title="格式化 SQL (美化)"
          >
            美化
          </Button>
{/* @AI-Begin F6hJ4 20260921 Claude Code */}
          <Button
            type="text"
            size="small"
            icon={expanded ? <CompressOutlined /> : <ExpandOutlined />}
            onClick={() => setExpanded(prev => !prev)}
            title={expanded ? '恢复编辑器高度' : '放大编辑器高度'}
          >
            {expanded ? '恢复' : '放大'}
          </Button>
{/* @AI-End F6hJ4 20260921 Claude Code */}
        </Space>
      </div>
      {useDirectMonaco && globalMonacoRef.current ? (
        // @AI-Begin P9vB6 20260921 Claude Code
        <div ref={editorContainerRef} style={{ height: effectiveHeight, border: '1px solid #d9d9d9' }} />
        // @AI-End P9vB6 20260921 Claude Code
      ) : (
        <Editor
          // @AI-Begin D5sG8 20260921 Claude Code
          height={effectiveHeight}
          // @AI-End D5sG8 20260921 Claude Code
          defaultLanguage="sql"
          defaultValue={initialValueRef.current}
          onChange={(val) => onChange(val || '')}
          onMount={handleEditorDidMount}
          onValidate={(markers) => {
            // 静默处理验证错误，避免显示 [object Event]
            // markers 是验证标记数组，这里不做处理
          }}
          options={{
            minimap: { enabled: false },
            scrollBeyondLastLine: false,
            fontSize: 14,
            lineNumbers: 'on',
            wordWrap: 'on',
            automaticLayout: true,
            tabSize: 2,
            suggestOnTriggerCharacters: true,
            quickSuggestions: {
              other: true,
              comments: false,
              strings: false,
            },
          }}
          theme="vs"
          loading={<div>加载编辑器...</div>}
        />
      )}
      </div>
    </MonacoErrorBoundary>
  );
};

export default SqlEditor;

