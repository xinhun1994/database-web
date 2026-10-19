import React, { useState, useEffect, useCallback, useMemo } from 'react';
import {
  Card,
  Select,
  Tabs,
  Table,
  Input,
  message,
  Space,
  Button,
  Modal,
  Tag,
  Descriptions,
  Progress,
  Switch,
  Form,
  Popconfirm,
} from 'antd';
import { DatabaseOutlined, SearchOutlined, CopyOutlined, FileTextOutlined, DownloadOutlined, EditOutlined, PlayCircleOutlined, PlusOutlined, DeleteOutlined } from '@ant-design/icons';
// @AI-Begin h6Zy2 20260918 Claude Code
import api, { API_BASE_URL, BASE_PATH } from '../utils/api';
// @AI-End h6Zy2 20260918 Claude Code
import { copyToClipboard } from '../utils/copyToClipboard';
import { ConnectionConfig, DatabaseObject, TableStructure, TableExportRequest, TableExportInfo, TableExportProgressMessage } from '../types';
// @AI-Begin d5Mx2 20261016 Claude Code
// 接收连接树右键「跳转数据库对象」携带的 connectionId 查询参数
import { useSearchParams } from 'react-router-dom';
// @AI-End d5Mx2 20261016 Claude Code
import { useAuth } from '../contexts/AuthContext';

// 定义不同数据库类型支持的对象类型
const SUPPORTED_OBJECTS: Record<string, string[]> = {
  oracle: ['tables', 'views', 'indexes', 'synonyms', 'procedures', 'triggers', 'sequences'],
  mysql: ['tables', 'views', 'indexes', 'procedures', 'triggers'],
  dm: ['tables', 'views', 'indexes', 'synonyms', 'procedures', 'triggers', 'sequences'],
  gaussdb: ['tables', 'views', 'indexes', 'procedures', 'triggers', 'sequences'],
  redis: [], // Redis 不支持传统关系型数据库对象
};

const DatabaseExplorer: React.FC = () => {
  const { hasAnyRole } = useAuth();
  const canExecuteUpdate = hasAnyRole(['ADMIN', 'EXECUTE']);
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [selectedConnection, setSelectedConnection] = useState<ConnectionConfig | null>(null);
  const [schema, setSchema] = useState<string>('');
  const [schemas, setSchemas] = useState<string[]>([]);
  const [schemasLoading, setSchemasLoading] = useState(false);
  const [tables, setTables] = useState<DatabaseObject[]>([]);
  const [views, setViews] = useState<DatabaseObject[]>([]);
  const [indexes, setIndexes] = useState<DatabaseObject[]>([]);
  const [synonyms, setSynonyms] = useState<DatabaseObject[]>([]);
  const [procedures, setProcedures] = useState<DatabaseObject[]>([]);
  const [triggers, setTriggers] = useState<DatabaseObject[]>([]);
  const [sequences, setSequences] = useState<DatabaseObject[]>([]);
  const [tableStructure, setTableStructure] = useState<TableStructure | null>(null);
  const [loading, setLoading] = useState(false);
  const [searchTexts, setSearchTexts] = useState<Record<string, string>>({});
  const [ddlModalVisible, setDdlModalVisible] = useState(false);
  const [ddlContent, setDdlContent] = useState('');
  const [ddlLoading, setDdlLoading] = useState(false);
  const [ddlEditable, setDdlEditable] = useState(false);
  const [editedDdlContent, setEditedDdlContent] = useState('');
  const [executingDdl, setExecutingDdl] = useState(false);
  const [selectedTableRows, setSelectedTableRows] = useState<React.Key[]>([]);
  const [exportProgressVisible, setExportProgressVisible] = useState(false);
  const [exportProgress, setExportProgress] = useState({ current: 0, total: 0, percentage: 0, currentTable: '' });
  const [editTableModalVisible, setEditTableModalVisible] = useState(false);
  const [editingTableStructure, setEditingTableStructure] = useState<TableStructure | null>(null);
  const [editingTableName, setEditingTableName] = useState<string>('');
  const [savingTableStructure, setSavingTableStructure] = useState(false);

  useEffect(() => {
    loadConnections();
  }, []);

  // @AI-Begin e8Wq6 20261016 Claude Code
  // 接收 SQL 查询页连接树右键跳转携带的 connectionId；
  // 页面被 RouteCacheContainer 常驻缓存、跳转不会重新挂载，因此需要监听参数变化
  const [searchParams] = useSearchParams();
  useEffect(() => {
    const raw = searchParams.get('connectionId');
    if (!raw) return;
    const id = Number(raw);
    if (Number.isNaN(id)) return;
    setSelectedConnectionId((prev) => (prev === id ? prev : id));
    // 连接列表已加载但找不到目标（无权限或已删除）时提示
    if (connections.length > 0 && !connections.some((c) => c.id === id)) {
      message.warning('未找到该连接，可能无权限或连接已删除');
    }
  }, [searchParams, connections]);
  // @AI-End e8Wq6 20261016 Claude Code

  const loadConnections = async () => {
    try {
      const result = await api.get('/connection');
      // @AI-Begin c8M2n 20260512 @@Qoder
      // 排除 Redis / Kafka（非关系型库对象）
      const filteredConnections = (result.data || []).filter(
        (conn: ConnectionConfig) => conn.databaseType !== 'redis' && conn.databaseType !== 'kafka'
      );
      // @AI-End c8M2n 20260512 @@Qoder
      setConnections(filteredConnections);
    } catch (error: any) {
      message.error('加载连接列表失败: ' + error.message);
    }
  };

  const loadObjects = useCallback(async (connection?: ConnectionConfig | null) => {
    const conn = connection || selectedConnection;
    if (!selectedConnectionId || !conn) return;
    
    const dbType = conn.databaseType;
    const supportedObjects = SUPPORTED_OBJECTS[dbType] || [];
    
    // Redis 不支持传统数据库对象
    if (dbType === 'redis') {
      message.info('Redis 数据库不支持传统关系型数据库对象');
      setTables([]);
      setViews([]);
      setIndexes([]);
      setSynonyms([]);
      setProcedures([]);
      setTriggers([]);
      setSequences([]);
      return;
    }
    
    setLoading(true);
    try {
      const params = schema ? { schema } : {};
      const requests: Promise<any>[] = [];
      const objectKeys: string[] = [];
      
      // 根据支持的对象类型动态构建请求
      if (supportedObjects.includes('tables')) {
        requests.push(api.get(`/object/${selectedConnectionId}/tables`, { params }));
        objectKeys.push('tables');
      }
      if (supportedObjects.includes('views')) {
        requests.push(api.get(`/object/${selectedConnectionId}/views`, { params }));
        objectKeys.push('views');
      }
      if (supportedObjects.includes('indexes')) {
        requests.push(api.get(`/object/${selectedConnectionId}/indexes`, { params }));
        objectKeys.push('indexes');
      }
      if (supportedObjects.includes('synonyms')) {
        requests.push(api.get(`/object/${selectedConnectionId}/synonyms`, { params }));
        objectKeys.push('synonyms');
      }
      if (supportedObjects.includes('procedures')) {
        requests.push(api.get(`/object/${selectedConnectionId}/procedures`, { params }));
        objectKeys.push('procedures');
      }
      if (supportedObjects.includes('triggers')) {
        requests.push(api.get(`/object/${selectedConnectionId}/triggers`, { params }));
        objectKeys.push('triggers');
      }
      if (supportedObjects.includes('sequences')) {
        requests.push(api.get(`/object/${selectedConnectionId}/sequences`, { params }));
        objectKeys.push('sequences');
      }
      
      const results = await Promise.all(requests);
      
      // 重置所有数据
      setTables([]);
      setViews([]);
      setIndexes([]);
      setSynonyms([]);
      setProcedures([]);
      setTriggers([]);
      setSequences([]);
      
      // 根据返回结果设置对应的数据
      let resultIndex = 0;
      objectKeys.forEach(key => {
        const result = results[resultIndex++];
        switch (key) {
          case 'tables':
            setTables(result.data || []);
            break;
          case 'views':
            setViews(result.data || []);
            break;
          case 'indexes':
            setIndexes(result.data || []);
            break;
          case 'synonyms':
            setSynonyms(result.data || []);
            break;
          case 'procedures':
            setProcedures(result.data || []);
            break;
          case 'triggers':
            setTriggers(result.data || []);
            break;
          case 'sequences':
            setSequences(result.data || []);
            break;
        }
      });
    } catch (error: any) {
      message.error('加载数据库对象失败: ' + error.message);
    } finally {
      setLoading(false);
    }
  }, [selectedConnectionId, selectedConnection, schema]);

  const loadSchemas = useCallback(async (connectionId: number) => {
    if (!connectionId) {
      setSchemas([]);
      return;
    }
    
    setSchemasLoading(true);
    try {
      const result = await api.get(`/object/${connectionId}/schemas`);
      setSchemas(result.data || []);
    } catch (error: any) {
      message.error('加载 Schema 列表失败: ' + error.message);
      setSchemas([]);
    } finally {
      setSchemasLoading(false);
    }
  }, []);

  useEffect(() => {
    if (selectedConnectionId) {
      const conn = connections.find(c => c.id === selectedConnectionId);
      setSelectedConnection(conn || null);
      if (conn) {
        // 加载 Schema 列表
        loadSchemas(selectedConnectionId);
        // 如果连接配置中有默认 Schema，设置它
        if (conn.schema) {
          setSchema(conn.schema);
        } else {
          setSchema('');
        }
      }
    } else {
      setSelectedConnection(null);
      setSchemas([]);
      setSchema('');
    }
  }, [selectedConnectionId, connections, loadSchemas]);
  
  useEffect(() => {
    if (selectedConnectionId && selectedConnection) {
      loadObjects(selectedConnection);
    }
  }, [schema, selectedConnectionId, selectedConnection, loadObjects]);

  const loadTableStructure = async (tableName: string) => {
    if (!selectedConnectionId) return;
    try {
      const params = schema ? { schema, tableName } : { tableName };
      const result = await api.get(`/object/${selectedConnectionId}/table-structure`, { params });
      setTableStructure(result.data);
    } catch (error: any) {
      message.error('加载表结构失败: ' + error.message);
    }
  };

  const handleSaveTableStructure = async () => {
    if (!selectedConnectionId || !editingTableStructure || !tableStructure) return;
    
    // 验证必填字段
    for (const col of editingTableStructure.columns) {
      if (!col.columnName || col.columnName.trim() === '') {
        message.error('列名不能为空');
        return;
      }
    }
    
    setSavingTableStructure(true);
    try {
      const params = schema ? { schema } : {};
      
      // 准备列数据，标记变更
      const originalColumnMap = new Map<string, any>();
      tableStructure.columns.forEach(col => {
        originalColumnMap.set(col.columnName, col);
      });
      
      const columnsToSend = editingTableStructure.columns.map(col => {
        const originalCol = originalColumnMap.get(col.columnName);
        const isNew = col.isNew === true;
        const isDeleted = false; // 删除的列已经不在列表中了
        const originalColumnName = originalCol && originalCol.columnName !== col.columnName 
          ? originalCol.columnName : undefined;
        
        return {
          columnName: col.columnName,
          dataType: col.dataType,
          typeName: col.typeName,
          columnSize: col.columnSize,
          decimalDigits: col.decimalDigits,
          nullable: col.nullable,
          columnDef: col.columnDef || null,
          remarks: col.remarks || null,
          isNew: isNew,
          isDeleted: isDeleted,
          originalColumnName: originalColumnName,
        };
      });
      
      // 找出被删除的列
      const currentColumnNames = new Set(editingTableStructure.columns.map(c => c.columnName));
      const deletedColumns = tableStructure.columns
        .filter(col => !currentColumnNames.has(col.columnName))
        .map(col => ({
          columnName: col.columnName,
          dataType: col.dataType,
          typeName: col.typeName,
          columnSize: col.columnSize,
          decimalDigits: col.decimalDigits,
          nullable: col.nullable,
          columnDef: col.columnDef || null,
          remarks: col.remarks || null,
          isNew: false,
          isDeleted: true,
          originalColumnName: col.columnName,
        }));
      
      const allColumns = [...columnsToSend, ...deletedColumns];
      
      await api.post(`/object/${selectedConnectionId}/update-table-structure`, {
        originalTableName: tableStructure.tableName,
        newTableName: editingTableName !== tableStructure.tableName ? editingTableName : null,
        columns: allColumns,
        primaryKeys: editingTableStructure.primaryKeys || [],
      }, { params });
      
      message.success('表结构更新成功');
      setEditTableModalVisible(false);
      setEditingTableStructure(null);
      setEditingTableName('');
      // 重新加载表结构
      const tableNameToLoad = editingTableName && editingTableName !== tableStructure.tableName 
        ? editingTableName 
        : tableStructure.tableName;
      await loadTableStructure(tableNameToLoad);
      // 重新加载表列表
      await loadObjects();
    } catch (error: any) {
      message.error('更新表结构失败: ' + (error.response?.data?.message || error.message));
    } finally {
      setSavingTableStructure(false);
    }
  };

  const handleAddColumn = () => {
    if (!editingTableStructure) return;
    const newColumn = {
      columnName: '',
      dataType: 12, // VARCHAR
      typeName: 'VARCHAR',
      columnSize: 255,
      decimalDigits: 0,
      nullable: 1,
      remarks: '',
      columnDef: '',
      isNew: true, // 标记为新列
    };
    setEditingTableStructure({
      ...editingTableStructure,
      columns: [...editingTableStructure.columns, newColumn],
    });
  };

  const handleDeleteColumn = (index: number) => {
    if (!editingTableStructure) return;
    const newColumns = editingTableStructure.columns.filter((_, i) => i !== index);
    // 同时从主键中移除
    const deletedColumnName = editingTableStructure.columns[index].columnName;
    const newPrimaryKeys = editingTableStructure.primaryKeys.filter(pk => pk !== deletedColumnName);
    setEditingTableStructure({
      ...editingTableStructure,
      columns: newColumns,
      primaryKeys: newPrimaryKeys,
    });
  };

  const handleColumnChange = (index: number, field: string, value: any) => {
    if (!editingTableStructure) return;
    const newColumns = [...editingTableStructure.columns];
    newColumns[index] = { ...newColumns[index], [field]: value };
    setEditingTableStructure({
      ...editingTableStructure,
      columns: newColumns,
    });
  };

  // 生成DDL
  // @AI-Begin T9rKe 20261019 DSH
  // objectSchema：对象自身所属 schema（列表里已返回），优先级高于页面顶部选择的 schema，
  // 避免未选 schema 时后端按连接默认用户解析导致达梦存储过程取不到 DDL
  const generateDdl = async (objectType: string, objectName: string, objectSchema?: string) => {
    // @AI-End T9rKe 20261019 DSH
    if (!selectedConnectionId) return;
    setDdlLoading(true);
    setDdlModalVisible(true);
    setDdlEditable(false);
    try {
      const params: any = { objectType, objectName };
      // @AI-Begin T9rKi 20261019 DSH
      const effectiveSchema = objectSchema || schema;
      if (effectiveSchema) {
        params.schema = effectiveSchema;
      }
      // @AI-End T9rKi 20261019 DSH
      // @AI-Begin T9rKh 20261019 DSH
      const result: any = await api.get(`/object/${selectedConnectionId}/ddl`, { params });
      // @AI-End T9rKh 20261019 DSH
      // @AI-Begin T9rKg 20261019 DSH
      // 后端业务失败时 HTTP 仍为 200，code != 200 需按错误提示，避免弹窗只显示“暂无DDL内容”
      if (result && typeof result === 'object' && result.code && result.code !== 200) {
        throw new Error(result.message || '生成DDL失败');
      }
      // @AI-End T9rKg 20261019 DSH
      const content = (typeof result?.data === 'string' ? result.data : '') || '';
      setDdlContent(content);
      setEditedDdlContent(content);
    } catch (error: any) {
      message.error('生成DDL失败: ' + error.message);
      const errorContent = '生成DDL失败: ' + error.message;
      setDdlContent(errorContent);
      setEditedDdlContent(errorContent);
    } finally {
      setDdlLoading(false);
    }
  };

  // 执行DDL
  const executeDdl = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }

    const sqlToExecute = ddlEditable ? editedDdlContent : ddlContent;
    if (!sqlToExecute || !sqlToExecute.trim()) {
      message.warning('DDL内容为空');
      return;
    }

    setExecutingDdl(true);
    try {
      // DDL 可能执行时间较长，这里禁用前端超时（timeout: 0），由后端控制实际超时。
      // @AI-Begin w8Fk4 20261016 Claude Code
      // 修复 404：执行更新的正确端点是 /query/update（/query/execute-update 不存在）
      await api.post(
        '/query/update',
        // @AI-End w8Fk4 20261016 Claude Code
        {
          connectionId: selectedConnectionId,
          sql: sqlToExecute,
          // @AI-Begin x3Hp7 20261016 Claude Code
          // 用户已在弹窗内显式切到编辑态并点击「执行DDL」（带橙色警示），回带确认标记放行 CONFIRM 写保护
          confirmed: true,
          // @AI-End x3Hp7 20261016 Claude Code
        },
        { timeout: 0 }
      );
      message.success('DDL执行成功');
      setDdlModalVisible(false);
      // 刷新对象列表
      loadObjects();
    } catch (error: any) {
      message.error('DDL执行失败: ' + (error.response?.data?.message || error.message || '未知错误'));
    } finally {
      setExecutingDdl(false);
    }
  };

  // 复制DDL到剪贴板
  const copyDdl = async () => {
    if (!ddlContent || ddlContent.trim() === '') {
      message.warning('没有可复制的内容');
      return;
    }
    const success = await copyToClipboard(ddlContent);
    if (success) {
      message.success('DDL已复制到剪贴板');
    } else {
      message.error('复制失败，请手动复制');
    }
  };

  // 导出选中表的结构
  const handleExportTables = async () => {
    if (!selectedConnectionId || selectedTableRows.length === 0) {
      message.warning('请先选择要导出的表');
      return;
    }

    // 获取选中的表信息（从原始tables列表获取，以确保包含完整的schema等信息）
    const selectedTables = tables.filter(table => 
      selectedTableRows.includes(table.tableName || '')
    );

    if (selectedTables.length === 0) {
      message.warning('未找到选中的表');
      return;
    }

    // 构建导出请求
    const request: TableExportRequest = {
      tables: selectedTables.map(table => ({
        schema: table.schema,
        tableName: table.tableName || '',
      } as TableExportInfo)),
    };

    // 显示进度Modal
    setExportProgressVisible(true);
    setExportProgress({ current: 0, total: selectedTables.length, percentage: 0, currentTable: '' });

    try {
      const token = localStorage.getItem('token');
      // @AI-Begin j3Cv7 20260918 Claude Code
      const url = `${API_BASE_URL}/object/${selectedConnectionId}/export-tables/stream`;
      // @AI-End j3Cv7 20260918 Claude Code
      
      const response = await fetch(url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': token ? `Bearer ${token}` : '',
        },
        body: JSON.stringify(request),
      });

      if (!response.ok) {
        throw new Error(`HTTP error! status: ${response.status}`);
      }

      const reader = response.body?.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      if (!reader) {
        throw new Error('无法读取响应流');
      }

      console.log('开始读取SSE流...');

      while (true) {
        const { done, value } = await reader.read();
        
        if (value) {
          buffer += decoder.decode(value, { stream: true });
          console.log('收到SSE数据块，缓冲区长度:', buffer.length, '缓冲区内容预览:', buffer.substring(0, 200));
        }
        
        // 按空行分割SSE消息（SSE格式：event: xxx\ndata: {...}\n\n）
        let messageEnd;
        while ((messageEnd = buffer.indexOf('\n\n')) !== -1) {
          const sseMessage = buffer.substring(0, messageEnd);
          buffer = buffer.substring(messageEnd + 2);
          
          console.log('解析SSE消息块:', sseMessage.substring(0, 200));
          
          // 解析SSE消息
          let dataLine = '';
          const lines = sseMessage.split('\n');
          for (const line of lines) {
            const trimmedLine = line.trim();
            if (trimmedLine.startsWith('data: ')) {
              dataLine = trimmedLine.substring(6);
              break;
            } else if (trimmedLine.startsWith('data:')) {
              // 兼容没有空格的情况
              dataLine = trimmedLine.substring(5).trim();
              break;
            }
          }
          
          if (dataLine) {
            try {
              console.log('解析SSE数据:', dataLine);
              const data: TableExportProgressMessage = JSON.parse(dataLine);
              console.log('解析后的数据:', data);
              
              if (data.type === 'progress') {
                setExportProgress({
                  current: data.current || 0,
                  total: data.total || 0,
                  percentage: data.percentage || 0,
                  currentTable: data.tableName || '',
                });
              } else if (data.type === 'complete') {
                setExportProgress({
                  current: data.total || 0,
                  total: data.total || 0,
                  percentage: 100,
                  currentTable: '',
                });
                
                // 触发文件下载
                if (data.downloadUrl) {
                  // @AI-Begin a8Bn4 20260918 Claude Code
                  // 服务端可能下发 /api/... 或 context 内 /object/...，两种都统一补上子路径前缀
                  const downloadUrl = data.downloadUrl.startsWith('/api')
                    ? BASE_PATH + data.downloadUrl
                    : `${API_BASE_URL}` + data.downloadUrl;
                  // @AI-End a8Bn4 20260918 Claude Code
                  fetch(downloadUrl, {
                    headers: {
                      'Authorization': token ? `Bearer ${token}` : '',
                    },
                  })
                  .then(res => res.blob())
                  .then(blob => {
                    const url = window.URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.href = url;
                    a.download = `table-structure-export-${data.fileId || Date.now()}.xlsx`;
                    document.body.appendChild(a);
                    a.click();
                    window.URL.revokeObjectURL(url);
                    document.body.removeChild(a);
                    message.success('导出完成，文件下载已开始');
                  })
                  .catch(err => {
                    console.error('下载文件失败:', err);
                    message.error('下载文件失败，请手动下载');
                  });
                }
                
                // 延迟关闭Modal
                setTimeout(() => {
                  setExportProgressVisible(false);
                  setSelectedTableRows([]);
                }, 1000);
              } else if (data.type === 'error') {
                message.error('导出失败: ' + (data.message || '未知错误'));
                setExportProgressVisible(false);
              }
            } catch (e) {
              console.error('解析SSE消息失败:', e, '原始数据:', dataLine);
            }
          } else {
            console.warn('SSE消息中没有找到data行，消息内容:', sseMessage);
          }
        }
        
        if (done) {
          console.log('SSE流读取完成，剩余缓冲区长度:', buffer.length);
          
          // 处理流结束时剩余的buffer数据（可能最后一条消息没有\n\n结尾）
          if (buffer.trim()) {
            console.log('处理流结束时的剩余数据:', buffer.substring(0, 200));
            let dataLine = '';
            const lines = buffer.split('\n');
            for (const line of lines) {
              const trimmedLine = line.trim();
              if (trimmedLine.startsWith('data: ')) {
                dataLine = trimmedLine.substring(6);
                break;
              } else if (trimmedLine.startsWith('data:')) {
                dataLine = trimmedLine.substring(5).trim();
                break;
              }
            }
            
            if (dataLine) {
              try {
                console.log('解析流结束时的SSE数据:', dataLine);
                const data: TableExportProgressMessage = JSON.parse(dataLine);
                console.log('解析后的数据:', data);
                
                if (data.type === 'progress') {
                  setExportProgress({
                    current: data.current || 0,
                    total: data.total || 0,
                    percentage: data.percentage || 0,
                    currentTable: data.tableName || '',
                  });
                } else if (data.type === 'complete') {
                  setExportProgress({
                    current: data.total || 0,
                    total: data.total || 0,
                    percentage: 100,
                    currentTable: '',
                  });
                  
                  // 触发文件下载
                  if (data.downloadUrl) {
                    // @AI-Begin s5Df9 20260918 Claude Code
                    const downloadUrl = `${API_BASE_URL}` + data.downloadUrl;
                    // @AI-End s5Df9 20260918 Claude Code
                    fetch(downloadUrl, {
                      headers: {
                        'Authorization': token ? `Bearer ${token}` : '',
                      },
                    })
                    .then(res => res.blob())
                    .then(blob => {
                      const url = window.URL.createObjectURL(blob);
                      const a = document.createElement('a');
                      a.href = url;
                      a.download = `table-structure-export-${data.fileId || Date.now()}.xlsx`;
                      document.body.appendChild(a);
                      a.click();
                      window.URL.revokeObjectURL(url);
                      document.body.removeChild(a);
                      message.success('导出完成，文件下载已开始');
                    })
                    .catch(err => {
                      console.error('下载文件失败:', err);
                      message.error('下载文件失败，请手动下载');
                    });
                  }
                  
                  // 延迟关闭Modal
                  setTimeout(() => {
                    setExportProgressVisible(false);
                    setSelectedTableRows([]);
                  }, 1000);
                } else if (data.type === 'error') {
                  message.error('导出失败: ' + (data.message || '未知错误'));
                  setExportProgressVisible(false);
                }
              } catch (e) {
                console.error('解析流结束时的SSE消息失败:', e, '原始数据:', dataLine);
              }
            } else {
              console.warn('流结束时的剩余数据中没有找到data行');
            }
          }
          break;
        }
      }
    } catch (error: any) {
      console.error('导出失败:', error);
      message.error('导出失败: ' + (error.message || '未知错误'));
      setExportProgressVisible(false);
    }
  };

  // 搜索过滤函数
  const filterObjects = (objects: DatabaseObject[], searchText: string, searchFields: string[]) => {
    if (!searchText) return objects;
    const lowerSearchText = searchText.toLowerCase();
    return objects.filter(obj => {
      return searchFields.some(field => {
        const value = obj[field];
        return value && String(value).toLowerCase().includes(lowerSearchText);
      });
    });
  };

  const tableColumns = [
    { title: '表名', dataIndex: 'tableName', key: 'tableName' },
    { title: '类型', dataIndex: 'tableType', key: 'tableType' },
    { title: 'Schema', dataIndex: 'schema', key: 'schema' },
    { title: '备注', dataIndex: 'remarks', key: 'remarks' },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: DatabaseObject) => (
        <Button
          type="link"
          size="small"
          icon={<FileTextOutlined />}
          onClick={(e) => {
            e.stopPropagation();
            generateDdl('table', record.tableName || '');
          }}
        >
          DDL
        </Button>
      ),
    },
  ];

  const viewColumns = [
    { title: '视图名', dataIndex: 'viewName', key: 'viewName' },
    { title: 'Schema', dataIndex: 'schema', key: 'schema' },
    { title: '备注', dataIndex: 'remarks', key: 'remarks' },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: DatabaseObject) => (
        <Button
          type="link"
          size="small"
          icon={<FileTextOutlined />}
          onClick={() => generateDdl('view', record.viewName || '')}
        >
          DDL
        </Button>
      ),
    },
  ];

  const indexColumns = [
    { title: '索引名', dataIndex: 'indexName', key: 'indexName' },
    { title: '表名', dataIndex: 'tableName', key: 'tableName' },
    { title: '列名', dataIndex: 'columnName', key: 'columnName' },
    { title: '唯一', dataIndex: 'nonUnique', key: 'nonUnique', render: (v: boolean) => v ? '否' : '是' },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: DatabaseObject) => (
        <Button
          type="link"
          size="small"
          icon={<FileTextOutlined />}
          onClick={() => generateDdl('index', record.indexName || '')}
        >
          DDL
        </Button>
      ),
    },
  ];

  const synonymColumns = [
    { title: '同义词名', dataIndex: 'synonymName', key: 'synonymName' },
    { title: '表所有者', dataIndex: 'tableOwner', key: 'tableOwner' },
    { title: '表名', dataIndex: 'tableName', key: 'tableName' },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: DatabaseObject) => (
        <Button
          type="link"
          size="small"
          icon={<FileTextOutlined />}
          onClick={() => generateDdl('synonym', record.synonymName || '')}
        >
          DDL
        </Button>
      ),
    },
  ];

  const procedureColumns = [
    { title: '存储过程名', dataIndex: 'procedureName', key: 'procedureName' },
    { title: 'Schema', dataIndex: 'schema', key: 'schema' },
    { title: '类型', dataIndex: 'procedureType', key: 'procedureType' },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: DatabaseObject) => (
        <Button
          type="link"
          size="small"
          icon={<FileTextOutlined />}
          onClick={() => {
            // @AI-Begin T9rKe 20261019 DSH
            generateDdl('procedure', record.procedureName || '', record.schema);
            // @AI-End T9rKe 20261019 DSH
          }}
        >
          DDL
        </Button>
      ),
    },
  ];

  const triggerColumns = [
    { title: '触发器名', dataIndex: 'triggerName', key: 'triggerName' },
    { title: '类型', dataIndex: 'triggerType', key: 'triggerType' },
    { title: '表名', dataIndex: 'tableName', key: 'tableName' },
    { title: '状态', dataIndex: 'status', key: 'status' },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: DatabaseObject) => (
        <Button
          type="link"
          size="small"
          icon={<FileTextOutlined />}
          onClick={() => generateDdl('trigger', record.triggerName || '')}
        >
          DDL
        </Button>
      ),
    },
  ];

  const sequenceColumns = [
    { title: '序列名', dataIndex: 'sequenceName', key: 'sequenceName' },
    { title: 'Schema', dataIndex: 'schema', key: 'schema' },
    { title: '最小值', dataIndex: 'minValue', key: 'minValue' },
    { title: '最大值', dataIndex: 'maxValue', key: 'maxValue' },
    { title: '增量', dataIndex: 'incrementBy', key: 'incrementBy' },
    { title: '是否循环', dataIndex: 'cycleFlag', key: 'cycleFlag', render: (v: string) => v === 'Y' || v === 'YES' ? '是' : '否' },
    { title: '缓存大小', dataIndex: 'cacheSize', key: 'cacheSize' },
    { title: '当前值', dataIndex: 'lastNumber', key: 'lastNumber' },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: DatabaseObject) => (
        <Button
          type="link"
          size="small"
          icon={<FileTextOutlined />}
          onClick={() => generateDdl('sequence', record.sequenceName || '')}
        >
          DDL
        </Button>
      ),
    },
  ];

  const structureColumns = [
    { title: '列名', dataIndex: 'columnName', key: 'columnName' },
    { title: '数据类型', dataIndex: 'typeName', key: 'typeName' },
    { title: '长度', dataIndex: 'columnSize', key: 'columnSize' },
    { title: '小数位', dataIndex: 'decimalDigits', key: 'decimalDigits' },
    { title: '可空', dataIndex: 'nullable', key: 'nullable', render: (v: number) => v === 1 ? '是' : '否' },
    { title: '默认值', dataIndex: 'columnDef', key: 'columnDef' },
    { title: '备注', dataIndex: 'remarks', key: 'remarks' },
  ];

  // 使用useMemo计算过滤后的数据
  const filteredTables = useMemo(() => 
    filterObjects(tables, searchTexts['tables'] || '', ['tableName', 'schema', 'remarks']),
    [tables, searchTexts['tables']]
  );
  const filteredViews = useMemo(() => 
    filterObjects(views, searchTexts['views'] || '', ['viewName', 'schema', 'remarks']),
    [views, searchTexts['views']]
  );
  const filteredIndexes = useMemo(() => 
    filterObjects(indexes, searchTexts['indexes'] || '', ['indexName', 'tableName', 'columnName']),
    [indexes, searchTexts['indexes']]
  );
  const filteredSynonyms = useMemo(() => 
    filterObjects(synonyms, searchTexts['synonyms'] || '', ['synonymName', 'tableOwner', 'tableName']),
    [synonyms, searchTexts['synonyms']]
  );
  const filteredProcedures = useMemo(() => 
    filterObjects(procedures, searchTexts['procedures'] || '', ['procedureName', 'schema']),
    [procedures, searchTexts['procedures']]
  );
  const filteredTriggers = useMemo(() => 
    filterObjects(triggers, searchTexts['triggers'] || '', ['triggerName', 'tableName', 'triggerType', 'status']),
    [triggers, searchTexts['triggers']]
  );
  const filteredSequences = useMemo(() => 
    filterObjects(sequences, searchTexts['sequences'] || '', ['sequenceName', 'schema']),
    [sequences, searchTexts['sequences']]
  );

  // 根据数据库类型动态生成标签页
  const getTabItems = () => {
    if (!selectedConnection) return [];
    
    const dbType = selectedConnection.databaseType;
    const supportedObjects = SUPPORTED_OBJECTS[dbType] || [];
    
    // Redis 特殊处理
    if (dbType === 'redis') {
      return [
        {
          key: 'redis-info',
          label: 'Redis 信息',
          children: (
            <div style={{ padding: '20px', textAlign: 'center', color: '#999' }}>
              <p>Redis 数据库不支持传统关系型数据库对象</p>
              <p>请使用 SQL 查询编辑器执行 Redis 命令</p>
            </div>
          ),
        },
      ];
    }
    
    const items: any[] = [];
    
    if (supportedObjects.includes('tables')) {
      items.push({
        key: 'tables',
        label: '表',
        children: (
          <div>
            <Space style={{ marginBottom: 16, width: '100%', justifyContent: 'space-between' }}>
              <Input
                placeholder="搜索表名、Schema或备注"
                prefix={<SearchOutlined />}
                value={searchTexts['tables'] || ''}
                onChange={(e) => setSearchTexts({ ...searchTexts, tables: e.target.value })}
                style={{ width: 300 }}
                allowClear
              />
              <Button
                type="primary"
                icon={<DownloadOutlined />}
                onClick={handleExportTables}
                disabled={selectedTableRows.length === 0}
              >
                导出选中表 ({selectedTableRows.length})
              </Button>
            </Space>
            <Table
              columns={tableColumns}
              dataSource={filteredTables}
              rowKey="tableName"
              loading={loading}
              rowSelection={{
                selectedRowKeys: selectedTableRows,
                onChange: (selectedKeys) => setSelectedTableRows(selectedKeys),
              }}
              onRow={(record) => ({
                onClick: () => record.tableName && loadTableStructure(record.tableName),
                style: { cursor: 'pointer' },
              })}
            />
          </div>
        ),
      });
    }
    
    if (supportedObjects.includes('views')) {
      items.push({
        key: 'views',
        label: '视图',
        children: (
          <div>
            <Input
              placeholder="搜索视图名、Schema或备注"
              prefix={<SearchOutlined />}
              value={searchTexts['views'] || ''}
              onChange={(e) => setSearchTexts({ ...searchTexts, views: e.target.value })}
              style={{ marginBottom: 16 }}
              allowClear
            />
            <Table
              columns={viewColumns}
              dataSource={filteredViews}
              rowKey="viewName"
              loading={loading}
            />
          </div>
        ),
      });
    }
    
    if (supportedObjects.includes('indexes')) {
      items.push({
        key: 'indexes',
        label: '索引',
        children: (
          <div>
            <Input
              placeholder="搜索索引名、表名或列名"
              prefix={<SearchOutlined />}
              value={searchTexts['indexes'] || ''}
              onChange={(e) => setSearchTexts({ ...searchTexts, indexes: e.target.value })}
              style={{ marginBottom: 16 }}
              allowClear
            />
            <Table
              columns={indexColumns}
              dataSource={filteredIndexes}
              rowKey={(record, index) => `${record.indexName}-${index}`}
              loading={loading}
            />
          </div>
        ),
      });
    }
    
    if (supportedObjects.includes('synonyms')) {
      items.push({
        key: 'synonyms',
        label: '同义词',
        children: (
          <div>
            <Input
              placeholder="搜索同义词名、表所有者或表名"
              prefix={<SearchOutlined />}
              value={searchTexts['synonyms'] || ''}
              onChange={(e) => setSearchTexts({ ...searchTexts, synonyms: e.target.value })}
              style={{ marginBottom: 16 }}
              allowClear
            />
            <Table
              columns={synonymColumns}
              dataSource={filteredSynonyms}
              rowKey="synonymName"
              loading={loading}
            />
          </div>
        ),
      });
    }
    
    if (supportedObjects.includes('procedures')) {
      items.push({
        key: 'procedures',
        label: '存储过程',
        children: (
          <div>
            <Input
              placeholder="搜索存储过程名或Schema"
              prefix={<SearchOutlined />}
              value={searchTexts['procedures'] || ''}
              onChange={(e) => setSearchTexts({ ...searchTexts, procedures: e.target.value })}
              style={{ marginBottom: 16 }}
              allowClear
            />
            <Table
              columns={procedureColumns}
              dataSource={filteredProcedures}
              rowKey="procedureName"
              loading={loading}
            />
          </div>
        ),
      });
    }
    
    if (supportedObjects.includes('triggers')) {
      items.push({
        key: 'triggers',
        label: '触发器',
        children: (
          <div>
            <Input
              placeholder="搜索触发器名、表名、类型或状态"
              prefix={<SearchOutlined />}
              value={searchTexts['triggers'] || ''}
              onChange={(e) => setSearchTexts({ ...searchTexts, triggers: e.target.value })}
              style={{ marginBottom: 16 }}
              allowClear
            />
            <Table
              columns={triggerColumns}
              dataSource={filteredTriggers}
              rowKey="triggerName"
              loading={loading}
            />
          </div>
        ),
      });
    }
    
    if (supportedObjects.includes('sequences')) {
      items.push({
        key: 'sequences',
        label: '序列',
        children: (
          <div>
            <Input
              placeholder="搜索序列名或Schema"
              prefix={<SearchOutlined />}
              value={searchTexts['sequences'] || ''}
              onChange={(e) => setSearchTexts({ ...searchTexts, sequences: e.target.value })}
              style={{ marginBottom: 16 }}
              allowClear
            />
            <Table
              columns={sequenceColumns}
              dataSource={filteredSequences}
              rowKey="sequenceName"
              loading={loading}
            />
          </div>
        ),
      });
    }
    
    return items;
  };

  return (
    <div>
      <Card style={{ marginBottom: 16 }}>
        <Space>
          <span>选择连接:</span>
          <Select
            style={{ width: 200 }}
            placeholder="请选择连接"
            value={selectedConnectionId}
            onChange={setSelectedConnectionId}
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
          >
            {connections.map((conn) => (
              <Select.Option key={conn.id} value={conn.id}>
                {conn.name} ({conn.databaseType})
              </Select.Option>
            ))}
          </Select>
          <span>Schema:</span>
          <Select
            style={{ width: 200 }}
            placeholder="请选择 Schema（可选）"
            value={schema || undefined}
            onChange={setSchema}
            allowClear
            loading={schemasLoading}
            showSearch
            filterOption={(input, option) =>
              (option?.label ?? '').toLowerCase().includes(input.toLowerCase())
            }
            options={schemas.map(s => ({ label: s, value: s }))}
          />
          <Button onClick={() => loadObjects()}>刷新</Button>
        </Space>
      </Card>

      {selectedConnectionId && selectedConnection && (
        <>
          <Card title="数据库对象" style={{ marginBottom: 16 }}>
            <Tabs items={getTabItems()} />
          </Card>

          {tableStructure && selectedConnection?.databaseType !== 'redis' && (
            <Card 
              title={`表结构: ${tableStructure.tableName}`}
              extra={
                canExecuteUpdate ? (
                  <Button
                    type="primary"
                    icon={<EditOutlined />}
                    onClick={() => {
                      setEditingTableStructure(JSON.parse(JSON.stringify(tableStructure)));
                      setEditingTableName(tableStructure.tableName);
                      setEditTableModalVisible(true);
                    }}
                  >
                    编辑表结构
                  </Button>
                ) : null
              }
            >
              <Tabs
                items={[
                  {
                    key: 'columns',
                    label: '列信息',
                    children: (
                      <div>
                        <div style={{ marginBottom: 16 }}>
                          <strong>主键:</strong>{' '}
                          {tableStructure.primaryKeys && tableStructure.primaryKeys.length > 0 ? (
                            tableStructure.primaryKeys.map((pk, idx) => (
                              <Tag key={idx} color="blue" style={{ marginLeft: 8 }}>
                                {pk}
                              </Tag>
                            ))
                          ) : (
                            <span style={{ color: '#999' }}>无</span>
                          )}
                        </div>
                        <Table
                          columns={structureColumns}
                          dataSource={tableStructure.columns}
                          rowKey="columnName"
                          pagination={false}
                        />
                      </div>
                    ),
                  },
                  {
                    key: 'indexes',
                    label: `索引 (${tableStructure.indexes?.length || 0})`,
                    children: tableStructure.indexes && tableStructure.indexes.length > 0 ? (
                      <Table
                        columns={[
                          { title: '索引名', dataIndex: 'indexName', key: 'indexName' },
                          {
                            title: '唯一',
                            dataIndex: 'nonUnique',
                            key: 'nonUnique',
                            render: (v: boolean) => (
                              <Tag color={v ? 'default' : 'green'}>{v ? '否' : '是'}</Tag>
                            ),
                          },
                          {
                            title: '列',
                            dataIndex: 'columns',
                            key: 'columns',
                            render: (columns: string[]) => (
                              <Space>
                                {columns.map((col, idx) => (
                                  <Tag key={idx}>{col}</Tag>
                                ))}
                              </Space>
                            ),
                          },
                        ]}
                        dataSource={tableStructure.indexes}
                        rowKey="indexName"
                        pagination={false}
                      />
                    ) : (
                      <div style={{ textAlign: 'center', padding: '40px', color: '#999' }}>
                        暂无索引
                      </div>
                    ),
                  },
                  {
                    key: 'checkConstraints',
                    label: `检查约束 (${tableStructure.checkConstraints?.length || 0})`,
                    children: tableStructure.checkConstraints && tableStructure.checkConstraints.length > 0 ? (
                      <Table
                        columns={[
                          { title: '约束名', dataIndex: 'constraintName', key: 'constraintName' },
                          {
                            title: '检查条件',
                            dataIndex: 'checkCondition',
                            key: 'checkCondition',
                            render: (text: string) => (
                              <code style={{ background: '#f5f5f5', padding: '2px 6px', borderRadius: '2px' }}>
                                {text}
                              </code>
                            ),
                          },
                        ]}
                        dataSource={tableStructure.checkConstraints}
                        rowKey="constraintName"
                        pagination={false}
                      />
                    ) : (
                      <div style={{ textAlign: 'center', padding: '40px', color: '#999' }}>
                        暂无检查约束
                      </div>
                    ),
                  },
                  {
                    key: 'triggers',
                    label: `触发器 (${tableStructure.triggers?.length || 0})`,
                    children: tableStructure.triggers && tableStructure.triggers.length > 0 ? (
                      <Table
                        columns={[
                          { title: '触发器名', dataIndex: 'triggerName', key: 'triggerName' },
                          {
                            title: '类型',
                            dataIndex: 'triggerType',
                            key: 'triggerType',
                            render: (text: string) => text || '-',
                          },
                          {
                            title: '触发事件',
                            dataIndex: 'triggeringEvent',
                            key: 'triggeringEvent',
                            render: (text: string) => text || '-',
                          },
                          {
                            title: '状态',
                            dataIndex: 'status',
                            key: 'status',
                            render: (status: string) => {
                              if (!status) return '-';
                              const upperStatus = status.toUpperCase();
                              const color = upperStatus === 'ENABLED' || upperStatus === 'VALID' ? 'green' : 'red';
                              return <Tag color={color}>{status}</Tag>;
                            },
                          },
                          {
                            title: '执行时机',
                            dataIndex: 'actionTiming',
                            key: 'actionTiming',
                            render: (text: string) => text || '-',
                          },
                        ]}
                        dataSource={tableStructure.triggers}
                        rowKey="triggerName"
                        pagination={false}
                        expandable={{
                          expandedRowRender: (record) => (
                            <div style={{ padding: '16px', background: '#fafafa' }}>
                              <Descriptions column={1} size="small">
                                <Descriptions.Item label="触发器名">
                                  {record.triggerName}
                                </Descriptions.Item>
                                {record.triggerType && (
                                  <Descriptions.Item label="类型">
                                    {record.triggerType}
                                  </Descriptions.Item>
                                )}
                                {record.triggeringEvent && (
                                  <Descriptions.Item label="触发事件">
                                    {record.triggeringEvent}
                                  </Descriptions.Item>
                                )}
                                {record.actionTiming && (
                                  <Descriptions.Item label="执行时机">
                                    {record.actionTiming}
                                  </Descriptions.Item>
                                )}
                                {record.status && (
                                  <Descriptions.Item label="状态">
                                    <Tag
                                      color={
                                        record.status.toUpperCase() === 'ENABLED' ||
                                        record.status.toUpperCase() === 'VALID'
                                          ? 'green'
                                          : 'red'
                                      }
                                    >
                                      {record.status}
                                    </Tag>
                                  </Descriptions.Item>
                                )}
                                {record.actionStatement && (
                                  <Descriptions.Item label="执行语句">
                                    <pre
                                      style={{
                                        background: '#f5f5f5',
                                        padding: '8px',
                                        borderRadius: '4px',
                                        fontSize: '12px',
                                        maxHeight: '200px',
                                        overflow: 'auto',
                                      }}
                                    >
                                      {record.actionStatement}
                                    </pre>
                                  </Descriptions.Item>
                                )}
                              </Descriptions>
                            </div>
                          ),
                        }}
                      />
                    ) : (
                      <div style={{ textAlign: 'center', padding: '40px', color: '#999' }}>
                        暂无触发器
                      </div>
                    ),
                  },
                ]}
              />
            </Card>
          )}
        </>
      )}

      <Modal
        title="DDL 脚本"
        open={ddlModalVisible}
        onCancel={() => {
          setDdlModalVisible(false);
          setDdlEditable(false);
          setEditedDdlContent('');
        }}
        width={900}
        footer={[
          <Space key="footer" style={{ width: '100%', justifyContent: 'space-between' }}>
            <Space>
              {canExecuteUpdate && (
                <Switch
                  checked={ddlEditable}
                  onChange={(checked) => {
                    setDdlEditable(checked);
                    if (checked) {
                      setEditedDdlContent(ddlContent);
                    } else {
                      setEditedDdlContent('');
                    }
                  }}
                  checkedChildren="编辑模式"
                  unCheckedChildren="查看模式"
                />
              )}
            </Space>
            <Space>
              <Button key="copy" icon={<CopyOutlined />} onClick={copyDdl}>
                复制
              </Button>
              {canExecuteUpdate && ddlEditable && (
                <Button
                  key="execute"
                  type="primary"
                  icon={<PlayCircleOutlined />}
                  onClick={executeDdl}
                  loading={executingDdl}
                  danger
                >
                  执行DDL
                </Button>
              )}
              <Button key="close" onClick={() => {
                setDdlModalVisible(false);
                setDdlEditable(false);
                setEditedDdlContent('');
              }}>
                关闭
              </Button>
            </Space>
          </Space>,
        ]}
      >
        <div style={{ marginBottom: 16 }}>
          {canExecuteUpdate && (
            <div style={{ marginBottom: 12 }}>
              <Space>
                <span>编辑模式：</span>
                <Switch
                  checked={ddlEditable}
                  onChange={(checked) => {
                    setDdlEditable(checked);
                    if (checked) {
                      setEditedDdlContent(ddlContent);
                    } else {
                      setEditedDdlContent('');
                    }
                  }}
                  checkedChildren="开启"
                  unCheckedChildren="关闭"
                />
                {ddlEditable && (
                  <Tag color="warning">警告：执行DDL将直接修改数据库对象，请谨慎操作！</Tag>
                )}
              </Space>
            </div>
          )}
        </div>
        <div style={{ maxHeight: '500px', overflow: 'auto' }}>
          {ddlLoading ? (
            <div style={{ textAlign: 'center', padding: '20px' }}>加载中...</div>
          ) : ddlEditable ? (
            <Input.TextArea
              value={editedDdlContent}
              onChange={(e) => setEditedDdlContent(e.target.value)}
              rows={15}
              style={{
                fontFamily: 'monospace',
                fontSize: '12px',
                lineHeight: '1.5',
              }}
              placeholder="请输入或修改DDL语句"
            />
          ) : (
            <pre style={{ 
              background: '#f5f5f5', 
              padding: '16px', 
              borderRadius: '4px',
              whiteSpace: 'pre-wrap',
              wordBreak: 'break-word',
              fontFamily: 'monospace',
              fontSize: '12px',
              lineHeight: '1.5',
            }}>
              {ddlContent || '暂无DDL内容'}
            </pre>
          )}
        </div>
      </Modal>

      <Modal
        title="导出表结构"
        open={exportProgressVisible}
        closable={false}
        maskClosable={false}
        footer={null}
        width={500}
      >
        <div style={{ padding: '20px 0' }}>
          <Progress 
            percent={exportProgress.percentage} 
            status={exportProgress.percentage === 100 ? 'success' : 'active'}
            format={() => `${exportProgress.current} / ${exportProgress.total}`}
          />
          {exportProgress.currentTable && (
            <div style={{ marginTop: 16, textAlign: 'center', color: '#666' }}>
              正在处理: {exportProgress.currentTable}
            </div>
          )}
          {exportProgress.percentage === 100 && (
            <div style={{ marginTop: 16, textAlign: 'center', color: '#52c41a' }}>
              导出完成，文件下载已开始
            </div>
          )}
        </div>
      </Modal>

      <Modal
        title="编辑表结构"
        open={editTableModalVisible}
        onCancel={() => {
          setEditTableModalVisible(false);
          setEditingTableStructure(null);
          setEditingTableName('');
        }}
        width={1000}
        footer={[
          <Button key="cancel" onClick={() => {
            setEditTableModalVisible(false);
            setEditingTableStructure(null);
            setEditingTableName('');
          }}>
            取消
          </Button>,
          <Button
            key="save"
            type="primary"
            onClick={handleSaveTableStructure}
            loading={savingTableStructure}
          >
            保存
          </Button>,
        ]}
      >
        {editingTableStructure && (
          <div>
            <div style={{ marginBottom: 16 }}>
              <label style={{ display: 'block', marginBottom: 8 }}>表名:</label>
              <Input
                value={editingTableName}
                onChange={(e) => setEditingTableName(e.target.value)}
                placeholder="请输入表名"
              />
            </div>
            <div style={{ marginBottom: 16 }}>
              <Space style={{ marginBottom: 8 }}>
                <strong>主键:</strong>
                {editingTableStructure.primaryKeys && editingTableStructure.primaryKeys.length > 0 ? (
                  editingTableStructure.primaryKeys.map((pk, idx) => (
                    <Tag key={idx} color="blue" closable onClose={() => {
                      const newPrimaryKeys = editingTableStructure.primaryKeys.filter((_, i) => i !== idx);
                      setEditingTableStructure({ ...editingTableStructure, primaryKeys: newPrimaryKeys });
                    }}>
                      {pk}
                    </Tag>
                  ))
                ) : (
                  <span style={{ color: '#999' }}>无</span>
                )}
              </Space>
            </div>
            <div style={{ marginBottom: 16 }}>
              <Button type="dashed" icon={<PlusOutlined />} onClick={handleAddColumn} block>
                添加列
              </Button>
            </div>
            <Table
              columns={[
                {
                  title: '列名',
                  dataIndex: 'columnName',
                  key: 'columnName',
                  render: (text: string, record: any, index: number) => (
                    <Input
                      value={text}
                      onChange={(e) => handleColumnChange(index, 'columnName', e.target.value)}
                      placeholder="列名"
                    />
                  ),
                },
                {
                  title: '数据类型',
                  dataIndex: 'typeName',
                  key: 'typeName',
                  width: 150,
                  render: (text: string, record: any, index: number) => {
                    const commonTypes = ['VARCHAR', 'CHAR', 'NUMBER', 'INTEGER', 'BIGINT', 'DECIMAL', 'DATE', 'TIMESTAMP', 'CLOB', 'BLOB'];
                    return (
                      <Select
                        value={text}
                        onChange={(value) => handleColumnChange(index, 'typeName', value)}
                        style={{ width: '100%' }}
                        showSearch
                        placeholder="数据类型"
                      >
                        {commonTypes.map(type => (
                          <Select.Option key={type} value={type}>{type}</Select.Option>
                        ))}
                      </Select>
                    );
                  },
                },
                {
                  title: '长度',
                  dataIndex: 'columnSize',
                  key: 'columnSize',
                  width: 100,
                  render: (text: number, record: any, index: number) => (
                    <Input
                      type="number"
                      value={text}
                      onChange={(e) => handleColumnChange(index, 'columnSize', parseInt(e.target.value) || 0)}
                      placeholder="长度"
                    />
                  ),
                },
                {
                  title: '小数位',
                  dataIndex: 'decimalDigits',
                  key: 'decimalDigits',
                  width: 100,
                  render: (text: number, record: any, index: number) => (
                    <Input
                      type="number"
                      value={text}
                      onChange={(e) => handleColumnChange(index, 'decimalDigits', parseInt(e.target.value) || 0)}
                      placeholder="小数位"
                    />
                  ),
                },
                {
                  title: '可空',
                  dataIndex: 'nullable',
                  key: 'nullable',
                  width: 80,
                  render: (value: number, record: any, index: number) => (
                    <Select
                      value={value}
                      onChange={(val) => handleColumnChange(index, 'nullable', val)}
                      style={{ width: '100%' }}
                    >
                      <Select.Option value={1}>是</Select.Option>
                      <Select.Option value={0}>否</Select.Option>
                    </Select>
                  ),
                },
                {
                  title: '默认值',
                  dataIndex: 'columnDef',
                  key: 'columnDef',
                  render: (text: string, record: any, index: number) => (
                    <Input
                      value={text || ''}
                      onChange={(e) => handleColumnChange(index, 'columnDef', e.target.value)}
                      placeholder="默认值"
                    />
                  ),
                },
                {
                  title: '备注',
                  dataIndex: 'remarks',
                  key: 'remarks',
                  render: (text: string, record: any, index: number) => (
                    <Input
                      value={text || ''}
                      onChange={(e) => handleColumnChange(index, 'remarks', e.target.value)}
                      placeholder="备注"
                    />
                  ),
                },
                {
                  title: '主键',
                  key: 'primaryKey',
                  width: 80,
                  render: (_: any, record: any) => (
                    <Switch
                      checked={editingTableStructure.primaryKeys.includes(record.columnName)}
                      onChange={(checked) => {
                        const newPrimaryKeys = checked
                          ? [...editingTableStructure.primaryKeys, record.columnName]
                          : editingTableStructure.primaryKeys.filter(pk => pk !== record.columnName);
                        setEditingTableStructure({ ...editingTableStructure, primaryKeys: newPrimaryKeys });
                      }}
                    />
                  ),
                },
                {
                  title: '操作',
                  key: 'action',
                  width: 80,
                  render: (_: any, record: any, index: number) => (
                    <Popconfirm
                      title="确定删除此列吗？"
                      onConfirm={() => handleDeleteColumn(index)}
                    >
                      <Button type="link" danger icon={<DeleteOutlined />} size="small">
                        删除
                      </Button>
                    </Popconfirm>
                  ),
                },
              ]}
              dataSource={editingTableStructure.columns}
              rowKey={(record, index) => `column-${index}`}
              pagination={false}
              size="small"
            />
          </div>
        )}
      </Modal>
    </div>
  );
};

export default DatabaseExplorer;

