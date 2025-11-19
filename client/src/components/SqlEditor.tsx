import React, { useEffect, useRef, useState, useCallback } from 'react';
import Editor, { OnMount } from '@monaco-editor/react';
import * as monaco from 'monaco-editor';
import { Button, message, Space } from 'antd';
import { BgColorsOutlined } from '@ant-design/icons';
import { ConnectionConfig } from '../types';
import { getAllCompletions, parseTableName, getKeywords, getAISuggestions } from '../utils/sqlAutocomplete';
import { beautifySql } from '../utils/sqlFormatter';

interface SqlEditorProps {
  value: string;
  onChange: (value: string) => void;
  connectionId?: number;
  connection?: ConnectionConfig;
  height?: string;
  placeholder?: string;
  onSelectionChange?: (selectedText: string) => void;
}

const SqlEditor: React.FC<SqlEditorProps> = ({
  value,
  onChange,
  connectionId,
  connection,
  height = '300px',
  placeholder = '请输入SQL语句...',
  onSelectionChange,
}) => {
  const editorRef = useRef<monaco.editor.IStandaloneCodeEditor | null>(null);
  const monacoRef = useRef<typeof monaco | null>(null);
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
    if (connectionId) {
      getAllCompletions(connectionId, connection).then((data) => {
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
  }, [connectionId, connection]);

  // 配置 Monaco Editor
  const handleEditorDidMount: OnMount = useCallback((editor, monaco) => {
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

      // 使用 ref 获取最新的补全数据
      const currentCompletions = completionsRef.current;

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

      // 尝试获取字段名补全
      const tableName = parseTableName(textUntilPosition, offset);
      if (tableName) {
        try {
          const columns = await currentCompletions.getColumns(tableName);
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
        } catch (error) {
          console.error('获取字段列表失败:', error);
        }
      }

      // AI智能补全建议
      if (connectionIdRef.current) {
        try {
          const aiSuggestions = await getAISuggestions(
            connectionIdRef.current,
            textUntilPosition,
            { line: position.lineNumber, column: position.column },
            model.getValue()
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
        </Space>
      </div>
      <Editor
        height={height}
        defaultLanguage="sql"
        defaultValue={initialValueRef.current}
        onChange={(val) => onChange(val || '')}
        onMount={handleEditorDidMount}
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
      />
    </div>
  );
};

export default SqlEditor;

