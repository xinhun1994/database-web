import React, { useState, useEffect, useRef, useMemo, useCallback } from 'react';
import {
  Card,
  Button,
  Space,
  message,
  Select,
  Typography,
  Table,
  Tag,
  Progress,
  InputNumber,
  Tabs,
  Alert,
  Empty,
  Collapse,
  Modal,
  Input,
} from 'antd';
import {
  PlayCircleOutlined,
  StopOutlined,
  ClearOutlined,
  DatabaseOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  LoadingOutlined,
  FileExcelOutlined,
  FileTextOutlined,
  DownloadOutlined,
  HistoryOutlined,
  EyeOutlined,
} from '@ant-design/icons';
import { ConnectionConfig, ConnectionGroupDetail, StatisticsQueryRequest, StatisticsQueryResult, StatisticsQueryStreamMessage, StatisticsQueryRecord, Result, PageResult } from '../types';
// @AI-Begin u5Rm2 20260918 Claude Code
import api, { API_BASE_URL } from '../utils/api';
// @AI-End u5Rm2 20260918 Claude Code
import SqlEditor from './SqlEditor';
import { formatDateTimeForDisplay } from '../utils/dateFormat';

const { Title, Paragraph, Text } = Typography;
const { Panel } = Collapse;

interface ConnectionResultData {
  connectionId: number;
  connectionName: string;
  status: 'SUCCESS' | 'FAILED' | 'IN_PROGRESS';
  errorMessage?: string;
  allRecords: Record<string, any>[];
  total: number;
  currentPage: number;
  pageSize: number;
  hasMore: boolean;
  executionTimeMs: number;
  columns: string[];
}

const StatisticsQuery: React.FC = () => {
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [groups, setGroups] = useState<ConnectionGroupDetail[]>([]);
  const [selectedConnectionIds, setSelectedConnectionIds] = useState<number[]>([]);
  const [sql, setSql] = useState<string>('');
  const [maxRows, setMaxRows] = useState<number | undefined>();
  const [isLoading, setIsLoading] = useState(false);
  const [connectionResults, setConnectionResults] = useState<Map<number, ConnectionResultData>>(new Map());
  const [allMergedRecords, setAllMergedRecords] = useState<Record<string, any>[]>([]);
  const [mergedColumns, setMergedColumns] = useState<string[]>([]);
  const [currentPage, setCurrentPage] = useState<number>(1);
  const [pageSizeForDisplay, setPageSizeForDisplay] = useState<number>(50);
  const eventSourceRef = useRef<EventSource | null>(null);
  const abortControllerRef = useRef<AbortController | null>(null);
  const [activeTab, setActiveTab] = useState<string>('merged'); // 'merged' | 'individual'
  const [exporting, setExporting] = useState<boolean>(false);
  const [exportType, setExportType] = useState<'excel' | 'insert' | null>(null);
  const [historyModalVisible, setHistoryModalVisible] = useState<boolean>(false);
  const [historyRecords, setHistoryRecords] = useState<StatisticsQueryRecord[]>([]);
  const [historyLoading, setHistoryLoading] = useState<boolean>(false);
  const [historyCurrent, setHistoryCurrent] = useState<number>(1);
  const [historyTotal, setHistoryTotal] = useState<number>(0);
  const [historyKeyword, setHistoryKeyword] = useState<string>('');
  const [selectedRecord, setSelectedRecord] = useState<StatisticsQueryRecord | null>(null);
  const [recordDetailModalVisible, setRecordDetailModalVisible] = useState<boolean>(false);

  // 加载连接列表和分组
  useEffect(() => {
    const loadData = async () => {
      try {
        const [connectionsRes, groupsRes] = await Promise.all([
          api.get('/connection'),
          api.get('/connection-group/details'),
        ]);
        // connectionsRes 和 groupsRes 是 Result 包装：{ code, message, data: [...] }
        const connectionsData = connectionsRes as any;
        const groupsData = groupsRes as any;
        // @AI-Begin d4P7q 20260512 @@Qoder
        // 排除 Redis / Kafka（统计 SQL 仅 JDBC）
        const filteredConnections = ((connectionsData?.data || []) as ConnectionConfig[]).filter(
          (conn) => conn.databaseType !== 'redis' && conn.databaseType !== 'kafka'
        );
        // @AI-End d4P7q 20260512 @@Qoder
        setConnections(filteredConnections);
        // groupsRes 是 Result 对象：{ code, message, data: [...] }，需取 .data 得到数组
        const groupsList = ((groupsRes as any)?.data || []) as ConnectionGroupDetail[];
        setGroups(groupsList);
      } catch (error: any) {
        message.error('加载数据失败: ' + (error.message || '未知错误'));
      }
    };
    loadData();
  }, []);

  // 当历史记录Modal打开或分页改变时，加载历史记录
  useEffect(() => {
    if (historyModalVisible) {
      loadHistoryRecords();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [historyModalVisible, historyCurrent, historyKeyword]);

  // 调试：监听合并记录的变化
  useEffect(() => {
    console.log('allMergedRecords状态变化:', {
      length: allMergedRecords.length,
      columns: mergedColumns.length,
      connectionResultsSize: connectionResults.size,
      isLoading,
    });
  }, [allMergedRecords, mergedColumns, connectionResults, isLoading]);

  // 按分组选择连接
  const handleSelectGroup = (group: ConnectionGroupDetail) => {
    const groupConnectionIds = group.connections?.map(c => c.id).filter((id): id is number => id !== undefined) || [];
    setSelectedConnectionIds(prev => {
      const newIds = [...prev];
      groupConnectionIds.forEach(id => {
        if (!newIds.includes(id)) {
          newIds.push(id);
        }
      });
      return newIds;
    });
  };

  // 执行查询
  const handleExecute = async () => {
    if (selectedConnectionIds.length === 0) {
      message.warning('请至少选择一个数据源');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL查询语句');
      return;
    }

    // 关闭之前的连接
    if (eventSourceRef.current) {
      eventSourceRef.current.close();
      eventSourceRef.current = null;
    }
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }

    // 重置状态
    setIsLoading(true);
    setConnectionResults(new Map());
    setAllMergedRecords([]);
    setMergedColumns([]);
    setCurrentPage(1);

    const request: StatisticsQueryRequest = {
      connectionIds: selectedConnectionIds,
      sql: sql.trim(),
      maxRows,
    };

    try {
      // 创建AbortController用于取消请求
      abortControllerRef.current = new AbortController();
      
      console.log('开始执行查询，请求参数:', request);
      
      // 使用fetch来处理SSE流
      const token = localStorage.getItem('token');
      // @AI-Begin d8Sk6 20260918 Claude Code
      const response = await fetch(`${API_BASE_URL}/statistics-query/stream`, {
      // @AI-End d8Sk6 20260918 Claude Code
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': token ? `Bearer ${token}` : '',
        },
        body: JSON.stringify(request),
        signal: abortControllerRef.current.signal,
      });

      console.log('收到响应，状态:', response.status);
      console.log('响应头:', {
        'Content-Type': response.headers.get('Content-Type'),
        'Cache-Control': response.headers.get('Cache-Control'),
        'Connection': response.headers.get('Connection'),
        'Transfer-Encoding': response.headers.get('Transfer-Encoding'),
      });

      if (!response.ok) {
        const errorText = await response.text();
        console.error('HTTP错误响应:', errorText);
        throw new Error(`HTTP error! status: ${response.status}, message: ${errorText}`);
      }

      const reader = response.body?.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      if (!reader) {
        throw new Error('无法读取响应流');
      }

      console.log('开始读取SSE流，reader:', reader);

          // 循环读取流数据
      try {
        let currentEvent = '';
        let currentData = '';
        let readCount = 0;
        
        while (true) {
          const { done, value } = await reader.read();
          readCount++;
          
          console.log(`读取第${readCount}次: done=${done}, hasValue=${value !== undefined}, value长度=${value ? value.length : 0}`);
          if (value) {
            const preview = decoder.decode(value, { stream: true }).substring(0, 200);
            console.log(`值预览:`, preview);
          }
          
          if (done) {
            console.log('流结束，当前buffer长度:', buffer.length, 'buffer内容:', buffer.substring(0, 500));
            console.log('当前currentData长度:', currentData.length, 'currentData内容:', currentData.substring(0, 200));
            
            if (readCount === 1 && buffer.length === 0 && currentData.length === 0) {
              console.error('⚠️ 警告：第一次读取就结束且没有任何数据！这可能表示：');
              console.error('1. 后端没有发送数据');
              console.error('2. 连接被立即关闭');
              console.error('3. 网络或代理问题');
              console.error('请检查后端日志是否显示"发送开始事件成功"');
            }
            
            // 流结束时，处理缓冲区中剩余的数据
            if (buffer.trim()) {
              const trimmedBuffer = buffer.trim();
              console.log('处理剩余buffer:', trimmedBuffer.substring(0, 200));
              // 处理剩余的buffer数据
              if (trimmedBuffer.startsWith('data: ')) {
                currentData = currentData ? (currentData + trimmedBuffer.substring(6)) : trimmedBuffer.substring(6);
              } else if (trimmedBuffer.startsWith('event: ')) {
                currentEvent = trimmedBuffer.substring(7);
              } else if (trimmedBuffer && currentData) {
                // 可能是data的延续
                currentData += trimmedBuffer;
              } else if (trimmedBuffer && !trimmedBuffer.startsWith('id: ') && !trimmedBuffer.startsWith('retry: ')) {
                // 可能是独立的data内容
                currentData = trimmedBuffer;
              }
            }
            
            // 处理最后一条消息（如果有）
            if (currentData && currentData.trim()) {
              try {
                const cleanData = currentData.trim();
                console.log('处理流结束时的最后数据（长度:', cleanData.length, '）:', cleanData.substring(0, 200) + (cleanData.length > 200 ? '...' : ''));
                const parsed = JSON.parse(cleanData);
                let message: StatisticsQueryStreamMessage;
                
                if (parsed.type) {
                  message = parsed as StatisticsQueryStreamMessage;
                } else if (parsed.result) {
                  message = {
                    type: 'result',
                    result: parsed.result,
                  } as StatisticsQueryStreamMessage;
                } else {
                  message = parsed as StatisticsQueryStreamMessage;
                }
                
                console.log('收到SSE消息（流结束）:', message.type);
                handleStreamMessage(message);
              } catch (e) {
                console.error('解析流结束时的数据失败:', e);
                console.error('原始数据（前500字符）:', currentData.substring(0, 500));
              }
            } else {
              console.warn('流结束时没有currentData需要处理');
            }
            
            setIsLoading(false);
            console.log('SSE流读取完成，总共读取', readCount, '次');
            break;
          }

          // 确保value存在
          if (!value) {
            console.warn('收到done=false但value为undefined，继续等待...');
            continue;
          }

          const decodedChunk = decoder.decode(value, { stream: true });
          console.log(`解码数据块（长度: ${decodedChunk.length}）:`, decodedChunk.substring(0, 300) + (decodedChunk.length > 300 ? '...' : ''));
          
          buffer += decodedChunk;
          console.log(`当前buffer总长度: ${buffer.length}, buffer内容（前500字符）:`, buffer.substring(0, 500));
          
          // 按行分割，但要保留最后一个不完整的行在buffer中
          const lines = buffer.split('\n');
          buffer = lines.pop() || ''; // 保留最后一行（可能不完整）到buffer
          console.log(`分割后: ${lines.length}行，剩余buffer长度: ${buffer.length}`);

          for (let i = 0; i < lines.length; i++) {
            const line = lines[i];
            const trimmedLine = line.trim();
            
            // 调试：记录每行的处理
            if (i < 5 || trimmedLine.startsWith('data:') || trimmedLine.startsWith('event:')) {
              console.log(`处理第${i}行（总${lines.length}行）:`, trimmedLine.substring(0, 100), 'currentData长度:', currentData.length);
            }
            
            // 空行表示一个完整的SSE消息结束
            if (!trimmedLine) {
              if (currentData) {
                try {
                  // 清理数据，移除可能的控制字符
                  const cleanData = currentData.trim();
                  if (!cleanData) {
                    console.log('跳过空的currentData');
                    currentEvent = '';
                    currentData = '';
                    continue;
                  }
                  
                  console.log('解析SSE数据（长度:', cleanData.length, '）:', cleanData.substring(0, 200) + (cleanData.length > 200 ? '...' : ''));
                  let message: StatisticsQueryStreamMessage;
                  
                  // 尝试解析JSON
                  const parsed = JSON.parse(cleanData);
                  console.log('JSON解析成功:', parsed);
                  
                  // 如果解析后的对象已经有type字段，直接使用
                  if (parsed.type) {
                    message = parsed as StatisticsQueryStreamMessage;
                  } 
                  // 如果只有result字段，说明可能是直接发送的result对象，需要包装
                  else if (parsed.result) {
                    message = {
                      type: 'result',
                      result: parsed.result,
                    } as StatisticsQueryStreamMessage;
                  }
                  // 如果都没有，尝试按默认格式处理
                  else {
                    message = parsed as StatisticsQueryStreamMessage;
                  }
                  
                  console.log('收到SSE消息:', message.type, message.result ? `connectionId=${message.result.connectionId}, records=${message.result.records?.length || 0}` : '');
                  handleStreamMessage(message);
                } catch (e) {
                  console.error('解析SSE消息失败:', e);
                  console.error('原始数据长度:', currentData.length);
                  console.error('原始数据（前500字符）:', currentData.substring(0, 500));
                  console.error('原始数据（完整，前1000字符）:', currentData.substring(0, 1000));
                }
              } else {
                console.log('遇到空行但currentData为空，跳过');
              }
              // 重置状态
              currentEvent = '';
              currentData = '';
              continue;
            }

            // 处理SSE协议字段
            if (trimmedLine.startsWith('event:')) {
              // 如果遇到新的事件，先处理之前累积的data（如果有）
              if (currentData) {
                try {
                  const cleanData = currentData.trim();
                  if (cleanData) {
                    console.log('遇到新event，先处理之前的data（长度:', cleanData.length, '）');
                    const parsed = JSON.parse(cleanData);
                    let message: StatisticsQueryStreamMessage;
                    if (parsed.type) {
                      message = parsed as StatisticsQueryStreamMessage;
                    } else if (parsed.result) {
                      message = { type: 'result', result: parsed.result } as StatisticsQueryStreamMessage;
                    } else {
                      message = parsed as StatisticsQueryStreamMessage;
                    }
                    console.log('收到SSE消息（新event前）:', message.type);
                    handleStreamMessage(message);
                  }
                } catch (e) {
                  console.error('处理新event前的data失败:', e);
                }
                currentData = '';
              }
              // 移除 'event:' 或 'event: ' 前缀
              currentEvent = trimmedLine.substring(trimmedLine.indexOf(':') + 1).trim();
              console.log('设置event:', currentEvent);
            } else if (trimmedLine.startsWith('data:')) {
              // 移除 'data:' 或 'data: ' 前缀
              const colonIndex = trimmedLine.indexOf(':');
              const dataContent = trimmedLine.substring(colonIndex + 1).trim();
              // 如果是第一次遇到data，直接设置；否则拼接（处理多行data，SSE规范中多行data直接拼接，不需要换行符）
              if (currentData) {
                currentData += dataContent;
              } else {
                currentData = dataContent;
              }
              console.log('累积data，当前长度:', currentData.length, '内容预览:', currentData.substring(0, 100));
            } else if (trimmedLine.startsWith('id:')) {
              // 忽略id字段
            } else if (trimmedLine.startsWith('retry:')) {
              // 忽略retry字段
            } else if (trimmedLine && currentData) {
              // 可能是多行数据的后续行（没有 'data: ' 前缀），按SSE规范直接拼接
              currentData += trimmedLine;
              console.log('累积data（无前缀行），当前长度:', currentData.length);
            } else if (trimmedLine) {
              // 既不是已知的SSE字段，也没有currentData，可能是格式错误
              console.warn('遇到未知行且没有currentData:', trimmedLine.substring(0, 100));
            }
          }
        }
      } catch (error: any) {
        if (error.name === 'AbortError') {
          setIsLoading(false);
        } else {
          console.error('读取流数据错误:', error);
          throw error;
        }
      }
    } catch (error: any) {
      if (error.name === 'AbortError') {
        message.info('查询已取消');
      } else {
        message.error('执行查询失败: ' + (error.message || '未知错误'));
      }
      setIsLoading(false);
    }
  };

  // 处理SSE流消息
  const handleStreamMessage = useCallback((msg: StatisticsQueryStreamMessage) => {
    console.log('处理SSE消息:', {
      type: msg.type,
      hasResult: !!msg.result,
      resultConnectionId: msg.result?.connectionId,
      resultStatus: msg.result?.status,
      recordsCount: msg.result?.records?.length || 0,
    });
    
    if (msg.type === 'start') {
      message.info(`开始查询 ${msg.connectionCount} 个数据源...`);
    } else if (msg.type === 'result' && msg.result) {
      const result = msg.result;
      console.log('收到查询结果详情:', {
        connectionId: result.connectionId,
        connectionName: result.connectionName,
        status: result.status,
        recordsCount: result.records?.length || 0,
        total: result.total,
        currentPage: result.currentPage,
      });
      
      setConnectionResults(prev => {
        const newMap = new Map(prev);
        const existing = newMap.get(result.connectionId) || {
          connectionId: result.connectionId,
          connectionName: result.connectionName,
          status: 'IN_PROGRESS',
          allRecords: [],
          total: 0,
          currentPage: 0,
          pageSize: result.pageSize || 1000,
          hasMore: false,
          executionTimeMs: 0,
          columns: [],
        };

        // 更新状态
        existing.status = result.status;
        if (result.errorMessage) {
          existing.errorMessage = result.errorMessage;
        }

        // 合并记录（添加数据源标识列）
        if (result.records && result.records.length > 0) {
          const recordsWithSource = result.records.map(record => ({
            ...record,
            _dataSource: result.connectionName,
            _dataSourceId: result.connectionId,
          }));
          
          existing.allRecords = [...existing.allRecords, ...recordsWithSource];

          // 提取列名（从第一条记录获取）
          if (existing.columns.length === 0 && recordsWithSource.length > 0) {
            existing.columns = Object.keys(recordsWithSource[0]).filter(k => !k.startsWith('_'));
          }
        }

        existing.total = result.total || existing.total;
        existing.currentPage = result.currentPage || existing.currentPage;
        existing.hasMore = result.hasMore || false;
        existing.executionTimeMs = result.executionTimeMs || existing.executionTimeMs;

        newMap.set(result.connectionId, existing);
        
        // 更新合并后的数据
        const allRecords: Record<string, any>[] = [];
        const columnSet = new Set<string>();
        newMap.forEach((data) => {
          data.allRecords.forEach(record => {
            allRecords.push(record);
            Object.keys(record).forEach(key => {
              if (!key.startsWith('_')) {
                columnSet.add(key);
              }
            });
          });
        });
        
        console.log('更新合并数据:', {
          totalRecords: allRecords.length,
          columns: Array.from(columnSet).length,
          columnNames: Array.from(columnSet),
          connectionCount: newMap.size,
          connectionDetails: Array.from(newMap.entries()).map(([id, data]) => ({
            id,
            name: data.connectionName,
            records: data.allRecords.length,
            status: data.status,
          })),
        });
        
        // 更新合并后的数据和列（确保状态更新）
        setAllMergedRecords(allRecords);
        setMergedColumns(Array.from(columnSet).sort());
        
        console.log('状态更新完成，allMergedRecords长度:', allRecords.length, 'mergedColumns长度:', columnSet.size);
        
        return newMap;
      });
    } else if (msg.type === 'complete') {
      message.success('所有数据源查询完成');
      setIsLoading(false);
    } else if (msg.type === 'error') {
      message.error('查询出错: ' + (msg.message || '未知错误'));
      setIsLoading(false);
    }
  }, []);


  // 停止查询
  const handleStop = () => {
    if (eventSourceRef.current) {
      eventSourceRef.current.close();
      eventSourceRef.current = null;
    }
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    setIsLoading(false);
    message.info('查询已停止');
  };

  // 清空结果
  const handleClear = () => {
    setConnectionResults(new Map());
    setAllMergedRecords([]);
    setMergedColumns([]);
    setCurrentPage(1);
    message.info('结果已清空');
  };

  // 导出Excel
  const handleExportExcel = async () => {
    if (selectedConnectionIds.length === 0) {
      message.warning('请至少选择一个数据源');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL查询语句');
      return;
    }

    setExporting(true);
    setExportType('excel');

    try {
      const request: StatisticsQueryRequest = {
        connectionIds: selectedConnectionIds,
        sql: sql.trim(),
        maxRows,
      };

      const token = localStorage.getItem('token');
      // @AI-Begin f2Tv9 20260918 Claude Code
      const response = await fetch(`${API_BASE_URL}/statistics-query/export/excel`, {
      // @AI-End f2Tv9 20260918 Claude Code
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': token ? `Bearer ${token}` : '',
        },
        body: JSON.stringify(request),
      });

      if (!response.ok) {
        const errorText = await response.text();
        throw new Error(`导出失败: ${errorText}`);
      }

      // 获取文件名
      const contentDisposition = response.headers.get('Content-Disposition');
      let filename = 'statistics_query_export.xlsx';
      if (contentDisposition) {
        const matches = /filename[^;=\n]*=((['"]).*?\2|[^;\n]*)/.exec(contentDisposition);
        if (matches != null && matches[1]) {
          filename = matches[1].replace(/['"]/g, '');
        }
      }

      // 下载文件
      const blob = await response.blob();
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      window.URL.revokeObjectURL(url);
      document.body.removeChild(a);

      message.success('Excel导出成功');
    } catch (error: any) {
      message.error('导出Excel失败: ' + (error.message || '未知错误'));
    } finally {
      setExporting(false);
      setExportType(null);
    }
  };

  // 导出INSERT SQL
  const handleExportInsertSql = () => {
    if (selectedConnectionIds.length === 0) {
      message.warning('请至少选择一个数据源');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL查询语句');
      return;
    }

    // 使用Modal输入表名
    let tableName = 'export_table';

    Modal.confirm({
      title: '导出INSERT SQL',
      content: (
        <div>
          <p style={{ marginBottom: 8 }}>请输入表名：</p>
          <Input
            defaultValue={tableName}
            onChange={(e) => {
              tableName = e.target.value || 'export_table';
            }}
            placeholder="export_table"
          />
        </div>
      ),
      okText: '确定',
      cancelText: '取消',
      onOk: async () => {
        setExporting(true);
        setExportType('insert');

        try {
          const request: StatisticsQueryRequest = {
            connectionIds: selectedConnectionIds,
            sql: sql.trim(),
            maxRows,
          };

          const token = localStorage.getItem('token');
          const response = await fetch(
            // @AI-Begin g4Wx5 20260918 Claude Code
            `${API_BASE_URL}/statistics-query/export/insert-sql?tableName=${encodeURIComponent(tableName)}`,
            // @AI-End g4Wx5 20260918 Claude Code
            {
              method: 'POST',
              headers: {
                'Content-Type': 'application/json',
                'Authorization': token ? `Bearer ${token}` : '',
              },
              body: JSON.stringify(request),
            }
          );

          if (!response.ok) {
            const errorText = await response.text();
            throw new Error(`导出失败: ${errorText}`);
          }

          // 获取文件名
          const contentDisposition = response.headers.get('Content-Disposition');
          let filename = 'statistics_query_export.sql';
          if (contentDisposition) {
            const matches = /filename[^;=\n]*=((['"]).*?\2|[^;\n]*)/.exec(contentDisposition);
            if (matches != null && matches[1]) {
              filename = matches[1].replace(/['"]/g, '');
            }
          }

          // 下载文件
          const blob = await response.blob();
          const url = window.URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = filename;
          document.body.appendChild(a);
          a.click();
          window.URL.revokeObjectURL(url);
          document.body.removeChild(a);

          message.success('INSERT SQL导出成功');
        } catch (error: any) {
          message.error('导出INSERT SQL失败: ' + (error.message || '未知错误'));
        } finally {
          setExporting(false);
          setExportType(null);
        }
      },
    });
  };

  // 加载历史记录
  const loadHistoryRecords = async () => {
    setHistoryLoading(true);
    try {
      const params: any = {
        current: historyCurrent,
        size: 10,
      };
      if (historyKeyword) {
        params.keyword = historyKeyword;
      }
      console.log('加载历史记录，参数:', params);
      const response = await api.get('/statistics-query/records', { params }) as any;
      console.log('历史记录API响应:', response);

      // api拦截器已经返回response.data，这里response就是Result对象
      // Result格式: { code, message, data: PageResult{ records, total, current, size } }
      const pageResult = (response as any)?.data;
      console.log('解析后的PageResult:', pageResult);

      if (pageResult) {
        setHistoryRecords(pageResult.records || []);
        setHistoryTotal(pageResult.total || 0);
        console.log('设置历史记录:', {
          recordsCount: pageResult.records?.length || 0,
          total: pageResult.total || 0,
        });
      } else {
        console.warn('PageResult为空，response:', response);
        setHistoryRecords([]);
        setHistoryTotal(0);
      }
    } catch (error: any) {
      console.error('加载历史记录失败:', error);
      message.error('加载历史记录失败: ' + (error.message || '未知错误'));
      setHistoryRecords([]);
      setHistoryTotal(0);
    } finally {
      setHistoryLoading(false);
    }
  };

  // 查看历史记录详情
  const handleViewRecord = async (id: number) => {
    try {
      const response = await api.get(`/statistics-query/records/${id}`) as any;
      // api拦截器已经返回response.data，这里response就是Result对象
      // Result格式: { code, message, data: StatisticsQueryRecordDTO }
      setSelectedRecord((response as any)?.data);
      setRecordDetailModalVisible(true);
    } catch (error: any) {
      message.error('获取记录详情失败: ' + (error.message || '未知错误'));
    }
  };

  // 从历史记录重新执行查询
  const handleRerunFromHistory = (record: StatisticsQueryRecord) => {
    setSelectedConnectionIds(record.connectionIds || []);
    setSql(record.sql);
    if (record.maxRows) {
      setMaxRows(record.maxRows);
    }
    setHistoryModalVisible(false);
    message.info('已加载历史查询参数，请点击"执行查询"按钮');
  };

  // 分页数据（动态渲染，避免一次性渲染太多）
  const paginatedMergedRecords = useMemo(() => {
    const start = (currentPage - 1) * pageSizeForDisplay;
    const end = start + pageSizeForDisplay;
    return allMergedRecords.slice(start, end);
  }, [allMergedRecords, currentPage, pageSizeForDisplay]);

  // 合并结果表格列
  const mergedTableColumns = useMemo(() => {
    const columns: any[] = [
      {
        title: '数据源',
        key: '_dataSource',
        dataIndex: '_dataSource',
        width: 150,
        fixed: 'left',
        render: (text: string) => <Tag color="blue">{text || '未知'}</Tag>,
      },
    ];

    mergedColumns.forEach(col => {
      columns.push({
        title: col,
        key: col,
        dataIndex: col,
        ellipsis: true,
        render: (value: any) => {
          if (value === null || value === undefined) {
            return <Text type="secondary">NULL</Text>;
          }
          const formattedDate = formatDateTimeForDisplay(value);
          if (formattedDate !== null) {
            return formattedDate;
          }
          if (typeof value === 'object') {
            return JSON.stringify(value);
          }
          return String(value);
        },
      });
    });

    console.log('生成的表格列:', columns.length, '列，数据列:', mergedColumns.length);
    return columns;
  }, [mergedColumns]);

  // 连接结果状态统计
  const connectionStatusSummary = useMemo(() => {
    const summary = {
      total: connectionResults.size,
      success: 0,
      failed: 0,
      inProgress: 0,
    };
    connectionResults.forEach(data => {
      if (data.status === 'SUCCESS') summary.success++;
      else if (data.status === 'FAILED') summary.failed++;
      else summary.inProgress++;
    });
    return summary;
  }, [connectionResults]);

  return (
    <div style={{ padding: '24px' }}>
      <Title level={2}>统计查询</Title>
      <Paragraph>
        支持同时查询多个数据源，结果流式返回并自动合并显示。支持动态参数替换和分页查询。
      </Paragraph>

      <Card style={{ marginBottom: 16 }}>
        <Space direction="vertical" style={{ width: '100%' }} size="large">
          {/* 数据源选择 */}
          <div>
            <Text strong>选择数据源：</Text>
            <div style={{ marginTop: 8 }}>
              <Space wrap>
                {groups.map(group => (
                  <Button
                    key={group.id}
                    size="small"
                    icon={<DatabaseOutlined />}
                    onClick={() => handleSelectGroup(group)}
                  >
                    {group.name} ({group.connections?.length || 0})
                  </Button>
                ))}
              </Space>
            </div>
            <div style={{ marginTop: 8 }}>
              <Select
                mode="multiple"
                placeholder="选择连接"
                style={{ width: '100%' }}
                value={selectedConnectionIds}
                onChange={setSelectedConnectionIds}
                showSearch
                filterOption={(input, option) => {
                  const conn = connections.find(c => c.id === option?.value);
                  if (!conn) return false;
                  const searchText = input.toLowerCase();
                  return (
                    conn.name?.toLowerCase().includes(searchText) ||
                    conn.databaseType?.toLowerCase().includes(searchText) ||
                    conn.host?.toLowerCase().includes(searchText) ||
                    conn.database?.toLowerCase().includes(searchText) ||
                    false
                  );
                }}
                options={connections.map(conn => ({
                  label: `${conn.name} (${conn.databaseType})`,
                  value: conn.id,
                }))}
              />
            </div>
            <Text type="secondary" style={{ fontSize: 12 }}>
              已选择 {selectedConnectionIds.length} 个数据源
            </Text>
          </div>

          {/* SQL编辑器 */}
          <div>
            <Text strong>SQL查询语句（支持动态参数 ${`{paramName}`}）：</Text>
            <div style={{ marginTop: 8 }}>
              <SqlEditor
                value={sql}
                onChange={setSql}
                height="200px"
              />
            </div>
          </div>

          {/* 查询参数 */}
          <Space>
            <div>
              <Text strong>最大返回行数（可选）：</Text>
              <InputNumber
                min={0}
                value={maxRows}
                onChange={(val) => setMaxRows(val || undefined)}
                placeholder="无限制"
                style={{ width: 150, marginLeft: 8 }}
              />
            </div>
          </Space>

          {/* 操作按钮 */}
          <Space>
            <Button
              type="primary"
              icon={<PlayCircleOutlined />}
              onClick={handleExecute}
              loading={isLoading}
              disabled={selectedConnectionIds.length === 0 || !sql.trim()}
            >
              执行查询
            </Button>
            <Button
              icon={<StopOutlined />}
              onClick={handleStop}
              disabled={!isLoading}
            >
              停止查询
            </Button>
            <Button
              icon={<ClearOutlined />}
              onClick={handleClear}
              disabled={allMergedRecords.length === 0}
            >
              清空结果
            </Button>
            <Button
              icon={<FileExcelOutlined />}
              onClick={handleExportExcel}
              loading={exporting && exportType === 'excel'}
              disabled={selectedConnectionIds.length === 0 || !sql.trim() || isLoading}
            >
              导出Excel
            </Button>
            <Button
              icon={<FileTextOutlined />}
              onClick={handleExportInsertSql}
              loading={exporting && exportType === 'insert'}
              disabled={selectedConnectionIds.length === 0 || !sql.trim() || isLoading}
            >
              导出INSERT SQL
            </Button>
            <Button
              icon={<HistoryOutlined />}
              onClick={() => {
                setHistoryModalVisible(true);
                setHistoryCurrent(1);
                setHistoryKeyword('');
              }}
            >
              查看历史记录
            </Button>
          </Space>

          {/* 查询状态摘要 */}
          {connectionResults.size > 0 && (
            <Alert
              message={
                <Space>
                  <Text>查询状态：</Text>
                  <Tag color="processing">进行中: {connectionStatusSummary.inProgress}</Tag>
                  <Tag color="success">成功: {connectionStatusSummary.success}</Tag>
                  <Tag color="error">失败: {connectionStatusSummary.failed}</Tag>
                  <Text type="secondary">总计: {connectionStatusSummary.total}</Text>
                </Space>
              }
              type="info"
            />
          )}
        </Space>
      </Card>

      {/* 结果显示 */}
      {(connectionResults.size > 0 || isLoading) ? (
        <Card>
          <Tabs
            activeKey={activeTab}
            onChange={setActiveTab}
            items={[
              {
                key: 'merged',
                label: `合并结果 (${allMergedRecords.length})`,
                children: (
                  <div>
                    {allMergedRecords.length > 0 || (connectionResults.size > 0 && isLoading) ? (
                      <Table
                        columns={mergedTableColumns}
                        dataSource={paginatedMergedRecords}
                        rowKey={(record, index) => {
                          const key = `${record._dataSourceId || 'unknown'}_${record._dataSource || 'unknown'}_${index}`;
                          return key;
                        }}
                        scroll={{ x: 'max-content', y: 600 }}
                        pagination={{
                          current: currentPage,
                          pageSize: pageSizeForDisplay,
                          total: allMergedRecords.length,
                          showSizeChanger: true,
                          showTotal: (total) => `共 ${total} 条记录${isLoading ? '（加载中...）' : ''}`,
                          onChange: (page, size) => {
                            setCurrentPage(page);
                            setPageSizeForDisplay(size);
                          },
                        }}
                        loading={isLoading && allMergedRecords.length === 0}
                      />
                    ) : (
                      <Empty 
                        description={
                          isLoading 
                            ? "正在加载数据..." 
                            : connectionResults.size > 0
                            ? "暂无数据，等待数据返回..."
                            : "暂无数据，请执行查询"
                        } 
                        image={Empty.PRESENTED_IMAGE_SIMPLE}
                      />
                    )}
                  </div>
                ),
              },
              {
                key: 'individual',
                label: '分数据源结果',
                children: (
                  <Collapse>
                    {Array.from(connectionResults.entries()).map(([connectionId, data]) => (
                      <Panel
                        key={connectionId}
                        header={
                          <Space>
                            {data.status === 'SUCCESS' && <CheckCircleOutlined style={{ color: '#52c41a' }} />}
                            {data.status === 'FAILED' && <CloseCircleOutlined style={{ color: '#ff4d4f' }} />}
                            {data.status === 'IN_PROGRESS' && <LoadingOutlined />}
                            <Text strong>{data.connectionName}</Text>
                            <Tag color={data.status === 'SUCCESS' ? 'success' : data.status === 'FAILED' ? 'error' : 'processing'}>
                              {data.status === 'SUCCESS' ? '成功' : data.status === 'FAILED' ? '失败' : '进行中'}
                            </Tag>
                            <Text type="secondary">
                              共 {data.total} 条，已加载 {data.allRecords.length} 条
                            </Text>
                            {data.executionTimeMs > 0 && (
                              <Text type="secondary">({(data.executionTimeMs / 1000).toFixed(2)}s)</Text>
                            )}
                          </Space>
                        }
                      >
                        {data.errorMessage && (
                          <Alert
                            message="错误信息"
                            description={data.errorMessage}
                            type="error"
                            style={{ marginBottom: 16 }}
                          />
                        )}
                        <Table
                          columns={[
                            ...data.columns.map(col => ({
                              title: col,
                              key: col,
                              dataIndex: col,
                              ellipsis: true,
                            })),
                          ]}
                          dataSource={data.allRecords}
                          rowKey={(record, index) => `${connectionId}_${index}`}
                          scroll={{ x: 'max-content', y: 400 }}
                          pagination={{
                            pageSize: 50,
                            showSizeChanger: true,
                            showTotal: (total) => `共 ${total} 条记录`,
                          }}
                        />
                      </Panel>
                    ))}
                  </Collapse>
                ),
              },
            ]}
          />
        </Card>
      ) : (
        <Card>
          <Empty description="暂无查询结果" />
        </Card>
      )}

      {/* 历史记录Modal */}
      <Modal
        title="统计查询历史记录"
        open={historyModalVisible}
        onCancel={() => setHistoryModalVisible(false)}
        footer={null}
        width={1000}
      >
        <Space direction="vertical" style={{ width: '100%' }} size="middle">
          <Input.Search
            placeholder="搜索SQL、连接名称等"
            allowClear
            value={historyKeyword}
            onChange={(e) => setHistoryKeyword(e.target.value)}
            onSearch={() => {
              setHistoryCurrent(1);
              loadHistoryRecords();
            }}
            style={{ width: 300 }}
            enterButton
          />
          <Table
            columns={[
              {
                title: 'SQL',
                dataIndex: 'sql',
                key: 'sql',
                ellipsis: true,
                width: 300,
                render: (text: string) => (
                  <Text ellipsis={{ tooltip: text }} style={{ fontFamily: 'monospace' }}>
                    {text}
                  </Text>
                ),
              },
              {
                title: '数据源',
                dataIndex: 'connectionNames',
                key: 'connectionNames',
                width: 200,
                render: (names: string[]) => (
                  <Space wrap>
                    {names?.slice(0, 2).map((name, idx) => (
                      <Tag key={idx} color="blue">{name}</Tag>
                    ))}
                    {names && names.length > 2 && <Tag>+{names.length - 2}</Tag>}
                  </Space>
                ),
              },
              {
                title: '状态',
                dataIndex: 'executionStatus',
                key: 'executionStatus',
                width: 100,
                render: (status: string) => (
                  <Tag color={status === 'SUCCESS' ? 'success' : 'error'}>
                    {status === 'SUCCESS' ? '成功' : '失败'}
                  </Tag>
                ),
              },
              {
                title: '总记录数',
                dataIndex: 'totalRecords',
                key: 'totalRecords',
                width: 100,
                render: (count: number) => count?.toLocaleString() || 0,
              },
              {
                title: '耗时',
                dataIndex: 'executionTimeMs',
                key: 'executionTimeMs',
                width: 120,
                render: (ms: number) => ms ? `${(ms / 1000).toFixed(2)}s` : '-',
              },
              {
                title: '创建时间',
                dataIndex: 'createTime',
                key: 'createTime',
                width: 180,
        render: (time: string) => {
          if (!time) return '-';
          const formatted = formatDateTimeForDisplay(time);
          return formatted || time;
        },
              },
              {
                title: '操作',
                key: 'action',
                width: 150,
                fixed: 'right',
                render: (_: any, record: StatisticsQueryRecord) => (
                  <Space>
                    <Button
                      type="link"
                      size="small"
                      icon={<EyeOutlined />}
                      onClick={() => handleViewRecord(record.id)}
                    >
                      详情
                    </Button>
                    <Button
                      type="link"
                      size="small"
                      onClick={() => handleRerunFromHistory(record)}
                    >
                      重新执行
                    </Button>
                  </Space>
                ),
              },
            ]}
            dataSource={historyRecords}
            rowKey={(record) => `record-${record.id}`}
            loading={historyLoading}
            pagination={{
              current: historyCurrent,
              pageSize: 10,
              total: historyTotal,
              showSizeChanger: false,
              showTotal: (total) => `共 ${total} 条`,
              onChange: (page) => {
                setHistoryCurrent(page);
              },
            }}
            scroll={{ x: 1000 }}
            locale={{
              emptyText: historyLoading ? '加载中...' : '暂无历史记录',
            }}
          />
        </Space>
      </Modal>

      {/* 记录详情Modal */}
      <Modal
        title="查询记录详情"
        open={recordDetailModalVisible}
        onCancel={() => setRecordDetailModalVisible(false)}
        footer={[
          <Button key="rerun" type="primary" onClick={() => {
            if (selectedRecord) {
              handleRerunFromHistory(selectedRecord);
              setRecordDetailModalVisible(false);
            }
          }}>
            重新执行
          </Button>,
          <Button key="close" onClick={() => setRecordDetailModalVisible(false)}>
            关闭
          </Button>,
        ]}
        width={800}
      >
        {selectedRecord && (
          <Space direction="vertical" style={{ width: '100%' }} size="middle">
            <div>
              <Text strong>SQL语句：</Text>
              <Input.TextArea
                value={selectedRecord.sql}
                readOnly
                rows={8}
                style={{ fontFamily: 'monospace', marginTop: 8 }}
              />
            </div>
            <div>
              <Text strong>数据源：</Text>
              <div style={{ marginTop: 8 }}>
                <Space wrap>
                  {selectedRecord.connectionNames?.map((name, idx) => (
                    <Tag key={idx} color="blue">{name}</Tag>
                  ))}
                </Space>
              </div>
            </div>
            <Space>
              <div>
                <Text strong>状态：</Text>
                <Tag color={selectedRecord.executionStatus === 'SUCCESS' ? 'success' : 'error'} style={{ marginLeft: 8 }}>
                  {selectedRecord.executionStatus === 'SUCCESS' ? '成功' : '失败'}
                </Tag>
              </div>
              <div>
                <Text strong>总记录数：</Text>
                <Text style={{ marginLeft: 8 }}>{selectedRecord.totalRecords?.toLocaleString() || 0}</Text>
              </div>
              <div>
                <Text strong>执行时间：</Text>
                <Text style={{ marginLeft: 8 }}>
                  {selectedRecord.executionTimeMs ? `${(selectedRecord.executionTimeMs / 1000).toFixed(2)}s` : '-'}
                </Text>
              </div>
            </Space>
            {selectedRecord.errorMessage && (
              <Alert
                message="错误信息"
                description={selectedRecord.errorMessage}
                type="error"
                showIcon
              />
            )}
            {selectedRecord.resultSummary && (
              <div>
                <Text strong>结果摘要：</Text>
                <pre style={{ 
                  background: '#f5f5f5', 
                  padding: 12, 
                  borderRadius: 4, 
                  marginTop: 8,
                  maxHeight: 300,
                  overflow: 'auto'
                }}>
                  {JSON.stringify(selectedRecord.resultSummary, null, 2)}
                </pre>
              </div>
            )}
          </Space>
        )}
      </Modal>
    </div>
  );
};

export default StatisticsQuery;

