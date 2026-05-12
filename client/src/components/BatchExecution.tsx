import React, { useState, useEffect, useRef, useMemo, useCallback } from 'react';
import {
  Card,
  Upload,
  Button,
  Table,
  Select,
  Space,
  Progress,
  message,
  Modal,
  Input,
  Tag,
  Descriptions,
  Popconfirm,
  Tabs,
  Typography,
  Divider,
  List,
  Row,
  Col,
  Empty,
  Checkbox,
  Collapse,
  Switch,
} from 'antd';
import {
  UploadOutlined,
  PlayCircleOutlined,
  StopOutlined,
  ReloadOutlined,
  DeleteOutlined,
  ArrowUpOutlined,
  ArrowDownOutlined,
  LinkOutlined,
  SearchOutlined,
  EyeOutlined,
  MenuOutlined,
} from '@ant-design/icons';
import type { UploadProps } from 'antd/es/upload';
import api from '../utils/api';
import axios from 'axios';
import { ConnectionConfig, ConnectionGroupDetail } from '../types';
import { splitSqlScript } from '../utils/sqlSplitter';

const { TextArea } = Input;
const { Text } = Typography;

interface ScriptFile {
  fileId: string;
  fileName: string;
  content: string;
  order: number;
  connectionIds: number[];
  sqlCount?: number; // 解析出的SQL语句数量
  uploadTime?: number; // 上传和解析耗时（毫秒）
}

interface ScriptExecutionResult {
  fileId: string;
  fileName: string;
  scriptIndex: number;
  sql: string;
  status: string;
  executionTime?: number;
  errorMessage?: string;
  affectedRows?: number;
  connectionId?: number;
  connectionName?: string;
}

interface BatchExecutionResponse {
  taskId: string;
  status: string;
  totalScripts: number;
  executedScripts: number;
  successScripts: number;
  failedScripts: number;
  progress: number;
  results: ScriptExecutionResult[];
  errorMessage?: string;
}

interface BatchExecutionRecord {
  id: number;
  taskId: string;
  status: string;
  totalScripts: number;
  executedScripts: number;
  successScripts: number;
  failedScripts: number;
  progress: number;
  errorMessage?: string;
  results?: ScriptExecutionResult[];
  createTime: string;
  completeTime?: string;
  connectionIds?: number[];
}

interface ParseProgressData {
  fileId?: string;
  fileName?: string;
  fileSize?: number;
  status: 'PARSING' | 'COMPLETED' | 'FAILED';
  progress: number;
  totalSegments?: number;
  completedSegments?: number;
  sqlCount?: number;
  parseTime?: number;
  errorMessage?: string;
}

const BATCH_EXEC_STORAGE_KEY = 'batch_exec_current_task';

// 执行详情弹窗子组件
interface BatchExecutionDetailModalProps {
  record: BatchExecutionRecord;
  resultColumns: any[];
}

const BatchExecutionDetailModal: React.FC<BatchExecutionDetailModalProps> = ({ record, resultColumns }) => {
  const [detailStatusFilter, setDetailStatusFilter] = useState<string | undefined>(undefined);
  const [detailFileFilter, setDetailFileFilter] = useState<string | undefined>(undefined);
  const [detailSqlSearch, setDetailSqlSearch] = useState<string>('');

  const results = record.results || [];

  // 获取所有文件名用于筛选
  const fileNameOptions = useMemo(() => {
    const names = Array.from(new Set(results.map(r => r.fileName)));
    return names.map(name => ({ label: name, value: name }));
  }, [results]);

  // 筛选后的结果
  const filteredResults = useMemo(() => {
    let filtered = results;
    if (detailStatusFilter) {
      filtered = filtered.filter(r => r.status === detailStatusFilter);
    }
    if (detailFileFilter) {
      filtered = filtered.filter(r => r.fileName === detailFileFilter);
    }
    if (detailSqlSearch.trim()) {
      const searchLower = detailSqlSearch.toLowerCase();
      filtered = filtered.filter(r => r.sql?.toLowerCase().includes(searchLower));
    }
    return filtered;
  }, [results, detailStatusFilter, detailFileFilter, detailSqlSearch]);

  return (
    <div style={{ maxHeight: '70vh', overflowY: 'auto' }}>
      <Descriptions column={2} bordered size="small">
        <Descriptions.Item label="任务ID">{record.taskId}</Descriptions.Item>
        <Descriptions.Item label="状态">
          <Tag color={record.status === 'COMPLETED' ? 'success' : record.status === 'FAILED' ? 'error' : 'processing'}>
            {record.status}
          </Tag>
        </Descriptions.Item>
        <Descriptions.Item label="总脚本数">{record.totalScripts}</Descriptions.Item>
        <Descriptions.Item label="已执行">{record.executedScripts}</Descriptions.Item>
        <Descriptions.Item label="成功">{record.successScripts}</Descriptions.Item>
        <Descriptions.Item label="失败">{record.failedScripts}</Descriptions.Item>
        <Descriptions.Item label="创建时间">
          {record.createTime ? new Date(record.createTime).toLocaleString('zh-CN') : '-'}
        </Descriptions.Item>
        <Descriptions.Item label="完成时间">
          {record.completeTime ? new Date(record.completeTime).toLocaleString('zh-CN') : '-'}
        </Descriptions.Item>
      </Descriptions>
      {record.errorMessage && (
        <>
          <Divider />
          <Typography.Text type="danger">错误信息：{record.errorMessage}</Typography.Text>
        </>
      )}
      {results.length > 0 && (
        <>
          <Divider />
          <div style={{ marginBottom: 12, display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
            <span style={{ fontWeight: 500 }}>筛选：</span>
            <Select
              placeholder="按状态筛选"
              allowClear
              style={{ width: 140 }}
              value={detailStatusFilter}
              onChange={setDetailStatusFilter}
              options={[
                { label: '待执行', value: 'PENDING' },
                { label: '执行中', value: 'RUNNING' },
                { label: '成功', value: 'SUCCESS' },
                { label: '失败', value: 'FAILED' },
                { label: '已取消', value: 'CANCELLED' },
                { label: '已执行被回滚', value: 'EXECUTED_ROLLED_BACK' },
              ]}
            />
            <Select
              placeholder="按文件名筛选"
              allowClear
              style={{ width: 180 }}
              value={detailFileFilter}
              onChange={setDetailFileFilter}
              options={fileNameOptions}
              showSearch
              filterOption={(input, option) =>
                (option?.label as string)?.toLowerCase().includes(input.toLowerCase())
              }
            />
            <Input
              placeholder="搜索SQL内容"
              allowClear
              style={{ width: 200 }}
              value={detailSqlSearch}
              onChange={e => setDetailSqlSearch(e.target.value)}
              prefix={<SearchOutlined />}
            />
            <span style={{ color: '#999', fontSize: 12 }}>
              共 {filteredResults.length} 条 / 总 {results.length} 条
            </span>
          </div>
          <div style={{ overflowX: 'auto' }}>
            <Table
              dataSource={filteredResults}
              columns={resultColumns}
              rowKey={(r: ScriptExecutionResult) => `${r.fileId}-${r.scriptIndex}`}
              pagination={{ pageSize: 10, showSizeChanger: true, showQuickJumper: true, showTotal: total => `共 ${total} 条` }}
              size="small"
              scroll={{ x: 'max-content' }}
            />
          </div>
        </>
      )}
    </div>
  );
};

const BatchExecution: React.FC = () => {
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [scriptFiles, setScriptFiles] = useState<ScriptFile[]>([]);
  const [currentTaskId, setCurrentTaskId] = useState<string | null>(() =>
    localStorage.getItem(BATCH_EXEC_STORAGE_KEY)
  );
  // 支持多任务并行执行
  const [executionStatuses, setExecutionStatuses] = useState<Map<string, BatchExecutionResponse>>(new Map());
  const [activeTaskId, setActiveTaskId] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [editingScript, setEditingScript] = useState<{ fileId: string; scriptIndex: number; sql: string } | null>(null);
  const [editModalVisible, setEditModalVisible] = useState(false);
  const [uploadProgress, setUploadProgress] = useState<Map<string, { status: 'uploading' | 'parsing' | 'success' | 'error'; progress: number; fileName: string; message?: string }>>(new Map());
  const [uploadProgressModalVisible, setUploadProgressModalVisible] = useState(false);
  const [matchModalVisible, setMatchModalVisible] = useState(false);
  const [activeFileId, setActiveFileId] = useState<string | null>(null);
  const [editForm] = useState<{ sql: string }>({ sql: '' });
  const [viewContentModalVisible, setViewContentModalVisible] = useState(false);
  const [viewingFile, setViewingFile] = useState<ScriptFile | null>(null);
  const progressIntervalRef = useRef<NodeJS.Timeout | null>(null);
  const [connectionSearchText, setConnectionSearchText] = useState<string>('');
  const [connectionGroups, setConnectionGroups] = useState<ConnectionGroupDetail[]>([]);
  const [selectedGroupFilter, setSelectedGroupFilter] = useState<number | undefined>(undefined);
  const [selectedFileIds, setSelectedFileIds] = useState<string[]>([]); // 多选SQL文件
  const activeFile = activeFileId ? (scriptFiles.find(file => file.fileId === activeFileId) || null) : null;
  
  // 历史记录相关状态
  const [historyRecords, setHistoryRecords] = useState<BatchExecutionRecord[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [historyPagination, setHistoryPagination] = useState({ current: 1, pageSize: 10, total: 0 });
  const [historySearchKeyword, setHistorySearchKeyword] = useState<string>('');
  const [historyStatusFilter, setHistoryStatusFilter] = useState<string | undefined>(undefined);
  const [selectedRecordIds, setSelectedRecordIds] = useState<number[]>([]);
  const [draggedRowIndex, setDraggedRowIndex] = useState<number | null>(null);
  const [dragOverIndex, setDragOverIndex] = useState<number | null>(null);
  
  // 执行进度筛选相关状态
  const [progressStatusFilter, setProgressStatusFilter] = useState<string | undefined>(undefined);
  const [progressFileFilter, setProgressFileFilter] = useState<string | undefined>(undefined);
  const [progressSqlSearch, setProgressSqlSearch] = useState<string>('');
  const [activeTabKey, setActiveTabKey] = useState<string>('working');

  // 新增任务弹窗
  const [createTaskModalVisible, setCreateTaskModalVisible] = useState(false);

  // 上传时是否解析SQL，默认开启
  const [parseSqlOnUpload, setParseSqlOnUpload] = useState<boolean>(true);
  
  // 并发执行线程数（仅在不解析SQL模式下有效）
  const [threadCount, setThreadCount] = useState<number>(1);
  
  // 执行出错时等待用户决策的弹窗（仅开关关闭的边解析边执行模式）
  const [errorDecisionModalVisible, setErrorDecisionModalVisible] = useState(false);
  const [pendingErrorDecision, setPendingErrorDecision] = useState<{
    fileName?: string;
    scriptIndex?: number;
    sql?: string;
    errorMessage?: string;
  } | null>(null);
  const errorDecisionSubmittingRef = useRef(false);

  // 加载连接列表
  useEffect(() => {
    const loadConnections = async () => {
      try {
        const result = await api.get('/connection');
        // @AI-Begin k5J9m 20260512 @@Qoder
        // 排除 Redis / Kafka（批量 SQL 仅支持 JDBC 库）
        const filteredConnections = (result.data || []).filter(
          (conn: ConnectionConfig) => conn.databaseType !== 'redis' && conn.databaseType !== 'kafka'
        );
        // @AI-End k5J9m 20260512 @@Qoder
        setConnections(filteredConnections);
      } catch (error: any) {
        message.error('加载连接列表失败: ' + (error.message || '未知错误'));
      }
    };
    loadConnections();
  }, []);

  // 加载分组列表（用于自动匹配）
  useEffect(() => {
    const loadGroups = async () => {
      try {
        const result = await api.get('/connection-group/details');
        setConnectionGroups(result.data || []);
      } catch (error: any) {
        // 分组加载失败不影响主功能，静默处理
        console.warn('加载分组列表失败:', error);
      }
    };
    // 组件加载时立即加载分组列表，用于自动匹配
    loadGroups();
  }, []);

  // 浏览器关闭后重新打开：从 localStorage 恢复 taskId，拉取服务端进度并显示（任务在服务端继续执行）
  useEffect(() => {
    const taskId = currentTaskId || localStorage.getItem(BATCH_EXEC_STORAGE_KEY);
    if (!taskId || executionStatuses.size > 0) return;
    const restore = async () => {
      try {
        const result: any = await api.get(`/batch-execution/progress/${taskId}`);
        const data = result?.data || result;
        if (data && data.taskId) {
          setCurrentTaskId(data.taskId);
          setActiveTaskId(data.taskId);
          setExecutionStatuses(new Map([[data.taskId, data]]));
          const terminal = ['COMPLETED', 'FAILED', 'CANCELLED'];
          if (data.status && terminal.includes(data.status)) {
            localStorage.removeItem(BATCH_EXEC_STORAGE_KEY);
            setTimeout(() => {
              setCurrentTaskId(null);
              setActiveTaskId(null);
              setExecutionStatuses(new Map());
            }, 1500);
          } else {
            // 任务仍在运行（RUNNING/AWAITING_DECISION），切换到执行进度 Tab
            setActiveTabKey('progress');
          }
        } else {
          localStorage.removeItem(BATCH_EXEC_STORAGE_KEY);
          setCurrentTaskId(null);
        }
      } catch {
        localStorage.removeItem(BATCH_EXEC_STORAGE_KEY);
        setCurrentTaskId(null);
      }
    };
    restore();
  }, []);

  // 轮询执行进度（支持多任务并行）
  useEffect(() => {
    // 找出所有运行中的任务
    const runningTasks = Array.from(executionStatuses.entries()).filter(
      ([, status]) => status.status === 'RUNNING' || status.status === 'AWAITING_DECISION'
    );

    if (runningTasks.length === 0) {
      if (progressIntervalRef.current) {
        clearInterval(progressIntervalRef.current);
        progressIntervalRef.current = null;
      }
      return;
    }

    // 设置轮询
    progressIntervalRef.current = setInterval(async () => {
      try {
        // 批量获取所有任务进度
        for (const [taskId] of runningTasks) {
          const result = await api.get(`/batch-execution/progress/${taskId}`);
          const data = result.data || result;
          if (data && data.taskId) {
            setExecutionStatuses(prev => {
              const newMap = new Map(prev);
              newMap.set(taskId, data);
              return newMap;
            });

            // 检查是否有待用户决策的错误
            if (data.status === 'AWAITING_DECISION' && data.pendingErrorDecision && !errorDecisionSubmittingRef.current) {
              setPendingErrorDecision(data.pendingErrorDecision);
              setErrorDecisionModalVisible(true);
            }

            // 检查任务是否完成
            const terminal = ['COMPLETED', 'FAILED', 'CANCELLED'];
            if (terminal.includes(data.status)) {
              localStorage.removeItem(BATCH_EXEC_STORAGE_KEY);
              if (data.status === 'COMPLETED') {
                message.success(`任务 ${taskId.substring(0, 8)}... 执行完成`);
              } else if (data.status === 'FAILED') {
                message.error(`任务 ${taskId.substring(0, 8)}... 执行失败`);
              } else if (data.status === 'CANCELLED') {
                message.warning(`任务 ${taskId.substring(0, 8)}... 已取消`);
              }
            }
          }
        }
      } catch (error: any) {
        console.error('获取执行进度失败:', error);
      }
    }, 1000);

    return () => {
      if (progressIntervalRef.current) {
        clearInterval(progressIntervalRef.current);
        progressIntervalRef.current = null;
      }
    };
  }, [executionStatuses]);

  // 计算当前活动任务的状态（优先显示activeTaskId对应的任务，如果没有则显示第一个运行中的任务）
  const executionStatus = useMemo(() => {
    if (!activeTaskId) {
      // 如果没有选中的任务，优先显示运行中的任务
      const running = Array.from(executionStatuses.entries()).find(
        ([, status]) => status.status === 'RUNNING' || status.status === 'AWAITING_DECISION'
      );
      if (running) {
        return running[1];
      }
      // 否则显示第一个任务
      const first = Array.from(executionStatuses.values())[0];
      return first || null;
    }
    return executionStatuses.get(activeTaskId) || null;
  }, [executionStatuses, activeTaskId]);

  useEffect(() => {
    if (!matchModalVisible) {
      if (activeFileId !== null) {
        setActiveFileId(null);
      }
      return;
    }
    
    if (scriptFiles.length === 0) {
      if (activeFileId !== null) {
        setActiveFileId(null);
      }
      return;
    }
    
    const exists = activeFileId && scriptFiles.some(file => file.fileId === activeFileId);
    if (!activeFileId || !exists) {
      setActiveFileId(scriptFiles[0].fileId);
    }
  }, [matchModalVisible, scriptFiles, activeFileId]);

  // 从文件名中提取执行顺序（第一个+或空格后的第一个数字）
  const extractOrder = (fileName: string): number => {
    if (!fileName || typeof fileName !== 'string') {
      return 0;
    }
    // 去掉文件扩展名，获取文件名（不含路径）
    const nameWithoutExt = fileName.replace(/\.[^/.]+$/, '').split(/[/\\]/).pop() || '';
    
    if (!nameWithoutExt) {
      return 0;
    }
    
    // 提取第一个+或空格后的第一个数字
    // 例如：省本级+21+升级类... -> 21
    // 例如：framework_0117 +33+升级类... -> 33
    const parts = nameWithoutExt.split(/[+\s]+/);
    if (parts.length >= 2) {
      const orderStr = parts[1].trim();
      const orderNum = parseInt(orderStr, 10);
      if (!isNaN(orderNum) && orderNum > 0) {
        return orderNum;
      }
    }
    
    // 如果没有找到数字，返回0
    return 0;
  };

  // 重新计算所有文件的执行顺序
  // 根据文件名中的顺序值排序，然后重新分配连续的顺序（1, 2, 3, ...）
  const recalculateOrders = (files: ScriptFile[]): ScriptFile[] => {
    if (files.length === 0) {
      return files;
    }

    // 创建文件副本，包含原始顺序值（使用临时类型）
    type FileWithOriginalOrder = ScriptFile & { originalOrder: number };
    const filesWithOriginalOrder: FileWithOriginalOrder[] = files.map(file => ({
      ...file,
      originalOrder: extractOrder(file.fileName) || 0,
    }));

    // 按原始顺序值排序（0值的文件排在最后）
    filesWithOriginalOrder.sort((a, b) => {
      // 如果原始顺序为0，排在最后
      if (a.originalOrder === 0 && b.originalOrder === 0) {
        return 0; // 保持原有顺序
      }
      if (a.originalOrder === 0) return 1;
      if (b.originalOrder === 0) return -1;
      // 按原始顺序值升序排序
      return a.originalOrder - b.originalOrder;
    });

    // 重新分配连续的顺序（从1开始）
    return filesWithOriginalOrder.map((file, index) => {
      const { originalOrder, ...fileWithoutOrder } = file;
      return {
        ...fileWithoutOrder,
        order: index + 1,
      };
    });
  };

  // 根据文件名自动匹配数据源
  const autoMatchDataSource = (fileName: string): number[] => {
    if (!fileName || typeof fileName !== 'string') {
      return [];
    }
    // 去掉文件扩展名，获取文件名（不含路径）
    const nameWithoutExt = fileName.replace(/\.[^/.]+$/, '').split(/[/\\]/).pop() || '';
    
    if (!nameWithoutExt) {
      return [];
    }
    
    // 提取文件名开头部分（第一个 + 或空格之前的部分）作为匹配关键字
    // 例如：省本级+21+升级类... -> 省本级
    // 例如：framework_0117 +33+升级类... -> framework_0117
    const matchKey = nameWithoutExt.split(/[+\s]/)[0].trim();
    
    if (!matchKey) {
      return [];
    }
    
    // 先检查是否是分组名称（精确匹配）
    const matchedGroup = connectionGroups.find(group => group.name === matchKey);
    if (matchedGroup && matchedGroup.connections) {
      // 匹配到分组，返回该分组下的所有数据源ID
      const groupConnectionIds = matchedGroup.connections
        .map(conn => conn.id)
        .filter((id): id is number => id !== undefined);
      if (groupConnectionIds.length > 0) {
        message.success(`已自动匹配分组"${matchKey}"下的 ${groupConnectionIds.length} 个数据源`);
        return groupConnectionIds;
      }
    }
    
    // 再检查是否是数据源名称（精确匹配）
    const matchedConnection = connections.find(conn => conn.name === matchKey);
    if (matchedConnection && matchedConnection.id !== undefined) {
      // 匹配到数据源
      message.success(`已自动匹配数据源"${matchKey}"`);
      return [matchedConnection.id];
    }
    
    // 都匹配不上，返回空数组
    return [];
  };

  // 普通上传（小文件）
  const uploadFileNormally = async (
    formData: FormData,
    fileKey: string,
    updateProgress: (percent: number) => void,
    token: string | null
  ) => {
    const result = await axios.post('/api/batch-execution/upload', formData, {
      headers: {
        'Content-Type': 'multipart/form-data',
        ...(token ? { 'Authorization': `Bearer ${token}` } : {}),
      },
      onUploadProgress: (progressEvent: any) => {
        if (progressEvent.total) {
          const percent = Math.round((progressEvent.loaded * 50) / progressEvent.total);
          updateProgress(percent);
        }
      },
    });
    return result.data;
  };

  // 轮询解析进度
  const pollParseProgress = async (
    fileIdOrUploadId: string,
    fileKey: string,
    onComplete: (fileData: any) => void,
    onError: (error: any) => void
  ) => {
    const maxAttempts = 600; // 最多轮询600次（5分钟）
    let attempts = 0;
    const pollInterval = 500; // 每500ms轮询一次，更频繁地获取进度
    let isCompleted = false;
    
    const poll = async (): Promise<void> => {
      if (isCompleted) {
        return;
      }
      
      try {
        const result: any = await api.get(`/batch-execution/parse-progress/${fileIdOrUploadId}`);
        
        // api拦截器已经返回了response.data
        // 检查响应格式：可能是 { code: 200, data: {...} } 或直接是进度数据
        let progressData: ParseProgressData | null = null;
        if (result) {
          if ((result as any).code === 200 && (result as any).data) {
            progressData = (result as any).data as ParseProgressData;
          } else if ((result as any).status) {
            // 直接是进度数据
            progressData = result as ParseProgressData;
          } else if ((result as any).data && (result as any).data.status) {
            progressData = (result as any).data as ParseProgressData;
          }
        }
        
        if (attempts === 0 || attempts % 10 === 0) {
          console.log(`轮询进度 (第${attempts + 1}次)，fileIdOrUploadId:`, fileIdOrUploadId, '进度数据:', progressData);
        }
        
        if (!progressData || !progressData.status) {
          attempts++;
          if (attempts >= maxAttempts) {
            if (!isCompleted) {
              isCompleted = true;
              console.error('解析超时：无法获取解析进度');
              onError(new Error('解析超时：无法获取解析进度'));
            }
            return;
          }
          setTimeout(poll, pollInterval);
          return;
        }
        
        // 更新进度（确保progressData不为null）
        if (progressData) {
          // 保存到局部变量，确保闭包内类型推断正确
          const data = progressData;
          setUploadProgress(prev => {
            const newMap = new Map(prev);
            const current = newMap.get(fileKey);
            if (current) {
              const status = data.status === 'COMPLETED' ? 'success' :
                            data.status === 'FAILED' ? 'error' : 'parsing';
              
              let message = '正在解析SQL文件...';
              if (data.status === 'PARSING') {
                if (data.totalSegments && data.totalSegments > 0) {
                  message = `正在解析SQL文件（${data.completedSegments || 0}/${data.totalSegments} 段落）... ${data.progress || 0}%`;
                } else {
                  message = `正在解析SQL文件... ${data.progress || 0}%`;
                }
              } else if (data.status === 'COMPLETED') {
                message = `解析完成：共 ${data.sqlCount || 0} 条SQL语句`;
              } else if (data.status === 'FAILED') {
                message = `解析失败: ${data.errorMessage || '未知错误'}`;
              }
              
              newMap.set(fileKey, {
                ...current,
                status,
                progress: data.progress || 0,
                message,
              });
            }
            return newMap;
          });
        }
        
        // 如果解析完成或失败，停止轮询
        if (progressData.status === 'COMPLETED' || progressData.status === 'FAILED') {
          if (!isCompleted) {
            isCompleted = true;
            if (progressData.status === 'COMPLETED') {
              // 解析完成，返回进度数据（包含fileId等信息）
              onComplete(progressData);
            } else {
              onError(new Error(progressData.errorMessage || '解析失败'));
            }
          }
          return;
        }
        
        // 继续轮询
        attempts++;
        if (attempts >= maxAttempts) {
          if (!isCompleted) {
            isCompleted = true;
            onError(new Error('解析超时'));
          }
          return;
        }
        setTimeout(poll, pollInterval);
      } catch (error: any) {
        console.warn('轮询解析进度出错:', error);
        
        // 如果404或400，可能是进度信息不存在或已被清理
        if (error.response?.status === 404 || error.response?.status === 400) {
          // 可能是解析已完成但进度信息已被清理，或者文件ID不存在
          attempts++;
          if (attempts >= 10) {
            // 如果连续10次404，可能是进度信息不存在，直接完成
            if (!isCompleted) {
              isCompleted = true;
              console.warn('无法获取解析进度，可能解析已完成或进度信息不存在');
              // 假设解析已完成
              onComplete({ status: 'COMPLETED', progress: 100 });
            }
            return;
          }
        }
        
        attempts++;
        if (attempts >= maxAttempts) {
          if (!isCompleted) {
            isCompleted = true;
            onError(error);
          }
          return;
        }
        setTimeout(poll, pollInterval);
      }
    };
    
    // 开始轮询（立即开始，不延迟）
    poll();
  };

  // 分片上传（大文件）
  const uploadFileInChunks = async (
    file: File,
    chunkSize: number,
    fileKey: string,
    updateProgress: (percent: number) => void,
    token: string | null
  ) => {
    // 1. 初始化分片上传
    const initResponse = await axios.post('/api/batch-execution/chunk/init', null, {
      params: {
        fileName: file.name,
        fileSize: file.size,
        chunkSize: chunkSize,
      },
      headers: token ? { 'Authorization': `Bearer ${token}` } : {},
    });
    const initData = initResponse.data.data || initResponse.data;
    const uploadId = initData.uploadId;
    const totalChunks = initData.totalChunks;
    
    // 2. 上传所有分片（并行上传以提高速度）
    const chunkPromises: Promise<void>[] = [];
    const uploadProgressMap = new Map<number, number>();
    
    for (let chunkIndex = 0; chunkIndex < totalChunks; chunkIndex++) {
      const start = chunkIndex * chunkSize;
      const end = Math.min(start + chunkSize, file.size);
      const chunk = file.slice(start, end);
      
      const chunkFormData = new FormData();
      chunkFormData.append('uploadId', uploadId);
      chunkFormData.append('chunkIndex', chunkIndex.toString());
      chunkFormData.append('chunk', chunk);
      
      // 并行上传分片（最多同时上传3个分片，避免过多并发）
      const chunkPromise = axios.post('/api/batch-execution/chunk/upload', chunkFormData, {
        headers: {
          'Content-Type': 'multipart/form-data',
          ...(token ? { 'Authorization': `Bearer ${token}` } : {}),
        },
      }).then(() => {
        uploadProgressMap.set(chunkIndex, 1);
        
        // 实时更新进度
        const uploadedCount = uploadProgressMap.size;
        const uploadPercent = Math.round((uploadedCount * 50) / totalChunks);
        updateProgress(uploadPercent);
      });
      
      chunkPromises.push(chunkPromise);
      
      // 控制并发数：每3个分片为一组并行上传
      if (chunkPromises.length >= 3 || chunkIndex === totalChunks - 1) {
        await Promise.all(chunkPromises);
        chunkPromises.length = 0; // 清空数组
      }
    }
    
    // 确保所有分片都上传完成
    await Promise.all(chunkPromises);
    
    // 3. 完成上传并开始解析SQL（显示解析进度）
    setUploadProgress(prev => {
      const newMap = new Map(prev);
      const current = newMap.get(fileKey);
      if (current) {
        newMap.set(fileKey, {
          ...current,
          status: 'parsing',
          progress: 50,
          message: '正在解析SQL文件（多线程解析）...',
        });
      }
      return newMap;
    });
    
    try {
      const completeResponse = await axios.post('/api/batch-execution/chunk/complete', null, {
        params: { uploadId },
        headers: token ? { 'Authorization': `Bearer ${token}` } : {},
      });
      
      const responseData = completeResponse.data;
      const fileData = responseData?.data || responseData;
      
      if (!fileData || !fileData.fileId) {
        throw new Error('上传失败：未获取到文件ID');
      }
      
      const fileId = fileData.fileId;
      
      // 立即检查一次进度（可能已经解析完成）
      try {
        const immediateCheck = await api.get(`/batch-execution/parse-progress/${uploadId}`);
        const immediateProgress = immediateCheck?.data;
        if (immediateProgress) {
          if (immediateProgress.status === 'COMPLETED') {
            // 已经完成，更新进度
            setUploadProgress(prev => {
              const newMap = new Map(prev);
              const current = newMap.get(fileKey);
              if (current) {
                newMap.set(fileKey, {
                  ...current,
                  status: 'success',
                  progress: 100,
                  message: `解析完成：共 ${immediateProgress.sqlCount || 0} 条SQL语句`,
                });
              }
              return newMap;
            });
            if (immediateProgress.sqlCount !== undefined) {
              fileData.sqlCount = immediateProgress.sqlCount;
            }
          } else if (immediateProgress.status === 'PARSING') {
            // 还在解析中，开始轮询
            await new Promise<void>((resolve, reject) => {
              pollParseProgress(
                uploadId, // 使用uploadId查询进度
                fileKey,
                (progressData) => {
                  // 解析完成，更新fileData
                  if (progressData && progressData.sqlCount !== undefined) {
                    fileData.sqlCount = progressData.sqlCount;
                  }
                  resolve();
                },
                (error) => {
                  console.error('轮询解析进度失败:', error);
                  resolve();
                }
              );
            });
          }
        }
      } catch (error: any) {
        // 如果立即检查失败，开始轮询
        console.warn('立即检查进度失败，开始轮询:', error);
        try {
          await new Promise<void>((resolve, reject) => {
            pollParseProgress(
              uploadId,
              fileKey,
              (progressData) => {
                if (progressData && progressData.sqlCount !== undefined) {
                  fileData.sqlCount = progressData.sqlCount;
                }
                resolve();
              },
              (error) => {
                console.error('轮询解析进度失败:', error);
                resolve();
              }
            );
          });
        } catch (pollError) {
          console.error('等待解析进度失败:', pollError);
        }
      }
      
      return fileData;
    } catch (error) {
      throw error;
    }
  };

  // 文件上传处理（支持进度显示和分片上传）
  const handleUpload: UploadProps['customRequest'] = async (options) => {
    const { file, onSuccess, onError, onProgress } = options;
    const fileKey = `${(file as File).name}_${Date.now()}`;
    const token = localStorage.getItem('token');
    
    try {
      // 开始上传
      setUploadProgress(prev => {
        const newMap = new Map(prev);
        newMap.set(fileKey, {
          status: 'uploading',
          progress: 0,
          fileName: (file as File).name,
          message: '正在上传文件...',
        });
        return newMap;
      });
      setUploadProgressModalVisible(true);
      
      // 更新进度函数
      const updateProgress = (percent: number) => {
        // 使用函数式更新确保获取最新状态
        setUploadProgress(prev => {
          const newMap = new Map(prev);
          const current = newMap.get(fileKey);
          if (current) {
            newMap.set(fileKey, {
              ...current,
              progress: Math.min(percent, 50), // 上传阶段最多50%
            });
          }
          return newMap;
        });
        // 强制触发React重新渲染
        onProgress?.({ percent });
      };
      
      // 判断是否需要分片上传（文件大小超过 5MB 时使用分片上传）
      const CHUNK_SIZE = 1024 * 1024; // 1MB per chunk
      const CHUNK_UPLOAD_THRESHOLD = 5 * 1024 * 1024; // 5MB
      
      let result: any;
      
      if ((file as File).size > CHUNK_UPLOAD_THRESHOLD) {
        // 使用分片上传，uploadFileInChunks 返回的就是 fileData 对象
        result = await uploadFileInChunks(
          file as File,
          CHUNK_SIZE,
          fileKey,
          updateProgress,
          token
        );
      } else {
        // 使用普通上传
        const formData = new FormData();
        formData.append('file', file as File);
      
        // 执行上传
        console.log('开始上传文件，大小:', (file as File).size, 'bytes');
        const uploadResult = await axios.post('/api/batch-execution/upload', formData, {
          params: { parseSql: parseSqlOnUpload },
          headers: {
            'Content-Type': 'multipart/form-data',
            ...(token ? { 'Authorization': `Bearer ${token}` } : {}),
          },
          onUploadProgress: (progressEvent: any) => {
            if (progressEvent.total) {
              const percent = Math.round((progressEvent.loaded * 50) / progressEvent.total);
              console.log('上传进度:', percent + '%', '已上传:', progressEvent.loaded, '总大小:', progressEvent.total);
              updateProgress(percent);
            } else {
              console.log('上传进度事件（无总数）:', progressEvent);
            }
          },
          timeout: 300000, // 5分钟超时
        });
        console.log('上传完成，响应:', uploadResult);
      
        // 处理响应数据（axios返回的是完整的response对象）
        const responseData = uploadResult.data;
        const uploadFileData = responseData?.data || responseData;
        
        if (!uploadFileData || !uploadFileData.fileId) {
          throw new Error('上传失败：未获取到文件ID');
        }
        
        const fileId = uploadFileData.fileId;
        
        // 若未开启解析，直接标记完成
        if (!parseSqlOnUpload) {
          setUploadProgress(prev => {
            const newMap = new Map(prev);
            const current = newMap.get(fileKey);
            if (current) {
              newMap.set(fileKey, {
                ...current,
                status: 'success',
                progress: 100,
                message: '上传完成（未解析，执行时再解析）',
              });
            }
            return newMap;
          });
        } else {
          // 上传完成，切换到解析状态
          setUploadProgress(prev => {
            const newMap = new Map(prev);
            const current = newMap.get(fileKey);
            if (current) {
              newMap.set(fileKey, {
                ...current,
                status: 'parsing',
                progress: 50,
                message: '正在解析SQL文件...',
              });
            }
            return newMap;
          });
        }
        
        // 若未解析，跳过进度轮询
        if (!parseSqlOnUpload) {
          // 已在上方标记完成，直接进入后续处理
        } else {
          // 立即检查一次进度（小文件可能已经解析完成）
          try {
            console.log('开始检查解析进度，fileId:', fileId);
            const immediateCheck: any = await api.get(`/batch-execution/parse-progress/${fileId}`);
          
            // api拦截器已经返回了response.data，所以这里直接使用
            // 如果后端返回Result格式：{ code: 200, data: {...} }
            // 如果后端直接返回数据：{ status: '...', progress: ... }
            let immediateProgress: ParseProgressData | null = null;
            if (immediateCheck) {
              if (immediateCheck.code === 200 && immediateCheck.data) {
                immediateProgress = immediateCheck.data as ParseProgressData;
              } else if (immediateCheck.status) {
                // 直接是进度数据
                immediateProgress = immediateCheck as ParseProgressData;
              } else if (immediateCheck.data && immediateCheck.data.status) {
                immediateProgress = immediateCheck.data as ParseProgressData;
              }
            }
          
            console.log('立即检查进度结果:', immediateProgress, '完整响应:', immediateCheck);
          
            if (immediateProgress && immediateProgress.status) {
              if (immediateProgress.status === 'COMPLETED') {
                // 已经完成，更新进度并返回
                console.log('解析已完成，更新进度条');
                setUploadProgress(prev => {
                  const newMap = new Map(prev);
                  const current = newMap.get(fileKey);
                  if (current && immediateProgress) {
                    newMap.set(fileKey, {
                      ...current,
                      status: 'success',
                      progress: 100,
                      message: `解析完成：共 ${immediateProgress.sqlCount || 0} 条SQL语句`,
                    });
                  }
                  return newMap;
                });
                if (immediateProgress.sqlCount !== undefined) {
                  uploadFileData.sqlCount = immediateProgress.sqlCount;
                }
              } else if (immediateProgress.status === 'PARSING') {
                // 还在解析中，开始轮询
                console.log('解析进行中，开始轮询进度');
                await new Promise<void>((resolve, reject) => {
                  pollParseProgress(
                    fileId,
                    fileKey,
                    (progressData) => {
                      console.log('轮询完成，进度数据:', progressData);
                      // 更新fileData中的sqlCount等信息
                      if (progressData && progressData.sqlCount !== undefined) {
                        uploadFileData.sqlCount = progressData.sqlCount;
                      }
                      resolve();
                    },
                    (error) => {
                      console.error('轮询解析进度失败:', error);
                      // 即使轮询失败，也继续处理（可能解析已经完成）
                      resolve();
                    }
                  );
                });
              } else if (immediateProgress && immediateProgress.status === 'FAILED') {
                // 解析失败
                console.error('解析失败:', immediateProgress.errorMessage);
                setUploadProgress(prev => {
                  const newMap = new Map(prev);
                  const current = newMap.get(fileKey);
                  if (current && immediateProgress) {
                    newMap.set(fileKey, {
                      ...current,
                      status: 'error',
                      progress: 0,
                      message: `解析失败: ${immediateProgress.errorMessage || '未知错误'}`,
                    });
                  }
                  return newMap;
                });
              }
            } else {
              // 没有进度信息，开始轮询（可能进度信息还没创建）
              console.warn('未获取到进度信息，开始轮询');
              await new Promise<void>((resolve, reject) => {
                pollParseProgress(
                  fileId,
                  fileKey,
                  (progressData) => {
                    if (progressData && progressData.sqlCount !== undefined) {
                      uploadFileData.sqlCount = progressData.sqlCount;
                    }
                    resolve();
                  },
                  (error) => {
                    console.error('轮询解析进度失败:', error);
                    resolve();
                  }
                );
              });
            }
          } catch (error: any) {
            // 如果立即检查失败，开始轮询
            console.warn('立即检查进度失败，开始轮询:', error);
            console.warn('错误详情:', error.response?.data || error.message);
            try {
              await new Promise<void>((resolve, reject) => {
                pollParseProgress(
                  fileId,
                  fileKey,
                  (progressData) => {
                    if (progressData && progressData.sqlCount !== undefined) {
                      uploadFileData.sqlCount = progressData.sqlCount;
                    }
                    resolve();
                  },
                  (error) => {
                    console.error('轮询解析进度失败:', error);
                    resolve();
                  }
                );
              });
            } catch (pollError) {
              console.error('等待解析进度失败:', pollError);
            }
          }
        }
        
        // 普通上传时，将解析后的数据对象作为结果
        result = uploadFileData;
      }
      
      // 处理响应
      // - 普通上传：result 为 uploadFileData（包含 fileId 等字段）
      // - 分片上传：result 为 uploadFileInChunks 返回的 fileData 对象
      const fileData = result;
      
      // 检查必要字段
      if (!fileData || !fileData.fileId) {
        throw new Error('上传失败：响应数据格式错误');
      }
      
      if (!fileData.fileName) {
        console.warn('响应中缺少fileName，使用默认值');
        fileData.fileName = (file as File).name || 'unknown.sql';
      }
      
      // 上传和解析完成
      setUploadProgress(prev => {
        const newMap = new Map(prev);
        const current = newMap.get(fileKey);
        if (current) {
          let message = fileData.sqlCount != null
            ? `解析完成：共 ${fileData.sqlCount} 条SQL语句`
            : '上传完成（未解析，执行时再解析）';
          if (fileData.warning) {
            message = fileData.warning;
          }
          newMap.set(fileKey, {
            ...current,
            status: 'success',
            progress: 100,
            message,
          });
        }
        return newMap;
      });
      
      // 强制触发UI更新
      setTimeout(() => {
        setUploadProgress(prev => new Map(prev));
      }, 0);
      
      // 安全调用autoMatchDataSource
      const autoMatchedIds = fileData.fileName ? autoMatchDataSource(fileData.fileName) : [];
      
      setScriptFiles(prev => {
        const newFile: ScriptFile = {
          fileId: fileData.fileId,
          fileName: fileData.fileName,
          content: fileData.content || '', // 从服务器获取内容
          order: 0, // 临时设置为0，后续会重新计算
          connectionIds: autoMatchedIds,
          sqlCount: fileData.sqlCount,
          uploadTime: fileData.uploadTime,
        };
        
        // 添加新文件后，重新计算所有文件的顺序
        const updatedFiles = [...prev, newFile];
        return recalculateOrders(updatedFiles);
      });
      
      onSuccess?.(fileData);
      
      // 延迟关闭进度条，让用户看到完成信息
      setTimeout(() => {
        setUploadProgress(prev => {
          const newMap = new Map(prev);
          newMap.delete(fileKey);
          if (newMap.size === 0) {
            setUploadProgressModalVisible(false);
          }
          return newMap;
        });
        message.success(`文件上传成功：${fileData.fileName}${fileData.sqlCount != null ? `（${fileData.sqlCount} 条SQL）` : '（未解析）'}${fileData.warning ? ` - ${fileData.warning}` : ''}`);
      }, 1000);
    } catch (error: any) {
      // 上传失败
      setUploadProgress(prev => {
        const newMap = new Map(prev);
        const current = newMap.get(fileKey);
        if (current) {
          newMap.set(fileKey, {
            ...current,
            status: 'error',
            progress: 0,
            message: `上传失败: ${error.message || '未知错误'}`,
          });
        }
        return newMap;
      });
      
      onError?.(error);
      message.error('文件上传失败: ' + (error.message || '未知错误'));
      
      // 延迟移除失败的进度条
      setTimeout(() => {
        setUploadProgress(prev => {
          const newMap = new Map(prev);
          newMap.delete(fileKey);
          if (newMap.size === 0) {
            setUploadProgressModalVisible(false);
          }
          return newMap;
        });
      }, 3000);
    }
  };

  // 开始执行
  const handleStartExecution = async () => {
    if (scriptFiles.length === 0) {
      message.warning('请先上传SQL文件');
      return;
    }

    // 检查是否所有文件都分配了数据源
    const unassignedFiles = scriptFiles.filter(f => !f.connectionIds || f.connectionIds.length === 0);
    if (unassignedFiles.length > 0) {
      message.warning('请为所有文件分配数据源');
      return;
    }

    setLoading(true);
    try {
      const request = {
        scriptFiles: scriptFiles.map(file => ({
          fileId: file.fileId,
          fileName: file.fileName,
          content: file.content,
          order: file.order,
          connectionIds: file.connectionIds,
        })),
        connectionIds: Array.from(new Set(
          scriptFiles.flatMap(f => f.connectionIds || [])
        )),
        continueOnError: false,
        promptOnError: !parseSqlOnUpload, // 开关关闭时，出错提示用户选择是否继续
        threadCount: parseSqlOnUpload ? 1 : threadCount, // 仅在不解析SQL模式下启用并发
      };

      const result: any = await api.post('/batch-execution/start', request);
      
      // 检查响应格式 - 后端返回Result格式：{code, message, data}
      if (!result) {
        message.error('开始执行失败: 服务器未返回数据');
        return;
      }

      // 检查是否成功（code === 200）
      if (result.code !== 200) {
        message.error('开始执行失败: ' + (result.message || '未知错误'));
        return;
      }

      // 检查data是否存在
      if (!result.data) {
        message.error('开始执行失败: 服务器返回数据为空');
        return;
      }

      const taskId = result.data.taskId;
      if (!taskId) {
        message.error('开始执行失败: 未获取到任务ID');
        return;
      }

      setCurrentTaskId(taskId);
      setActiveTaskId(taskId);
      localStorage.setItem(BATCH_EXEC_STORAGE_KEY, taskId);
      setActiveTabKey('progress');

      // 添加到任务列表，支持多任务并行
      setExecutionStatuses(prev => {
        const newMap = new Map(prev);
        newMap.set(taskId, {
          taskId,
          status: 'RUNNING',
          totalScripts: 0,
          executedScripts: 0,
          successScripts: 0,
          failedScripts: 0,
          progress: 0,
          results: [],
        });
        return newMap;
      });

      // 立即获取一次状态
      try {
        const statusResult: any = await api.get(`/batch-execution/progress/${taskId}`);
        if (statusResult && statusResult.code === 200 && statusResult.data) {
          setExecutionStatuses(prev => {
            const newMap = new Map(prev);
            newMap.set(taskId, statusResult.data);
            return newMap;
          });
        }
      } catch (statusError: any) {
        console.warn('获取执行状态失败，将在轮询中获取', statusError);
      }

      // 创建执行进度后，清空脚本文件列表（用户可以继续上传新文件）
      setScriptFiles([]);

      message.success(`开始执行批量脚本 (任务ID: ${taskId.substring(0, 8)}...)`);

      // 立即刷新历史记录，让新任务出现在历史列表中
      loadHistoryRecords();
    } catch (error: any) {
      message.error('开始执行失败: ' + (error.message || '未知错误'));
    } finally {
      setLoading(false);
    }
  };

  // 中断执行
  const handleCancelExecution = async () => {
    if (!activeTaskId) return;

    try {
      await api.post(`/batch-execution/cancel/${activeTaskId}`);
      message.success('已发送中断请求');
    } catch (error: any) {
      message.error('中断执行失败: ' + (error.message || '未知错误'));
    }
  };

  // 执行出错时用户决策：继续或停止
  const handleErrorDecision = async (continueExec: boolean) => {
    if (!activeTaskId || errorDecisionSubmittingRef.current) return;
    errorDecisionSubmittingRef.current = true;
    setErrorDecisionModalVisible(false);
    setPendingErrorDecision(null);
    try {
      await api.post(`/batch-execution/error-decision/${activeTaskId}`, { continue: continueExec });
      message.info(continueExec ? '已继续执行' : '已停止执行');
    } catch (error: any) {
      message.error('操作失败: ' + (error.message || '未知错误'));
    } finally {
      errorDecisionSubmittingRef.current = false;
    }
  };

  // 编辑SQL
  const handleEditScript = (result: ScriptExecutionResult) => {
    setEditingScript({
      fileId: result.fileId,
      scriptIndex: result.scriptIndex,
      sql: result.sql,
    });
    editForm.sql = result.sql;
    setEditModalVisible(true);
  };

  // 保存编辑
  const handleSaveEdit = () => {
    if (!editingScript) return;

    // 更新脚本文件内容
    setScriptFiles(prev => prev.map(file => {
      if (file.fileId === editingScript.fileId) {
        // 这里需要解析并更新对应的SQL语句
        // 简化处理：直接替换整个内容
        return { ...file, content: editForm.sql };
      }
      return file;
    }));

    // 更新执行结果中的SQL
    if (executionStatus && activeTaskId) {
      setExecutionStatuses(prev => {
        const newMap = new Map(prev);
        const currentStatus = newMap.get(activeTaskId);
        if (currentStatus) {
          newMap.set(activeTaskId, {
            ...currentStatus,
            results: currentStatus.results.map(r => {
              if (r.fileId === editingScript.fileId && r.scriptIndex === editingScript.scriptIndex) {
                return { ...r, sql: editForm.sql };
              }
              return r;
            }),
          });
        }
        return newMap;
      });
    }

    setEditModalVisible(false);
    setEditingScript(null);
    message.success('SQL已更新');
  };

  // 重新执行（从失败点继续）
  const handleRetryExecution = async () => {
    if (!activeTaskId || !executionStatus) {
      message.warning('请先执行批量脚本');
      return;
    }

    // 收集所有失败的或已执行被回滚的脚本更新
    const scriptUpdates = executionStatus.results
      .filter(r => r.status === 'FAILED' || r.status === 'EXECUTED_ROLLED_BACK')
      .map(r => ({
        fileId: r.fileId,
        scriptIndex: r.scriptIndex,
        newSql: r.sql, // 使用更新后的SQL
      }));

    if (scriptUpdates.length === 0) {
      message.warning('没有需要重新执行的脚本');
      return;
    }

    try {
      const result: any = await api.post(`/batch-execution/retry/${currentTaskId}`, {
        scriptUpdates,
      });

      // 检查响应格式 - 后端返回Result格式：{code, message, data}
      if (!result) {
        message.error('重新执行失败: 服务器未返回数据');
        return;
      }

      // 检查是否成功（code === 200）
      if (result.code !== 200) {
        message.error('重新执行失败: ' + (result.message || '未知错误'));
        return;
      }

      // 检查data是否存在
      if (!result.data) {
        message.error('重新执行失败: 服务器返回数据为空');
        return;
      }

      const newTaskId = result.data.taskId;
      if (!newTaskId) {
        message.error('重新执行失败: 未获取到新的任务ID');
        return;
      }

      setCurrentTaskId(newTaskId);
      
      // 立即获取一次状态
      try {
        const statusResult: any = await api.get(`/batch-execution/progress/${newTaskId}`);
        if (statusResult && statusResult.code === 200 && statusResult.data) {
          setExecutionStatuses(prev => {
            const newMap = new Map(prev);
            newMap.set(newTaskId, statusResult.data);
            return newMap;
          });
        }
      } catch (statusError: any) {
        console.warn('获取执行状态失败，将在轮询中获取', statusError);
      }

      message.success('开始重新执行');
    } catch (error: any) {
      message.error('重新执行失败: ' + (error.message || '未知错误'));
    }
  };

  // 调整文件顺序
  const handleMoveFile = (index: number, direction: 'up' | 'down') => {
    const newFiles = [...scriptFiles];
    const targetIndex = direction === 'up' ? index - 1 : index + 1;
    
    if (targetIndex < 0 || targetIndex >= newFiles.length) {
      return;
    }

    [newFiles[index], newFiles[targetIndex]] = [newFiles[targetIndex], newFiles[index]];
    
    // 重新计算所有文件的顺序（基于文件名中的顺序值）
    const reorderedFiles = recalculateOrders(newFiles);
    setScriptFiles(reorderedFiles);
  };

  // 拖拽排序处理 - 使用useCallback优化性能
  const handleDragStart = useCallback((index: number) => {
    setDraggedRowIndex(index);
  }, []);

  // 使用ref存储防抖定时器
  const dragOverTimerRef = useRef<NodeJS.Timeout | null>(null);
  
  const handleDragOver = useCallback((e: React.DragEvent, index: number) => {
    e.preventDefault();
    e.stopPropagation();
    // 使用防抖，减少状态更新频率
    if (dragOverTimerRef.current) {
      clearTimeout(dragOverTimerRef.current);
    }
    dragOverTimerRef.current = setTimeout(() => {
      if (dragOverIndex !== index && draggedRowIndex !== null && draggedRowIndex !== index) {
        setDragOverIndex(index);
      }
    }, 10); // 10ms防抖，平衡性能和流畅度
  }, [dragOverIndex, draggedRowIndex]);

  const handleDragLeave = useCallback((e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    // 清除防抖定时器
    if (dragOverTimerRef.current) {
      clearTimeout(dragOverTimerRef.current);
      dragOverTimerRef.current = null;
    }
    // 延迟清除，避免频繁更新
    setTimeout(() => {
      setDragOverIndex(null);
    }, 100);
  }, []);

  const handleDrop = useCallback((e: React.DragEvent, dropIndex: number) => {
    e.preventDefault();
    e.stopPropagation();
    
    setDragOverIndex(null);
    
    if (draggedRowIndex === null || draggedRowIndex === dropIndex) {
      setDraggedRowIndex(null);
      return;
    }

    // 使用函数式更新，避免闭包问题
    setScriptFiles(prevFiles => {
      const newFiles = [...prevFiles];
      const draggedFile = newFiles[draggedRowIndex];
      
      // 移除被拖拽的元素
      newFiles.splice(draggedRowIndex, 1);
      
      // 计算新的插入位置（因为已经移除了一个元素）
      const insertIndex = draggedRowIndex < dropIndex ? dropIndex - 1 : dropIndex;
      
      // 在目标位置插入
      newFiles.splice(insertIndex, 0, draggedFile);
      
      // 重新计算所有文件的顺序（基于文件名中的顺序值）
      return recalculateOrders(newFiles);
    });
    
    setDraggedRowIndex(null);
  }, [draggedRowIndex]);

  const handleDragEnd = useCallback(() => {
    // 清除防抖定时器
    if (dragOverTimerRef.current) {
      clearTimeout(dragOverTimerRef.current);
      dragOverTimerRef.current = null;
    }
    setDraggedRowIndex(null);
    setDragOverIndex(null);
  }, []);

  // 删除文件
  const handleDeleteFile = (fileId: string) => {
    setScriptFiles(prev => {
      const filtered = prev.filter(f => f.fileId !== fileId);
      if (activeFileId === fileId) {
        setActiveFileId(filtered.length > 0 ? filtered[0].fileId : null);
      }
      // 删除文件后，重新计算所有文件的顺序
      return recalculateOrders(filtered);
    });
  };

  // 更新文件与数据源匹配关系
  const handleUpdateFileConnections = (fileId: string, connectionIds: number[]) => {
    const dedupedIds = Array.from(new Set(connectionIds));
    setScriptFiles(prev =>
      prev.map(file =>
        file.fileId === fileId ? { ...file, connectionIds: dedupedIds } : file
      )
    );
    message.success({ content: '匹配已更新', key: 'match-update', duration: 1.2 });
  };

  // 批量更新多个文件的数据源匹配关系
  const handleBatchUpdateFileConnections = (fileIds: string[], connectionIds: number[]) => {
    if (fileIds.length === 0) {
      message.warning('请先选择要匹配的SQL文件');
      return;
    }
    if (connectionIds.length === 0) {
      message.warning('请先选择数据源');
      return;
    }
    
    const dedupedIds = Array.from(new Set(connectionIds));
    setScriptFiles(prev =>
      prev.map(file =>
        fileIds.includes(file.fileId) ? { ...file, connectionIds: dedupedIds } : file
      )
    );
    message.success(`已为 ${fileIds.length} 个文件批量匹配 ${dedupedIds.length} 个数据源`);
    setSelectedFileIds([]);
  };

  const handleCloseMatchModal = () => {
    setMatchModalVisible(false);
    setActiveFileId(null);
    setConnectionSearchText('');
    setSelectedGroupFilter(undefined);
    setSelectedFileIds([]);
    // 返回新增任务页面
    setCreateTaskModalVisible(true);
  };

  // 获取连接所属的分组列表
  const getConnectionGroups = (connectionId: number): ConnectionGroupDetail[] => {
    return connectionGroups.filter(group => 
      group.connections?.some(conn => conn.id === connectionId)
    );
  };

  // 过滤连接列表（根据搜索文本和分组）
  const filteredConnections = useMemo(() => {
    let filtered = connections;

    // 按分组过滤
    if (selectedGroupFilter !== undefined) {
      const selectedGroup = connectionGroups.find(g => g.id === selectedGroupFilter);
      if (selectedGroup) {
        const groupConnectionIds = selectedGroup.connections?.map(c => c.id).filter((id): id is number => id !== undefined) || [];
        filtered = filtered.filter(conn => conn.id !== undefined && groupConnectionIds.includes(conn.id));
      }
    }

    // 按搜索文本过滤
    if (connectionSearchText.trim()) {
      const searchLower = connectionSearchText.toLowerCase();
      filtered = filtered.filter(conn => 
        conn.name.toLowerCase().includes(searchLower) ||
        conn.databaseType.toLowerCase().includes(searchLower) ||
        conn.host.toLowerCase().includes(searchLower) ||
        (conn.database && conn.database.toLowerCase().includes(searchLower))
      );
    }

    return filtered;
  }, [connections, connectionSearchText, selectedGroupFilter, connectionGroups]);

  // 处理连接选择
  const handleConnectionToggle = (connectionId: number, checked: boolean) => {
    if (!activeFile && selectedFileIds.length === 0) return;
    
    // 如果是批量模式，只更新当前活动文件的预览，不实际保存
    if (selectedFileIds.length > 0) {
      const currentIds = activeFile?.connectionIds || [];
      if (checked) {
        const newIds = [...currentIds, connectionId];
        // 只更新预览，不实际保存
        setActiveFileId(prev => {
          if (prev) {
            setScriptFiles(prevFiles =>
              prevFiles.map(file =>
                file.fileId === prev ? { ...file, connectionIds: newIds } : file
              )
            );
          }
          return prev;
        });
      } else {
        const newIds = currentIds.filter(id => id !== connectionId);
        setActiveFileId(prev => {
          if (prev) {
            setScriptFiles(prevFiles =>
              prevFiles.map(file =>
                file.fileId === prev ? { ...file, connectionIds: newIds } : file
              )
            );
          }
          return prev;
        });
      }
    } else {
      // 单个文件模式，直接更新
      if (!activeFile) return;
      const currentIds = activeFile.connectionIds || [];
      if (checked) {
        handleUpdateFileConnections(activeFile.fileId, [...currentIds, connectionId]);
      } else {
        handleUpdateFileConnections(activeFile.fileId, currentIds.filter(id => id !== connectionId));
      }
    }
  };

  // 全选/取消全选
  const handleSelectAll = (checked: boolean) => {
    if (!activeFile && selectedFileIds.length === 0) return;
    
    // 如果是批量模式，只更新当前活动文件的预览
    if (selectedFileIds.length > 0) {
      const currentIds = activeFile?.connectionIds || [];
      if (checked) {
        const allIds = filteredConnections.map(conn => conn.id).filter((id): id is number => id !== undefined);
        const combinedIds = [...currentIds, ...allIds];
        const newIds = Array.from(new Set(combinedIds));
        setActiveFileId(prev => {
          if (prev) {
            setScriptFiles(prevFiles =>
              prevFiles.map(file =>
                file.fileId === prev ? { ...file, connectionIds: newIds } : file
              )
            );
          }
          return prev;
        });
      } else {
        const filteredIds = filteredConnections.map(conn => conn.id).filter((id): id is number => id !== undefined);
        const newIds = currentIds.filter(id => !filteredIds.includes(id));
        setActiveFileId(prev => {
          if (prev) {
            setScriptFiles(prevFiles =>
              prevFiles.map(file =>
                file.fileId === prev ? { ...file, connectionIds: newIds } : file
              )
            );
          }
          return prev;
        });
      }
    } else {
      // 单个文件模式
      if (!activeFile) return;
      if (checked) {
        const allIds = filteredConnections.map(conn => conn.id).filter((id): id is number => id !== undefined);
        const currentIds = activeFile.connectionIds || [];
        const combinedIds = [...currentIds, ...allIds];
        const newIds = Array.from(new Set(combinedIds));
        handleUpdateFileConnections(activeFile.fileId, newIds);
      } else {
        const filteredIds = filteredConnections.map(conn => conn.id).filter((id): id is number => id !== undefined);
        const currentIds = activeFile.connectionIds || [];
        handleUpdateFileConnections(activeFile.fileId, currentIds.filter(id => !filteredIds.includes(id)));
      }
    }
  };

  // 连接列表表格列定义
  const connectionTableColumns = [
    {
      title: (
        <Checkbox
          indeterminate={
            !!(activeFile &&
            filteredConnections.length > 0 &&
            filteredConnections.some(conn => activeFile.connectionIds?.includes(conn.id!)) &&
            !filteredConnections.every(conn => activeFile.connectionIds?.includes(conn.id!)))
          }
          checked={
            !!(activeFile &&
            filteredConnections.length > 0 &&
            filteredConnections.every(conn => activeFile.connectionIds?.includes(conn.id!)))
          }
          onChange={(e) => handleSelectAll(e.target.checked)}
        >
          全选
        </Checkbox>
      ),
      key: 'checkbox',
      width: 80,
      render: (_: any, record: ConnectionConfig) => (
        <Checkbox
          checked={activeFile?.connectionIds?.includes(record.id!) || false}
          onChange={(e) => record.id && handleConnectionToggle(record.id, e.target.checked)}
        />
      ),
    },
    {
      title: '连接名称',
      dataIndex: 'name',
      key: 'name',
    },
    {
      title: '数据库类型',
      dataIndex: 'databaseType',
      key: 'databaseType',
      render: (type: string) => <Tag>{type}</Tag>,
    },
    {
      title: '分组',
      key: 'groups',
      width: 150,
      render: (_: any, record: ConnectionConfig) => {
        const groups = getConnectionGroups(record.id!);
        if (groups.length === 0) {
          return <Typography.Text type="secondary">未分组</Typography.Text>;
        }
        return (
          <Space wrap size={[4, 4]}>
            {groups.slice(0, 2).map(group => (
              <Tag key={group.id} color="blue">{group.name}</Tag>
            ))}
            {groups.length > 2 && (
              <Tag color="default">+{groups.length - 2}</Tag>
            )}
          </Space>
        );
      },
    },
    {
      title: '主机',
      dataIndex: 'host',
      key: 'host',
    },
    {
      title: '端口',
      dataIndex: 'port',
      key: 'port',
    },
    {
      title: '数据库',
      dataIndex: 'database',
      key: 'database',
      render: (text: string) => text || '-',
    },
  ];

  // 文件列表列定义
  const fileColumns = [
    {
      title: '顺序',
      key: 'order',
      width: 120,
      render: (_: any, record: ScriptFile, index: number) => (
        <Space>
          <span
            style={{
              cursor: 'move',
              color: '#1890ff',
              fontSize: '16px',
              display: 'inline-flex',
              alignItems: 'center',
              userSelect: 'none',
              touchAction: 'none',
            }}
            title="拖拽图标"
          >
            <MenuOutlined />
          </span>
          <span>{index + 1}</span>
          <Button
            type="text"
            size="small"
            icon={<ArrowUpOutlined />}
            disabled={index === 0}
            onClick={(e) => {
              e.stopPropagation();
              handleMoveFile(index, 'up');
            }}
            title="上移"
          />
          <Button
            type="text"
            size="small"
            icon={<ArrowDownOutlined />}
            disabled={index === scriptFiles.length - 1}
            onClick={(e) => {
              e.stopPropagation();
              handleMoveFile(index, 'down');
            }}
            title="下移"
          />
        </Space>
      ),
    },
    {
      title: '文件名',
      dataIndex: 'fileName',
      key: 'fileName',
      render: (text: string, record: ScriptFile) => (
        <Space>
          <span>{text}</span>
          {record.connectionIds && record.connectionIds.length > 0 && (
            <Tag color="blue">{record.connectionIds.length} 个数据源</Tag>
          )}
          {record.sqlCount !== undefined && (
            <Tag color="green">{record.sqlCount} 条SQL</Tag>
          )}
        </Space>
      ),
    },
    {
      title: 'SQL数量',
      key: 'sqlCount',
      width: 100,
      render: (_: any, record: ScriptFile) => (
        <Text>{record.sqlCount !== undefined ? record.sqlCount : '-'}</Text>
      ),
    },
    {
      title: '操作',
      key: 'action',
      width: 150,
      render: (_: any, record: ScriptFile) => (
        <Space>
          <Button
            type="link"
            size="small"
            icon={<EyeOutlined />}
            onClick={() => {
              setViewingFile(record);
              setViewContentModalVisible(true);
            }}
          >
            查看内容
          </Button>
          <Button
            type="link"
            danger
            size="small"
            icon={<DeleteOutlined />}
            onClick={() => handleDeleteFile(record.fileId)}
          >
            删除
          </Button>
        </Space>
      ),
    },
  ];

  // 执行结果列定义
  const resultColumns = [
    {
      title: '文件',
      dataIndex: 'fileName',
      key: 'fileName',
      width: 180,
      fixed: 'left' as const,
    },
    {
      title: '脚本索引',
      dataIndex: 'scriptIndex',
      key: 'scriptIndex',
      width: 100,
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 100,
      render: (status: string) => {
        const colorMap: Record<string, string> = {
          PENDING: 'default',
          RUNNING: 'processing',
          SUCCESS: 'success',
          FAILED: 'error',
          CANCELLED: 'warning',
          EXECUTED_ROLLED_BACK: 'warning',
        };
        const textMap: Record<string, string> = {
          PENDING: '待执行',
          RUNNING: '执行中',
          SUCCESS: '成功',
          FAILED: '失败',
          CANCELLED: '已取消',
          EXECUTED_ROLLED_BACK: '已执行被回滚',
        };
        return <Tag color={colorMap[status] || 'default'}>{textMap[status] || status}</Tag>;
      },
    },
    {
      title: '执行时间',
      dataIndex: 'executionTime',
      key: 'executionTime',
      width: 120,
      render: (time: number) => time ? `${time}ms` : '-',
    },
    {
      title: '影响行数',
      dataIndex: 'affectedRows',
      key: 'affectedRows',
      width: 100,
    },
    {
      title: 'SQL',
      dataIndex: 'sql',
      key: 'sql',
      width: 300,
      ellipsis: true,
      render: (sql: string) => (
        <Text ellipsis={{ tooltip: sql }} style={{ maxWidth: 280 }}>
          {sql}
        </Text>
      ),
    },
    {
      title: '错误信息',
      dataIndex: 'errorMessage',
      key: 'errorMessage',
      width: 300,
      ellipsis: true,
      render: (msg: string) => msg ? (
        <Text type="danger" ellipsis={{ tooltip: msg }} style={{ maxWidth: 280 }}>
          {msg}
        </Text>
      ) : '-',
    },
  ];

  // 筛选后的执行结果
  const filteredExecutionResults = useMemo(() => {
    if (!executionStatus?.results) return [];
    
    let filtered = executionStatus.results;
    
    // 状态筛选
    if (progressStatusFilter) {
      filtered = filtered.filter(r => r.status === progressStatusFilter);
    }
    
    // 文件筛选
    if (progressFileFilter) {
      filtered = filtered.filter(r => r.fileName === progressFileFilter);
    }
    
    // SQL搜索
    if (progressSqlSearch.trim()) {
      const searchLower = progressSqlSearch.toLowerCase();
      filtered = filtered.filter(r => 
        r.sql?.toLowerCase().includes(searchLower)
      );
    }
    
    return filtered;
  }, [executionStatus?.results, progressStatusFilter, progressFileFilter, progressSqlSearch]);

  // 历史记录列定义
  const historyColumns = [
    {
      title: '任务ID',
      dataIndex: 'taskId',
      key: 'taskId',
      width: 200,
      ellipsis: true,
      render: (taskId: string) => (
        <Text ellipsis={{ tooltip: taskId }} style={{ maxWidth: 180 }}>
          {taskId}
        </Text>
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 100,
      render: (status: string) => {
        const colorMap: Record<string, string> = {
          RUNNING: 'processing',
          COMPLETED: 'success',
          FAILED: 'error',
          CANCELLED: 'warning',
        };
        const textMap: Record<string, string> = {
          RUNNING: '运行中',
          COMPLETED: '已完成',
          FAILED: '失败',
          CANCELLED: '已取消',
        };
        return <Tag color={colorMap[status] || 'default'}>{textMap[status] || status}</Tag>;
      },
    },
    {
      title: '总脚本数',
      dataIndex: 'totalScripts',
      key: 'totalScripts',
      width: 100,
    },
    {
      title: '已执行',
      dataIndex: 'executedScripts',
      key: 'executedScripts',
      width: 100,
    },
    {
      title: '成功',
      dataIndex: 'successScripts',
      key: 'successScripts',
      width: 100,
      render: (count: number) => <Tag color="success">{count}</Tag>,
    },
    {
      title: '失败',
      dataIndex: 'failedScripts',
      key: 'failedScripts',
      width: 100,
      render: (count: number) => <Tag color="error">{count}</Tag>,
    },
    {
      title: '进度',
      dataIndex: 'progress',
      key: 'progress',
      width: 150,
      render: (progress: number, record: BatchExecutionRecord) => (
        <Progress percent={progress} status={record.status === 'FAILED' ? 'exception' : 'active'} />
      ),
    },
    {
      title: '创建时间',
      dataIndex: 'createTime',
      key: 'createTime',
      width: 180,
      render: (time: string) => time ? new Date(time).toLocaleString('zh-CN') : '-',
    },
    {
      title: '完成时间',
      dataIndex: 'completeTime',
      key: 'completeTime',
      width: 180,
      render: (time: string) => time ? new Date(time).toLocaleString('zh-CN') : '-',
    },
    {
      title: '错误信息',
      dataIndex: 'errorMessage',
      key: 'errorMessage',
      ellipsis: true,
      render: (msg: string) => msg ? (
        <Text type="danger" ellipsis={{ tooltip: msg }}>
          {msg}
        </Text>
      ) : '-',
    },
    {
      title: '操作',
      key: 'action',
      width: 220,
      fixed: 'right' as const,
      render: (_: any, record: BatchExecutionRecord) => (
        <Space>
          <Button
            type="link"
            size="small"
            onClick={() => {
              // 查看详情
              Modal.info({
                title: '执行详情',
                width: 1200,
                style: { top: 20 },
                content: (
                  <BatchExecutionDetailModal record={record} resultColumns={resultColumns} />
                ),
              });
            }}
          >
            查看详情
          </Button>
          {record.failedScripts > 0 && (
            <Button
              type="link"
              size="small"
              onClick={() => handleRetryFromRecord(record.taskId, true)}
            >
              重试失败
            </Button>
          )}
          {record.status === 'COMPLETED' && record.executedScripts < record.totalScripts && (
            <Button
              type="link"
              size="small"
              onClick={() => handleRetryFromRecord(record.taskId, false)}
            >
              继续执行
            </Button>
          )}
          <Popconfirm
            title="确定要删除这条记录吗？"
            onConfirm={() => handleDeleteRecord(record.id)}
          >
            <Button type="link" danger size="small">
              删除
            </Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  // 加载历史记录
  const loadHistoryRecords = async (page?: number, pageSize?: number) => {
    setHistoryLoading(true);
    try {
      const params: any = {
        current: page || historyPagination.current,
        size: pageSize || historyPagination.pageSize,
      };
      if (historySearchKeyword) {
        params.keyword = historySearchKeyword;
      }
      if (historyStatusFilter) {
        params.status = historyStatusFilter;
      }
      
      const result = await api.get('/batch-execution/records', { params });
      setHistoryRecords(result.data.records || []);
      setHistoryPagination({
        current: result.data.current || 1,
        pageSize: result.data.size || 10,
        total: result.data.total || 0,
      });
    } catch (error: any) {
      message.error('加载历史记录失败: ' + (error.message || '未知错误'));
    } finally {
      setHistoryLoading(false);
    }
  };

  // 处理搜索按钮点击和回车事件
  const handleSearchHistory = () => {
    loadHistoryRecords(1, historyPagination.pageSize);
  };

  // 删除单条记录
  const handleDeleteRecord = async (id: number) => {
    try {
      await api.delete(`/batch-execution/records/${id}`);
      message.success('删除成功');
      loadHistoryRecords();
    } catch (error: any) {
      message.error('删除失败: ' + (error.message || '未知错误'));
    }
  };

  // 批量删除记录
  const handleBatchDeleteRecords = async () => {
    if (selectedRecordIds.length === 0) {
      message.warning('请选择要删除的记录');
      return;
    }
    try {
      await api.delete('/batch-execution/records', { data: selectedRecordIds });
      message.success('批量删除成功');
      setSelectedRecordIds([]);
      loadHistoryRecords();
    } catch (error: any) {
      message.error('批量删除失败: ' + (error.message || '未知错误'));
    }
  };

  // 清除所有记录
  const handleClearAllRecords = async () => {
    try {
      await api.delete('/batch-execution/records/all');
      message.success('清除成功');
      loadHistoryRecords();
    } catch (error: any) {
      message.error('清除失败: ' + (error.message || '未知错误'));
    }
  };

  // 从历史记录继续执行失败任务
  const handleRetryFromRecord = async (taskId: string, onlyFailed: boolean = true) => {
    try {
      setLoading(true);
      // api拦截器已经返回response.data，所以这里直接是Result对象
      const result = await api.post(`/batch-execution/retry-from-record/${taskId}?onlyFailed=${onlyFailed}`);
      if (result?.data?.taskId) {
        const newTaskId = result.data.taskId;
        message.success(`已创建新任务: ${newTaskId.substring(0, 8)}...`);
        // 切换到执行进度标签页
        setActiveTabKey('execution');
        setActiveTaskId(newTaskId);
        // 启动进度轮询
        if (!progressIntervalRef.current) {
          progressIntervalRef.current = setInterval(async () => {
            try {
              const progressResponse = await api.get(`/batch-execution/progress/${newTaskId}`);
              // api拦截器已经返回response.data
              const progressData = progressResponse?.data;
              if (progressData) {
                setExecutionStatuses(prev => {
                  const newMap = new Map(prev);
                  newMap.set(newTaskId, progressData);
                  return newMap;
                });
                setActiveTaskId(newTaskId);
                // 如果任务完成或失败，停止轮询
                if (progressData.status === 'COMPLETED' || progressData.status === 'FAILED' || progressData.status === 'CANCELLED') {
                  if (progressIntervalRef.current) {
                    clearInterval(progressIntervalRef.current);
                    progressIntervalRef.current = null;
                  }
                  loadHistoryRecords();
                }
              }
            } catch (e) {
              // 忽略进度查询错误
            }
          }, 2000);
        }
      }
    } catch (error: any) {
      message.error('从历史记录继续执行失败: ' + (error.response?.data?.message || error.message || '未知错误'));
    } finally {
      setLoading(false);
    }
  };

  // 批量重试执行历史记录中的任务
  const handleBatchRetryFromRecords = async () => {
    if (selectedRecordIds.length === 0) {
      message.warning('请选择要重试的记录');
      return;
    }

    // 获取选中的记录对应的taskId
    const selectedRecords = historyRecords.filter(r => selectedRecordIds.includes(r.id));
    const taskIds = selectedRecords.map(r => r.taskId);

    if (taskIds.length === 0) {
      message.warning('所选记录没有有效的任务ID');
      return;
    }

    try {
      setLoading(true);
      // api拦截器已经返回response.data，所以这里直接是Result对象
      const result = await api.post('/batch-execution/batch-retry', { taskIds });
      if (result?.data) {
        const { successCount, newTaskIds } = result.data;
        message.success(`成功创建 ${successCount} 个重试任务`);
        // 切换到执行进度标签页
        setActiveTabKey('execution');
        // 启动进度轮询
        if (!progressIntervalRef.current && newTaskIds.length > 0) {
          progressIntervalRef.current = setInterval(async () => {
            try {
              const allComplete = await Promise.all(
                newTaskIds.map(async (taskId: string) => {
                  try {
                    const progressResponse = await api.get(`/batch-execution/progress/${taskId}`);
                    const progressData = progressResponse.data?.data;
                    if (progressData) {
                      setExecutionStatuses(prev => {
                        const newMap = new Map(prev);
                        newMap.set(taskId, progressData);
                        return newMap;
                      });
                      return progressData.status === 'COMPLETED' || progressData.status === 'FAILED' || progressData.status === 'CANCELLED';
                    }
                  } catch (e) {
                    // 忽略错误
                  }
                  return false;
                })
              );
              if (allComplete.every(Boolean)) {
                if (progressIntervalRef.current) {
                  clearInterval(progressIntervalRef.current);
                  progressIntervalRef.current = null;
                }
                loadHistoryRecords();
              }
            } catch (e) {
              // 忽略轮询错误
            }
          }, 2000);
        }
        setSelectedRecordIds([]);
        loadHistoryRecords();
      }
    } catch (error: any) {
      message.error('批量重试失败: ' + (error.response?.data?.message || error.message || '未知错误'));
    } finally {
      setLoading(false);
    }
  };

  // 初始化时加载历史记录
  useEffect(() => {
    loadHistoryRecords();
  }, []);

  // Tab切换时刷新数据
  const handleTabChange = (key: string) => {
    setActiveTabKey(key);
    if (key === 'history') {
      loadHistoryRecords();
    }
  };

  return (
    <div style={{ padding: '24px' }}>
      <style>{`
        .ant-table-tbody > tr {
          transition: background-color 0.15s ease;
        }
        .ant-table-tbody > tr:hover {
          background-color: #fafafa;
        }
        .ant-table-tbody > tr[draggable="true"] {
          cursor: move;
        }
        .ant-table-tbody > tr[draggable="true"]:active {
          cursor: grabbing;
        }
      `}</style>
        <Card title="批量执行SQL脚本" extra={
        <Button type="primary" icon={<UploadOutlined />} onClick={() => setCreateTaskModalVisible(true)}>
          新增任务
        </Button>
      }>
        <Tabs activeKey={activeTabKey} onChange={handleTabChange}>
          <Tabs.TabPane tab="工作中任务" key="working">
            {/* 工作中任务列表 */}
            <Table
              dataSource={Array.from(executionStatuses.entries()).map(([tid, status]) => ({
                ...status,
                taskId: tid,
              }))}
              columns={[
                {
                  title: '任务ID',
                  dataIndex: 'taskId',
                  key: 'taskId',
                  width: 200,
                  ellipsis: true,
                },
                {
                  title: '状态',
                  dataIndex: 'status',
                  key: 'status',
                  width: 100,
                  render: (status: string) => {
                    const statusMap: Record<string, { color: string; text: string }> = {
                      RUNNING: { color: 'processing', text: '运行中' },
                      COMPLETED: { color: 'success', text: '已完成' },
                      FAILED: { color: 'error', text: '失败' },
                      CANCELLED: { color: 'default', text: '已取消' },
                      AWAITING_DECISION: { color: 'warning', text: '等待决策' },
                    };
                    const config = statusMap[status] || { color: 'default', text: status };
                    return <Tag color={config.color}>{config.text}</Tag>;
                  },
                },
                {
                  title: '进度',
                  dataIndex: 'progress',
                  key: 'progress',
                  width: 200,
                  render: (progress: number, record: any) => (
                    <Space direction="vertical" size="small" style={{ width: '100%' }}>
                      <Progress percent={progress} size="small" />
                      <Text type="secondary" style={{ fontSize: 12 }}>
                        {record.executedScripts}/{record.totalScripts} 脚本
                        (成功: {record.successScripts}, 失败: {record.failedScripts})
                      </Text>
                    </Space>
                  ),
                },
                {
                  title: '操作',
                  key: 'action',
                  width: 200,
                  render: (_, record: any) => (
                    <Space>
                      <Button
                        size="small"
                        icon={<EyeOutlined />}
                        onClick={() => {
                          setActiveTaskId(record.taskId);
                          setCurrentTaskId(record.taskId);
                        }}
                      >
                        查看详情
                      </Button>
                      {record.status === 'RUNNING' && (
                        <Popconfirm
                          title="确定要中断执行吗？"
                          onConfirm={() => handleCancelExecution()}
                        >
                          <Button size="small" danger icon={<StopOutlined />}>
                            中断
                          </Button>
                        </Popconfirm>
                      )}
                      {(record.status === 'FAILED' || record.status === 'CANCELLED') && record.failedScripts > 0 && (
                        <Button
                          size="small"
                          icon={<ReloadOutlined />}
                          onClick={handleRetryExecution}
                        >
                          重试
                        </Button>
                      )}
                    </Space>
                  ),
                },
              ]}
              rowKey="taskId"
              pagination={false}
              locale={{ emptyText: '暂无工作中的任务' }}
            />

            {/* 当前任务详情 */}
            {activeTaskId && executionStatus && (
              <Card title={`任务详情: ${activeTaskId}`} style={{ marginTop: 16 }}>
                <Descriptions column={2} size="small">
                  <Descriptions.Item label="状态">
                    <Tag color={
                      executionStatus.status === 'RUNNING' ? 'processing' :
                      executionStatus.status === 'COMPLETED' ? 'success' :
                      executionStatus.status === 'FAILED' ? 'error' : 'default'
                    }>
                      {executionStatus.status === 'RUNNING' ? '运行中' :
                       executionStatus.status === 'COMPLETED' ? '已完成' :
                       executionStatus.status === 'FAILED' ? '失败' :
                       executionStatus.status === 'CANCELLED' ? '已取消' : executionStatus.status}
                    </Tag>
                  </Descriptions.Item>
                  <Descriptions.Item label="进度">
                    {executionStatus.progress}%
                  </Descriptions.Item>
                  <Descriptions.Item label="总脚本数">
                    {executionStatus.totalScripts}
                  </Descriptions.Item>
                  <Descriptions.Item label="已执行">
                    {executionStatus.executedScripts}
                  </Descriptions.Item>
                  <Descriptions.Item label="成功">
                    <Text type="success">{executionStatus.successScripts}</Text>
                  </Descriptions.Item>
                  <Descriptions.Item label="失败">
                    <Text type="danger">{executionStatus.failedScripts}</Text>
                  </Descriptions.Item>
                </Descriptions>

                {executionStatus.errorMessage && (
                  <div style={{ marginTop: 16 }}>
                    <Text type="danger">错误信息: {executionStatus.errorMessage}</Text>
                  </div>
                )}

                <Divider />

                {/* SQL执行结果列表 */}
                <Table
                  dataSource={executionStatus.results}
                  columns={[
                    {
                      title: '文件',
                      dataIndex: 'fileName',
                      key: 'fileName',
                      width: 150,
                      ellipsis: true,
                    },
                    {
                      title: '索引',
                      dataIndex: 'scriptIndex',
                      key: 'scriptIndex',
                      width: 60,
                    },
                    {
                      title: 'SQL',
                      dataIndex: 'sql',
                      key: 'sql',
                      ellipsis: true,
                      render: (sql: string) => (
                        <Text ellipsis style={{ maxWidth: 300 }}>{sql}</Text>
                      ),
                    },
                    {
                      title: '状态',
                      dataIndex: 'status',
                      key: 'status',
                      width: 100,
                      render: (status: string) => {
                        const statusMap: Record<string, { color: string; text: string }> = {
                          PENDING: { color: 'default', text: '待执行' },
                          RUNNING: { color: 'processing', text: '执行中' },
                          SUCCESS: { color: 'success', text: '成功' },
                          FAILED: { color: 'error', text: '失败' },
                          EXECUTED_ROLLED_BACK: { color: 'warning', text: '已回滚' },
                        };
                        const config = statusMap[status] || { color: 'default', text: status };
                        return <Tag color={config.color}>{config.text}</Tag>;
                      },
                    },
                    {
                      title: '耗时(ms)',
                      dataIndex: 'executionTime',
                      key: 'executionTime',
                      width: 100,
                    },
                    {
                      title: '影响行数',
                      dataIndex: 'affectedRows',
                      key: 'affectedRows',
                      width: 100,
                    },
                    {
                      title: '错误信息',
                      dataIndex: 'errorMessage',
                      key: 'errorMessage',
                      ellipsis: true,
                      render: (error: string) => error ? <Text type="danger">{error}</Text> : '-',
                    },
                    {
                      title: '操作',
                      key: 'action',
                      width: 100,
                      render: (_, record: any) => (
                        record.status === 'FAILED' && (
                          <Button
                            size="small"
                            onClick={() => {
                              setEditingScript({
                                fileId: record.fileId,
                                scriptIndex: record.scriptIndex,
                                sql: record.sql,
                              });
                              editForm.sql = record.sql;
                              setEditModalVisible(true);
                            }}
                          >
                            修改SQL
                          </Button>
                        )
                      ),
                    },
                  ]}
                  rowKey={(record) => `${record.fileId}-${record.scriptIndex}`}
                  pagination={{ pageSize: 20 }}
                  size="small"
                />
              </Card>
            )}
          </Tabs.TabPane>

          <Tabs.TabPane tab="执行历史" key="history">
            <Space direction="vertical" style={{ width: '100%' }} size="middle">
              <Row gutter={16}>
                <Col span={8}>
                  <Input
                    placeholder="搜索任务ID或错误信息"
                    prefix={<SearchOutlined />}
                    value={historySearchKeyword}
                    onChange={(e) => setHistorySearchKeyword(e.target.value)}
                    onPressEnter={handleSearchHistory}
                    allowClear
                  />
                </Col>
                <Col span={6}>
                  <Select
                    placeholder="筛选状态"
                    value={historyStatusFilter}
                    onChange={setHistoryStatusFilter}
                    allowClear
                    style={{ width: '100%' }}
                  >
                    <Select.Option value="RUNNING">运行中</Select.Option>
                    <Select.Option value="COMPLETED">已完成</Select.Option>
                    <Select.Option value="FAILED">失败</Select.Option>
                    <Select.Option value="CANCELLED">已取消</Select.Option>
                  </Select>
                </Col>
                <Col span={10}>
                  <Space>
                    <Button onClick={handleSearchHistory}>查询</Button>
                    <Button
                      type="primary"
                      disabled={selectedRecordIds.length === 0}
                      onClick={handleBatchRetryFromRecords}
                    >
                      批量重试 ({selectedRecordIds.length})
                    </Button>
                    <Button
                      danger
                      disabled={selectedRecordIds.length === 0}
                      onClick={handleBatchDeleteRecords}
                    >
                      批量删除 ({selectedRecordIds.length})
                    </Button>
                    <Popconfirm
                      title="确定要清除所有执行记录吗？此操作不可恢复！"
                      onConfirm={handleClearAllRecords}
                    >
                      <Button danger>清除全部</Button>
                    </Popconfirm>
                  </Space>
                </Col>
              </Row>
              
              <Table
                dataSource={historyRecords}
                columns={historyColumns}
                rowKey="id"
                loading={historyLoading}
                scroll={{ x: 1550 }}
                pagination={{
                  current: historyPagination.current,
                  pageSize: historyPagination.pageSize,
                  total: historyPagination.total,
                  showSizeChanger: true,
                  showTotal: (total) => `共 ${total} 条记录`,
                  onChange: (page, pageSize) => {
                    setHistoryPagination({ ...historyPagination, current: page, pageSize });
                    loadHistoryRecords(page, pageSize);
                  },
                }}
                rowSelection={{
                  selectedRowKeys: selectedRecordIds,
                  onChange: (keys) => setSelectedRecordIds(keys as number[]),
                }}
              />
            </Space>
          </Tabs.TabPane>
        </Tabs>
      </Card>

      {/* 上传和解析进度Modal */}
      <Modal
        title={
          <Space>
            <span>文件上传和解析进度</span>
            {(() => {
              const uploadingCount = Array.from(uploadProgress.values()).filter(
                p => p.status === 'uploading' || p.status === 'parsing'
              ).length;
              if (uploadingCount > 0) {
                return (
                  <Tag color="processing">
                    剩余 {uploadingCount} 个文件待上传/解析
                  </Tag>
                );
              }
              return null;
            })()}
          </Space>
        }
        open={uploadProgressModalVisible}
        onCancel={() => {
          // 如果有正在上传的文件，不允许关闭
          const hasUploading = Array.from(uploadProgress.values()).some(
            p => p.status === 'uploading' || p.status === 'parsing'
          );
          if (hasUploading) {
            message.warning('文件正在上传或解析中，请稍候...');
            return;
          }
          setUploadProgressModalVisible(false);
          setUploadProgress(new Map());
        }}
        footer={[
          <Button
            key="close"
            onClick={() => {
              const hasUploading = Array.from(uploadProgress.values()).some(
                p => p.status === 'uploading' || p.status === 'parsing'
              );
              if (!hasUploading) {
                setUploadProgressModalVisible(false);
                setUploadProgress(new Map());
              } else {
                message.warning('文件正在上传或解析中，请稍候...');
              }
            }}
            disabled={Array.from(uploadProgress.values()).some(
              p => p.status === 'uploading' || p.status === 'parsing'
            )}
          >
            关闭
          </Button>,
        ]}
        width={600}
      >
        <List
          dataSource={Array.from(uploadProgress.entries())}
          renderItem={([key, progress]) => (
            <List.Item>
              <Space direction="vertical" style={{ width: '100%' }} size="small">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <Text strong>{progress.fileName}</Text>
                  <Tag color={
                    progress.status === 'success' ? 'success' :
                    progress.status === 'error' ? 'error' :
                    progress.status === 'parsing' ? 'processing' : 'default'
                  }>
                    {
                      progress.status === 'uploading' ? '上传中' :
                      progress.status === 'parsing' ? '解析中' :
                      progress.status === 'success' ? '完成' : '失败'
                    }
                  </Tag>
                </div>
                <Progress
                  percent={progress.progress}
                  status={
                    progress.status === 'error' ? 'exception' :
                    progress.status === 'success' ? 'success' : 'active'
                  }
                  strokeColor={
                    progress.status === 'uploading' ? '#1890ff' :
                    progress.status === 'parsing' ? {
                      '0%': '#1890ff',
                      '50%': '#722ed1',
                      '100%': '#52c41a',
                    } :
                    progress.status === 'success' ? '#52c41a' : undefined
                  }
                  showInfo={true}
                />
                {progress.message && (
                  <Text type="secondary" style={{ fontSize: 12 }}>{progress.message}</Text>
                )}
              </Space>
            </List.Item>
          )}
        />
        {uploadProgress.size === 0 && (
          <Empty description="暂无上传任务" />
        )}
      </Modal>

      {/* SQL执行出错 - 是否继续执行（仅边解析边执行模式） */}
      <Modal
        title="SQL执行出错"
        open={errorDecisionModalVisible}
        onCancel={() => {}}
        footer={[
          <Button
            key="continue"
            type="primary"
            onClick={() => handleErrorDecision(true)}
          >
            继续执行
          </Button>,
          <Button
            key="stop"
            danger
            onClick={() => handleErrorDecision(false)}
          >
            停止执行
          </Button>,
        ]}
        width={600}
        maskClosable={false}
        closable={false}
      >
        {pendingErrorDecision && (
          <Space direction="vertical" style={{ width: '100%' }} size="middle">
            <Typography.Text type="danger">
              执行出错，是否继续执行后续SQL？
            </Typography.Text>
            <Descriptions column={1} size="small" bordered>
              <Descriptions.Item label="文件">{pendingErrorDecision.fileName}</Descriptions.Item>
              <Descriptions.Item label="语句索引">{pendingErrorDecision.scriptIndex}</Descriptions.Item>
              <Descriptions.Item label="错误信息">{pendingErrorDecision.errorMessage}</Descriptions.Item>
              <Descriptions.Item label="SQL">
                <pre style={{ margin: 0, whiteSpace: 'pre-wrap', maxHeight: 120, overflow: 'auto' }}>
                  {pendingErrorDecision.sql || '-'}
                </pre>
              </Descriptions.Item>
            </Descriptions>
          </Space>
        )}
      </Modal>

      {/* 批量匹配数据源 */}
      <Modal
        title="批量匹配数据源"
        open={matchModalVisible}
        onCancel={handleCloseMatchModal}
        footer={null}
        width={1000}
      >
        <Row gutter={24}>
          <Col span={12}>
            <Space direction="vertical" style={{ width: '100%' }} size="middle">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <Typography.Title level={5} style={{ margin: 0 }}>SQL文件</Typography.Title>
                {selectedFileIds.length > 0 && (
                  <Tag color="blue">已选择 {selectedFileIds.length} 个文件</Tag>
                )}
              </div>
              {scriptFiles.length === 0 ? (
                <Empty description="暂无SQL文件" />
              ) : (
                <Table
                  dataSource={scriptFiles}
                  rowKey="fileId"
                  pagination={false}
                  size="small"
                  rowSelection={{
                    selectedRowKeys: selectedFileIds,
                    onChange: (keys) => {
                      setSelectedFileIds(keys as string[]);
                      // 如果只选择了一个文件，自动设置为活动文件
                      if (keys.length === 1) {
                        setActiveFileId(keys[0] as string);
                      } else if (keys.length === 0) {
                        setActiveFileId(null);
                      }
                    },
                    onSelect: (record, selected) => {
                      if (selected) {
                        setActiveFileId(record.fileId);
                      } else if (activeFileId === record.fileId) {
                        setActiveFileId(null);
                      }
                    },
                  }}
                  columns={[
                    {
                      title: '文件名',
                      dataIndex: 'fileName',
                      key: 'fileName',
                      render: (text: string, record: ScriptFile) => (
                        <Space direction="vertical" size={0}>
                          <span>{text}</span>
                          <Text type="secondary" style={{ fontSize: '12px' }}>
                            已匹配 {record.connectionIds?.length || 0} 个数据源
                          </Text>
                        </Space>
                      ),
                    },
                  ]}
                  onRow={(record) => {
                    const index = scriptFiles.findIndex(f => f.fileId === record.fileId);
                    return {
                      onClick: (e: React.MouseEvent) => {
                        // 如果点击的是按钮，不触发行选择
                        const target = e.target as HTMLElement;
                        if (target.closest('button') || target.closest('.ant-btn')) {
                          return;
                        }
                        setActiveFileId(record.fileId);
                      },
                      style: {
                        cursor: 'move',
                        backgroundColor: activeFileId === record.fileId ? '#e6f7ff' : undefined,
                      },
                    };
                  }}
                  style={{ maxHeight: 400, overflow: 'auto' }}
                />
              )}
            </Space>
          </Col>
          <Col span={12}>
            {selectedFileIds.length === 0 && !activeFile ? (
              <Empty description="请选择SQL文件（可多选）" />
            ) : (
              <Space direction="vertical" style={{ width: '100%' }} size="middle">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <Typography.Title level={5} style={{ margin: 0 }}>选择数据源</Typography.Title>
                  {selectedFileIds.length > 0 && (
                    <Button
                      type="primary"
                      size="small"
                      onClick={() => {
                        // 使用当前活动文件的数据源选择（预览）
                        const selectedConnections = activeFile?.connectionIds || [];
                        if (selectedConnections.length === 0) {
                          message.warning('请先选择数据源');
                          return;
                        }
                        handleBatchUpdateFileConnections(selectedFileIds, selectedConnections);
                      }}
                    >
                      批量匹配 ({selectedFileIds.length} 个文件)
                    </Button>
                  )}
                  {selectedFileIds.length === 0 && activeFile && (
                    <Button
                      type="primary"
                      size="small"
                      onClick={() => {
                        const selectedConnections = activeFile.connectionIds || [];
                        if (selectedConnections.length === 0) {
                          message.warning('请先选择数据源');
                          return;
                        }
                        handleUpdateFileConnections(activeFile.fileId, selectedConnections);
                      }}
                    >
                      保存匹配
                    </Button>
                  )}
                </div>
                
                <Space style={{ width: '100%' }} size="middle">
                  <Input
                    placeholder="搜索数据源（名称、类型、主机、数据库）"
                    prefix={<SearchOutlined />}
                    value={connectionSearchText}
                    onChange={(e) => setConnectionSearchText(e.target.value)}
                    allowClear
                    style={{ flex: 1 }}
                  />
                  <Select
                    placeholder="按分组筛选"
                    value={selectedGroupFilter}
                    onChange={(value) => setSelectedGroupFilter(value)}
                    allowClear
                    style={{ width: 200 }}
                  >
                    {connectionGroups.map(group => (
                      <Select.Option key={group.id} value={group.id}>
                        {group.name} ({group.connections?.length || 0})
                      </Select.Option>
                    ))}
                  </Select>
                </Space>

                <div>
                  <Typography.Text strong>
                    {selectedFileIds.length > 0 ? (
                      <>
                        批量模式：已选择 {selectedFileIds.length} 个文件，当前数据源选择将应用到所有选中文件
                      </>
                    ) : (
                      <>
                        已选择 {activeFile?.connectionIds?.length || 0} 个数据源
                      </>
                    )}
                    {selectedGroupFilter && (
                      <Tag color="blue" style={{ marginLeft: 8 }}>
                        {connectionGroups.find(g => g.id === selectedGroupFilter)?.name}
                      </Tag>
                    )}
                  </Typography.Text>
                </div>

                <Table
                  columns={connectionTableColumns}
                  dataSource={filteredConnections}
                  rowKey="id"
                  pagination={{
                    pageSize: 8,
                    showSizeChanger: true,
                    showTotal: (total) => `共 ${total} 条`,
                  }}
                  size="small"
                  style={{ maxHeight: 350, overflow: 'auto' }}
                />

                <Divider />
                
                <Typography.Title level={5}>匹配结果</Typography.Title>
                {selectedFileIds.length > 0 ? (
                  <div>
                    <Text type="secondary">
                      已选择 {selectedFileIds.length} 个文件，选择数据源后点击"批量匹配"按钮
                    </Text>
                    {activeFile?.connectionIds && activeFile.connectionIds.length > 0 && (
                      <div style={{ marginTop: 8 }}>
                        <Text strong>当前预览（将应用到所有选中文件）：</Text>
                        <List
                          bordered
                          size="small"
                          style={{ marginTop: 8 }}
                          dataSource={activeFile.connectionIds}
                          renderItem={(connectionId) => {
                            const matchedConn = connections.find(conn => conn.id === connectionId);
                            return (
                              <List.Item key={connectionId}>
                                <div style={{ flex: 1 }}>
                                  {matchedConn ? matchedConn.name : `连接 ${connectionId}`}
                                </div>
                                <Tag color="processing">
                                  {matchedConn ? matchedConn.databaseType : '未知类型'}
                                </Tag>
                              </List.Item>
                            );
                          }}
                        />
                      </div>
                    )}
                  </div>
                ) : activeFile?.connectionIds && activeFile.connectionIds.length > 0 ? (
                  <List
                    bordered
                    dataSource={activeFile.connectionIds}
                    renderItem={(connectionId) => {
                      const matchedConn = connections.find(conn => conn.id === connectionId);
                      return (
                        <List.Item key={connectionId}>
                          <div style={{ flex: 1 }}>
                            {matchedConn ? matchedConn.name : `连接 ${connectionId}`}
                          </div>
                          <Tag color="processing">
                            {matchedConn ? matchedConn.databaseType : '未知类型'}
                          </Tag>
                        </List.Item>
                      );
                    }}
                  />
                ) : (
                  <Empty description="尚未匹配数据源" />
                )}
              </Space>
            )}
          </Col>
        </Row>
      </Modal>

      {/* 编辑SQL模态框 */}
      <Modal
        title="编辑SQL"
        open={editModalVisible}
        onOk={handleSaveEdit}
        onCancel={() => {
          setEditModalVisible(false);
          setEditingScript(null);
        }}
        width={800}
      >
        <TextArea
          rows={10}
          value={editForm.sql}
          onChange={(e) => {
            editForm.sql = e.target.value;
          }}
          placeholder="请输入SQL语句"
        />
      </Modal>

      {/* 查看文件内容模态框 */}
      <Modal
        title={`查看文件内容 - ${viewingFile?.fileName || ''}`}
        open={viewContentModalVisible}
        onCancel={() => {
          setViewContentModalVisible(false);
          setViewingFile(null);
        }}
        footer={[
          <Button key="close" onClick={() => {
            setViewContentModalVisible(false);
            setViewingFile(null);
          }}>
            关闭
          </Button>
        ]}
        width={1000}
      >
        {viewingFile?.content ? (
          (() => {
            const sqlStatements = splitSqlScript(viewingFile.content);
            if (sqlStatements.length === 0) {
              return (
                <TextArea
                  rows={20}
                  value={viewingFile.content}
                  readOnly
                  style={{ fontFamily: 'monospace', fontSize: '13px' }}
                  placeholder="文件内容为空"
                />
              );
            }
            
            const collapseItems = sqlStatements.map((stmt, index) => {
              // 获取SQL预览文本（去除多余空白，取前80个字符）
              const previewText = stmt.sql.replace(/\s+/g, ' ').trim();
              const preview = previewText.length > 80 
                ? previewText.substring(0, 80) + '...' 
                : previewText;
              
              return {
                key: `sql-${index}`,
                label: (
                  <span style={{ fontWeight: 500, fontSize: '14px' }}>
                    第 {index + 1} 个脚本: {preview}
                  </span>
                ),
                children: (
                  <TextArea
                    value={stmt.sql}
                    readOnly
                    rows={Math.min(20, Math.max(5, stmt.sql.split('\n').length))}
                    style={{ 
                      fontFamily: 'monospace', 
                      fontSize: '13px',
                      backgroundColor: '#f5f5f5',
                    }}
                  />
                ),
              };
            });
            
            return (
              <div>
                <div style={{ marginBottom: 16 }}>
                  <Typography.Text type="secondary">
                    共 {sqlStatements.length} 个SQL脚本
                  </Typography.Text>
                </div>
                <Collapse
                  items={collapseItems}
                  defaultActiveKey={collapseItems.length > 0 ? [collapseItems[0].key] : []}
                  style={{ maxHeight: '600px', overflowY: 'auto' }}
                />
              </div>
            );
          })()
        ) : (
          <Empty description="文件内容为空" />
        )}
      </Modal>

      {/* 新增任务弹窗 */}
      <Modal
        title="新增任务"
        open={createTaskModalVisible}
        onCancel={() => setCreateTaskModalVisible(false)}
        footer={null}
        width={600}
      >
        <Space direction="vertical" style={{ width: '100%' }} size="large">
          <div>
            <Space direction="vertical" style={{ width: '100%' }}>
              <Space>
                <span>上传时解析SQL</span>
                <Switch
                  checked={parseSqlOnUpload}
                  onChange={setParseSqlOnUpload}
                />
              </Space>
              {!parseSqlOnUpload && (
                <Space>
                  <span>并发线程数</span>
                  <Select
                    value={threadCount}
                    onChange={setThreadCount}
                    style={{ width: 100 }}
                  >
                    <Select.Option value={1}>1</Select.Option>
                    <Select.Option value={2}>2</Select.Option>
                    <Select.Option value={3}>3</Select.Option>
                    <Select.Option value={5}>5</Select.Option>
                    <Select.Option value={10}>10</Select.Option>
                  </Select>
                </Space>
              )}
            </Space>
          </div>

          <Upload.Dragger
            customRequest={handleUpload}
            showUploadList={false}
            accept=".sql"
            multiple
          >
            <p className="ant-upload-drag-icon">
              <UploadOutlined />
            </p>
            <p className="ant-upload-text">点击或拖拽文件到此区域上传</p>
            <p className="ant-upload-hint">支持单个或批量上传SQL文件</p>
          </Upload.Dragger>

          {scriptFiles.length > 0 && (
            <>
              <Divider />
              <div>
                <Text strong>已上传文件 ({scriptFiles.length})</Text>
                <List
                  size="small"
                  dataSource={scriptFiles}
                  renderItem={(file) => {
                    const fileConnections = file.connectionIds
                      ?.map(id => connections.find(conn => conn.id === id))
                      .filter((conn): conn is ConnectionConfig => conn !== undefined) || [];

                    return (
                      <List.Item
                        actions={[
                          <Button
                            size="small"
                            icon={<EyeOutlined />}
                            onClick={() => {
                              setViewingFile(file);
                              setViewContentModalVisible(true);
                            }}
                          >
                            查看SQL
                          </Button>,
                          <Button
                            size="small"
                            danger
                            icon={<DeleteOutlined />}
                            onClick={() => handleDeleteFile(file.fileId)}
                          />,
                        ]}
                      >
                        <List.Item.Meta
                          title={file.fileName}
                          description={
                            <Space direction="vertical" size="small">
                              <Text type="secondary">SQL数量: {file.sqlCount || '未解析'}</Text>
                              {fileConnections.length > 0 ? (
                                <Text type="secondary">
                                  已匹配数据源: {fileConnections.map(c => c.name).join(', ')}
                                </Text>
                              ) : (
                                <Text type="warning">未匹配数据源</Text>
                              )}
                            </Space>
                          }
                        />
                      </List.Item>
                    );
                  }}
                  style={{ maxHeight: 300, overflow: 'auto' }}
                />
              </div>

              <Space style={{ width: '100%', justifyContent: 'flex-end' }}>
                <Button onClick={() => setCreateTaskModalVisible(false)}>取消</Button>
                <Button
                  icon={<LinkOutlined />}
                  onClick={() => {
                    setCreateTaskModalVisible(false);
                    setMatchModalVisible(true);
                  }}
                  disabled={connections.length === 0}
                >
                  匹配数据源
                </Button>
                <Button
                  type="primary"
                  icon={<PlayCircleOutlined />}
                  onClick={() => {
                    setCreateTaskModalVisible(false);
                    handleStartExecution();
                  }}
                >
                  开始执行
                </Button>
              </Space>
            </>
          )}
        </Space>
      </Modal>
    </div>
  );
};

export default BatchExecution;

