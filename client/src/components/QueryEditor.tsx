import React, { useState, useEffect, useMemo, useRef } from 'react';
import {
  Card,
  Select,
  Input,
  Button,
  Table,
  Space,
  message,
  Switch,
  Modal,
  Form,
  InputNumber,
  Tooltip,
  Tag,
  Tabs,
} from 'antd';
import type { SortOrder } from 'antd/es/table/interface';
import {
  PlayCircleOutlined,
  SaveOutlined,
  RollbackOutlined,
  CheckCircleOutlined,
  DownloadOutlined,
  SearchOutlined,
  FilterOutlined,
} from '@ant-design/icons';
import api from '../utils/api';
import { ConnectionConfig, QueryResult } from '../types';
import EditableTable from './EditableTable';
import SqlEditor from './SqlEditor';
import { useAuth } from '../contexts/AuthContext';

const { TextArea } = Input;

const QueryEditor: React.FC = () => {
  const { hasAnyRole } = useAuth();
  const canExecuteUpdate = hasAnyRole(['ADMIN', 'EXECUTE']);
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [selectedConnection, setSelectedConnection] = useState<ConnectionConfig | undefined>();
  const [sql, setSql] = useState<string>('');
  const [queryResults, setQueryResults] = useState<Array<{ sql: string; result: QueryResult | null; error?: string }>>([]);
  const [activeTab, setActiveTab] = useState<string>('0');
  const [loading, setLoading] = useState(false);
  const [autoCommit, setAutoCommit] = useState(true);
  const [current, setCurrent] = useState(1);
  const [size, setSize] = useState(20);
  const [redisDatabase, setRedisDatabase] = useState<number>(0);
  const [editModalVisible, setEditModalVisible] = useState(false);
  const [editingRecord, setEditingRecord] = useState<Record<string, any> | null>(null);
  const [form] = Form.useForm();
  const [searchTexts, setSearchTexts] = useState<Record<string, string>>({});
  const [filteredRecords, setFilteredRecords] = useState<Record<string, Record<string, any>[]>>({});
  const [localPagination, setLocalPagination] = useState<Record<string, { current: number; pageSize: number }>>({});
  const [selectedColumns, setSelectedColumns] = useState<Record<string, string[]>>({});
  const [selectedSqlText, setSelectedSqlText] = useState<string>('');
  const sqlEditorRef = useRef<any>(null);
  const tableRef = useRef<HTMLDivElement>(null);
  const tableContainerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    loadConnections();
  }, []);

  // 当查询结果变化时，如果之前有选中的列，保持选中状态
  useEffect(() => {
    queryResults.forEach((item, index) => {
      const tabKey = String(index);
      if (item.result?.records?.[0]) {
        const allKeys = Object.keys(item.result.records[0]);
        const currentSelected = selectedColumns[tabKey] || [];
        // 过滤掉不存在的列
        const validColumns = currentSelected.filter(col => allKeys.includes(col));
        if (validColumns.length !== currentSelected.length) {
          setSelectedColumns(prev => ({ ...prev, [tabKey]: validColumns }));
        }
      }
    });
  }, [queryResults]);

  useEffect(() => {
    if (selectedConnectionId) {
      loadConnectionInfo();
      // 查找选中的连接信息
      const conn = connections.find(c => c.id === selectedConnectionId);
      setSelectedConnection(conn);
      // 如果是 Redis 连接，重置数据库索引为 0
      if (conn?.databaseType === 'redis') {
        setRedisDatabase(0);
      }
    } else {
      setSelectedConnection(undefined);
    }
  }, [selectedConnectionId, connections]);

  const loadConnections = async () => {
    try {
      const result = await api.get('/connection');
      setConnections(result.data || []);
    } catch (error: any) {
      message.error('加载连接列表失败: ' + error.message);
    }
  };

  // 检测 SQL 语句类型
  const detectSqlType = (sql: string): string => {
    if (!sql || !sql.trim()) {
      return 'UNKNOWN';
    }
    const trimmedSql = sql.trim();
    const upperSql = trimmedSql.toUpperCase();
    
    // 移除可能的注释和空白
    const firstWord = upperSql.split(/\s+/)[0];
    
    if (firstWord === 'SELECT') {
      return 'SELECT';
    } else if (firstWord === 'INSERT') {
      return 'INSERT';
    } else if (firstWord === 'UPDATE') {
      return 'UPDATE';
    } else if (firstWord === 'DELETE') {
      return 'DELETE';
    } else if (firstWord === 'CREATE') {
      return 'CREATE';
    } else if (firstWord === 'DROP') {
      return 'DROP';
    } else if (firstWord === 'ALTER') {
      return 'ALTER';
    } else if (firstWord === 'TRUNCATE') {
      return 'TRUNCATE';
    } else {
      return 'OTHER';
    }
  };

  // 检查 SQL 是否为 SELECT 查询
  const isSelectQuery = (sql: string): boolean => {
    return detectSqlType(sql) === 'SELECT';
  };

  // 解析SQL语句，支持分号分隔的多个SQL
  const parseSqlStatements = (sqlText: string): string[] => {
    if (!sqlText.trim()) return [];
    
    // 检查是否有选中的文本
    if (selectedSqlText && selectedSqlText.trim()) {
      // 有选中的文本，只执行选中的部分
      let selectedText = selectedSqlText.trim();
      // 移除末尾的分号
      if (selectedText.endsWith(';')) {
        selectedText = selectedText.slice(0, -1).trim();
      }
      if (selectedText) {
        return [selectedText];
      }
    }
    
    // 没有选中文本，解析所有SQL语句（用分号分隔）
    const statements = sqlText
      .split(';')
      .map(s => s.trim())
      .filter(s => s.length > 0);
    
    return statements.length > 0 ? statements : [sqlText.trim()];
  };

  const loadConnectionInfo = async () => {
    if (!selectedConnectionId) return;
    try {
      const result = await api.get(`/connection/${selectedConnectionId}`);
      setAutoCommit(result.data?.autoCommit ?? true);
    } catch (error: any) {
      message.error('加载连接信息失败: ' + error.message);
    }
  };

  // 从SQL语句中解析表名（保留schema前缀）
  const extractTableName = (sql: string): string | null => {
    if (!sql) return null;
    
    const trimmedSql = sql.trim();
    const upperSql = trimmedSql.toUpperCase();
    
    // 处理SELECT语句
    if (upperSql.startsWith('SELECT')) {
      // 查找FROM关键字
      const fromIndex = upperSql.indexOf(' FROM ');
      if (fromIndex === -1) return null;
      
      // 提取FROM后面的部分
      let fromPart = trimmedSql.substring(fromIndex + 6).trim();
      
      // 移除可能的WHERE、GROUP BY、ORDER BY等子句
      const whereIndex = fromPart.toUpperCase().indexOf(' WHERE ');
      const groupIndex = fromPart.toUpperCase().indexOf(' GROUP BY ');
      const orderIndex = fromPart.toUpperCase().indexOf(' ORDER BY ');
      const limitIndex = fromPart.toUpperCase().indexOf(' LIMIT ');
      
      let endIndex = fromPart.length;
      if (whereIndex !== -1) endIndex = Math.min(endIndex, whereIndex);
      if (groupIndex !== -1) endIndex = Math.min(endIndex, groupIndex);
      if (orderIndex !== -1) endIndex = Math.min(endIndex, orderIndex);
      if (limitIndex !== -1) endIndex = Math.min(endIndex, limitIndex);
      
      fromPart = fromPart.substring(0, endIndex).trim();
      
      // 处理JOIN情况，取第一个表（包括INNER JOIN、LEFT JOIN、RIGHT JOIN、FULL JOIN等）
      const joinPatterns = [' INNER JOIN ', ' LEFT JOIN ', ' RIGHT JOIN ', ' FULL JOIN ', ' JOIN '];
      let joinEndIndex = fromPart.length;
      for (const pattern of joinPatterns) {
        const joinIndex = fromPart.toUpperCase().indexOf(pattern);
        if (joinIndex !== -1) {
          joinEndIndex = Math.min(joinEndIndex, joinIndex);
        }
      }
      fromPart = fromPart.substring(0, joinEndIndex).trim();
      
      // 移除可能的别名（空格后的部分）
      const spaceIndex = fromPart.indexOf(' ');
      if (spaceIndex !== -1) {
        fromPart = fromPart.substring(0, spaceIndex);
      }
      
      // 保留schema.table格式，不截取
      // 移除可能的引号
      fromPart = fromPart.replace(/^["'`]|["'`]$/g, '');
      
      return fromPart || null;
    }
    
    // 处理UPDATE语句
    if (upperSql.startsWith('UPDATE')) {
      const updateIndex = upperSql.indexOf('UPDATE ');
      if (updateIndex === -1) return null;
      
      let tablePart = trimmedSql.substring(updateIndex + 7).trim();
      
      // 移除SET子句
      const setIndex = tablePart.toUpperCase().indexOf(' SET ');
      if (setIndex !== -1) {
        tablePart = tablePart.substring(0, setIndex).trim();
      }
      
      // 移除可能的别名
      const spaceIndex = tablePart.indexOf(' ');
      if (spaceIndex !== -1) {
        tablePart = tablePart.substring(0, spaceIndex);
      }
      
      // 保留schema.table格式，不截取
      // 移除可能的引号
      tablePart = tablePart.replace(/^["'`]|["'`]$/g, '');
      
      return tablePart || null;
    }
    
    return null;
  };

  const executeQuery = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL语句');
      return;
    }

    // 解析SQL语句
    const sqlStatements = parseSqlStatements(sql);
    if (sqlStatements.length === 0) {
      message.warning('没有可执行的SQL语句');
      return;
    }

    // 验证所有 SQL 语句都是 SELECT 查询
    const nonSelectStatements: string[] = [];
    sqlStatements.forEach((stmt, index) => {
      if (!isSelectQuery(stmt)) {
        const sqlType = detectSqlType(stmt);
        nonSelectStatements.push(`第 ${index + 1} 条: ${sqlType} 语句`);
      }
    });

    if (nonSelectStatements.length > 0) {
      message.error(
        `"执行查询"按钮只能执行 SELECT 查询，检测到以下非查询语句：\n${nonSelectStatements.join('\n')}\n请使用"执行更新"按钮执行这些语句。`
      );
      return;
    }

    setLoading(true);
    const results: Array<{ sql: string; result: QueryResult | null; error?: string }> = [];
    
    try {
      for (let i = 0; i < sqlStatements.length; i++) {
        const sqlStatement = sqlStatements[i];
        try {
          message.info(`正在执行查询 ${i + 1}/${sqlStatements.length}`);
          
          const requestData: any = {
            connectionId: selectedConnectionId,
            sql: sqlStatement,
            current,
            size,
          };
          
          // 如果是 Redis 连接，添加数据库索引
          if (selectedConnection?.databaseType === 'redis') {
            requestData.databaseIndex = redisDatabase;
          }
          
          const result = await api.post('/query/execute', requestData);
          results.push({
            sql: sqlStatement,
            result: result.data,
          });
          
          // 初始化该结果的状态
          const tabKey = String(i);
          setSearchTexts(prev => ({ ...prev, [tabKey]: '' }));
          setFilteredRecords(prev => ({ ...prev, [tabKey]: result.data?.records || [] }));
          setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize: size } }));
          setSelectedColumns(prev => ({ ...prev, [tabKey]: [] }));
        } catch (error: any) {
          results.push({
            sql: sqlStatement,
            result: null,
            error: error.message,
          });
        }
      }
      
      setQueryResults(results);
      if (results.length > 0) {
        setActiveTab('0');
      }
      
      // 显示执行结果摘要
      const successCount = results.filter(r => r.result !== null).length;
      const failCount = results.filter(r => r.error).length;
      if (failCount === 0) {
        message.success(`所有查询执行成功 (${successCount}/${sqlStatements.length})`);
      } else {
        message.warning(`执行完成: 成功 ${successCount} 个, 失败 ${failCount} 个`);
      }
    } catch (error: any) {
      message.error('执行查询失败: ' + error.message);
    } finally {
      setLoading(false);
    }
  };


  const executeUpdate = async () => {
    if (!selectedConnectionId) {
      message.warning('请先选择连接');
      return;
    }
    if (!sql.trim()) {
      message.warning('请输入SQL语句');
      return;
    }

    // 解析SQL语句
    const sqlStatements = parseSqlStatements(sql);
    if (sqlStatements.length === 0) {
      message.warning('没有可执行的SQL语句');
      return;
    }

    setLoading(true);
    let totalAffectedRows = 0;
    const errors: string[] = [];
    
    try {
      for (let i = 0; i < sqlStatements.length; i++) {
        const sqlStatement = sqlStatements[i];
        try {
          message.info(`正在执行更新 ${i + 1}/${sqlStatements.length}`);
          
          const requestData: any = {
            connectionId: selectedConnectionId,
            sql: sqlStatement,
          };
          
          // 如果是 Redis 连接，添加数据库索引
          if (selectedConnection?.databaseType === 'redis') {
            requestData.databaseIndex = redisDatabase;
          }
          
          const result = await api.post('/query/update', requestData);
          totalAffectedRows += result.data || 0;
        } catch (error: any) {
          errors.push(`SQL ${i + 1}: ${error.message}`);
        }
      }
      
      if (errors.length === 0) {
        message.success(`所有更新执行成功，总影响行数: ${totalAffectedRows}`);
      } else {
        message.warning(`部分更新失败: ${errors.join('; ')}`);
        if (totalAffectedRows > 0) {
          message.info(`成功更新的影响行数: ${totalAffectedRows}`);
        }
      }
      
      // 清空查询结果
      setQueryResults([]);
    } catch (error: any) {
      message.error('执行更新失败: ' + error.message);
    } finally {
      setLoading(false);
    }
  };

  const handleAutoCommitChange = async (checked: boolean) => {
    if (!selectedConnectionId) return;
    try {
      await api.post(`/query/${selectedConnectionId}/autocommit?autoCommit=${checked}`);
      setAutoCommit(checked);
      message.success(`已${checked ? '开启' : '关闭'}自动提交`);
    } catch (error: any) {
      message.error('设置失败: ' + error.message);
    }
  };

  const handleCommit = async () => {
    if (!selectedConnectionId) return;
    try {
      await api.post(`/query/${selectedConnectionId}/commit`);
      message.success('提交成功');
    } catch (error: any) {
      message.error('提交失败: ' + error.message);
    }
  };

  const handleRollback = async () => {
    if (!selectedConnectionId) return;
    try {
      await api.post(`/query/${selectedConnectionId}/rollback`);
      message.success('回滚成功');
    } catch (error: any) {
      message.error('回滚失败: ' + error.message);
    }
  };

  const handleEdit = (record: Record<string, any>) => {
    setEditingRecord(record);
    form.setFieldsValue(record);
    setEditModalVisible(true);
  };

  const handleSaveEdit = async () => {
    if (!selectedConnectionId || !editingRecord) return;
    try {
      const values = await form.validateFields();
      // 这里需要根据实际情况构建更新条件
      // 简化处理：假设第一个字段是主键
      // 排除"RN"字段
      const keys = Object.keys(editingRecord).filter((key) => key.toUpperCase() !== 'RN');
      if (keys.length === 0) {
        message.warning('无法确定更新条件');
        return;
      }

      // 从SQL语句中解析表名（使用当前活动的查询结果对应的SQL）
      const currentResult = queryResults[parseInt(activeTab)];
      const sqlForTable = currentResult?.sql || sql;
      const tableName = extractTableName(sqlForTable);
      if (!tableName) {
        message.error('无法从SQL语句中解析表名，请确保SQL语句包含FROM子句');
        return;
      }

      const where: Record<string, any> = {};
      const data: Record<string, any> = {};

      // 假设第一个字段是主键，用于where条件
      where[keys[0]] = editingRecord[keys[0]];

      // 其他字段用于更新，只包含有变化的字段
      for (const key of keys.slice(1)) {
        if (values[key] !== undefined && values[key] !== editingRecord[key]) {
          data[key] = values[key];
        }
      }

      // 检查是否有需要更新的字段
      if (Object.keys(data).length === 0) {
        message.warning('没有字段需要更新');
        return;
      }

      await api.post('/query/update-record', {
        connectionId: selectedConnectionId,
        tableName: tableName,
        data,
        where,
      });

      message.success('更新成功');
      setEditModalVisible(false);
      
      // 重新执行当前标签页对应的SQL查询
      if (currentResult?.result) {
        const sqlStatement = currentResult.sql;
        const requestData: any = {
          connectionId: selectedConnectionId,
          sql: sqlStatement,
          current: currentResult.result.current || 1,
          size: currentResult.result.size || 20,
        };
        
        if (selectedConnection?.databaseType === 'redis') {
          requestData.databaseIndex = redisDatabase;
        }
        
        api.post('/query/execute', requestData).then(result => {
          const newResults = [...queryResults];
          newResults[parseInt(activeTab)] = {
            sql: sqlStatement,
            result: result.data,
          };
          setQueryResults(newResults);
          const tabKey = activeTab;
          setFilteredRecords(prev => ({ ...prev, [tabKey]: result.data?.records || [] }));
        }).catch(error => {
          message.error('重新查询失败: ' + error.message);
        });
      }
    } catch (error: any) {
      message.error('更新失败: ' + error.message);
    }
  };

  const handlePageChange = (page: number, pageSize: number, tabKey: string) => {
    setCurrent(page);
    setSize(pageSize);
    const currentResult = queryResults[parseInt(tabKey)];
    if (currentResult?.result) {
      // 重新执行该SQL查询
      const sqlStatement = currentResult.sql;
      const requestData: any = {
        connectionId: selectedConnectionId,
        sql: sqlStatement,
        current: page,
        size: pageSize,
      };
      
      if (selectedConnection?.databaseType === 'redis') {
        requestData.databaseIndex = redisDatabase;
      }
      
      api.post('/query/execute', requestData).then(result => {
        const newResults = [...queryResults];
        newResults[parseInt(tabKey)] = {
          sql: sqlStatement,
          result: result.data,
        };
        setQueryResults(newResults);
        setFilteredRecords(prev => ({ ...prev, [tabKey]: result.data?.records || [] }));
      }).catch(error => {
        message.error('重新查询失败: ' + error.message);
      });
    }
  };

  // 格式化单元格值
  const formatCellValue = (value: any): string => {
    if (value === null || value === undefined) {
      return '';
    }
    if (value instanceof Date) {
      return value.toLocaleString('zh-CN');
    }
    if (typeof value === 'object') {
      return JSON.stringify(value);
    }
    return String(value);
  };

  // 判断是否为长文本（超过50个字符）
  const isLongText = (text: string): boolean => {
    return text ? text.length > 50 : false;
  };

  // 过滤记录
  useEffect(() => {
    queryResults.forEach((item, index) => {
      const tabKey = String(index);
      if (!item.result?.records) {
        setFilteredRecords(prev => ({ ...prev, [tabKey]: [] }));
        return;
      }

      const searchText = searchTexts[tabKey] || '';
      if (!searchText.trim()) {
        setFilteredRecords(prev => ({ ...prev, [tabKey]: item.result!.records }));
        setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize: prev[tabKey]?.pageSize || 20 } }));
        return;
      }

      const searchLower = searchText.toLowerCase().trim();
      const filtered = item.result.records.filter((record) => {
        // 搜索所有字段的值
        return Object.values(record).some((value) => {
          const formattedValue = formatCellValue(value);
          return formattedValue.toLowerCase().includes(searchLower);
        });
      });
      setFilteredRecords(prev => ({ ...prev, [tabKey]: filtered }));
      setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize: prev[tabKey]?.pageSize || 20 } }));
    });
  }, [searchTexts, queryResults]);

  // 排序函数
  const getSorter = (key: string) => {
    return (a: Record<string, any>, b: Record<string, any>) => {
      const aValue = a[key];
      const bValue = b[key];

      // 处理 null/undefined
      if (aValue === null || aValue === undefined) {
        return bValue === null || bValue === undefined ? 0 : 1;
      }
      if (bValue === null || bValue === undefined) {
        return -1;
      }

      // 尝试数字比较
      const aNum = Number(aValue);
      const bNum = Number(bValue);
      if (!isNaN(aNum) && !isNaN(bNum)) {
        return aNum - bNum;
      }

      // 字符串比较
      const aStr = String(aValue).toLowerCase();
      const bStr = String(bValue).toLowerCase();
      return aStr.localeCompare(bStr, 'zh-CN');
    };
  };

  // 高亮匹配的文本
  const highlightText = (text: string, searchText: string) => {
    if (!searchText.trim()) return text;
    const escapedSearch = searchText.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const regex = new RegExp(`(${escapedSearch})`, 'gi');
    const parts = text.split(regex);
    const searchLower = searchText.toLowerCase();
    return (
      <span>
        {parts.map((part, index) => {
          // split 使用捕获组时，匹配的部分会保留在数组中
          // 奇数索引通常是匹配的部分（因为 split 会保留捕获组）
          // 更可靠的方法是直接比较内容
          const isMatch = part.toLowerCase() === searchLower;
          return isMatch ? (
            <span key={index} style={{ backgroundColor: '#ffeb3b', fontWeight: 'bold' }}>
              {part}
            </span>
          ) : (
            <span key={index}>{part}</span>
          );
        })}
      </span>
    );
  };

  // 生成优化的列定义
  const getColumns = (queryResult: QueryResult | null, tabKey: string) => {
    if (!queryResult?.records?.[0]) return [];

    const allKeys = Object.keys(queryResult.records[0]);
    const currentSelected = selectedColumns[tabKey] || [];
    
    // 根据选中的列过滤
    const filteredKeys = currentSelected.length > 0
      ? allKeys.filter((key) => currentSelected.includes(key))
      : allKeys;

    return filteredKeys.map((key) => {
      // 计算列宽：根据列名和内容长度动态调整
      const sampleValues = queryResult.records
        .slice(0, 10)
        .map((r) => formatCellValue(r[key]))
        .filter((v) => v);
      const maxContentLength = Math.max(
        key.length,
        ...sampleValues.map((v) => v.length)
      );
      const columnWidth = Math.min(Math.max(maxContentLength * 10 + 40, 100), 300);

      return {
        title: (
          <Tooltip title={key}>
            <span style={{ fontWeight: 600 }}>{key}</span>
          </Tooltip>
        ),
        dataIndex: key,
        key,
        width: columnWidth,
        ellipsis: {
          showTitle: false,
        },
        sorter: getSorter(key),
        sortDirections: ['ascend', 'descend'] as SortOrder[],
        render: (text: any, record: any) => {
          const formattedValue = formatCellValue(text);
          
          // NULL 值特殊显示
          if (text === null || text === undefined) {
            return (
              <Tag color="default" style={{ margin: 0 }}>
                <span style={{ color: '#999', fontStyle: 'italic' }}>NULL</span>
              </Tag>
            );
          }

          // 长文本处理
          if (isLongText(formattedValue)) {
            return (
              <Tooltip
                title={
                  <div style={{ maxWidth: 500, maxHeight: 300, overflow: 'auto' }}>
                    <pre style={{ margin: 0, whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
                      {formattedValue}
                    </pre>
                  </div>
                }
                overlayStyle={{ maxWidth: 600 }}
              >
                <div
                  style={{
                    maxWidth: columnWidth - 20,
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                    whiteSpace: 'nowrap',
                    cursor: 'pointer',
                  }}
                >
                  {formattedValue}
                </div>
              </Tooltip>
            );
          }

          // 普通文本
          return (
            <div
              style={{
                wordBreak: 'break-word',
                whiteSpace: 'pre-wrap',
              }}
            >
              {formattedValue}
            </div>
          );
        },
      };
    });
  };

  return (
    <div>
      <Card style={{ marginBottom: 16 }}>
        <Space direction="vertical" style={{ width: '100%' }} size="middle">
          <Space>
            <span>选择连接:</span>
            <Select
              style={{ width: 200 }}
              placeholder="请选择连接"
              value={selectedConnectionId}
              onChange={setSelectedConnectionId}
            >
              {connections.map((conn) => (
                <Select.Option key={conn.id} value={conn.id}>
                  {conn.name} ({conn.databaseType})
                </Select.Option>
              ))}
            </Select>
            {selectedConnection?.databaseType === 'redis' && (
              <>
                <span>数据库:</span>
                <Select
                  style={{ width: 120 }}
                  value={redisDatabase}
                  onChange={setRedisDatabase}
                >
                  {Array.from({ length: 16 }, (_, i) => (
                    <Select.Option key={i} value={i}>
                      DB {i}
                    </Select.Option>
                  ))}
                </Select>
              </>
            )}
            {selectedConnection?.databaseType !== 'redis' && canExecuteUpdate && (
              <>
                <span>自动提交:</span>
                <Switch checked={autoCommit} onChange={handleAutoCommitChange} />
                {!autoCommit && (
                  <>
                    <Button icon={<CheckCircleOutlined />} onClick={handleCommit}>
                      提交
                    </Button>
                    <Button icon={<RollbackOutlined />} onClick={handleRollback}>
                      回滚
                    </Button>
                  </>
                )}
              </>
            )}
          </Space>
          <SqlEditor
            value={sql}
            onChange={setSql}
            connectionId={selectedConnectionId}
            connection={selectedConnection}
            height="200px"
            placeholder="请输入SQL语句（支持多个SQL，用分号分隔；选中文本可只执行选中的SQL）..."
            onSelectionChange={setSelectedSqlText}
          />
          <Space>
            <Button
              type="primary"
              icon={<PlayCircleOutlined />}
              onClick={executeQuery}
              loading={loading}
            >
              执行查询
            </Button>
            {canExecuteUpdate && (
              <Button
                icon={<SaveOutlined />}
                onClick={executeUpdate}
                loading={loading}
              >
                执行更新
              </Button>
            )}
          </Space>
        </Space>
      </Card>

      {queryResults.length > 0 && (
        <Card>
          <Tabs
            activeKey={activeTab}
            onChange={setActiveTab}
            type="card"
            items={queryResults.map((item, index) => {
              const tabKey = String(index);
              const queryResult = item.result;
              const error = item.error;
              const searchText = searchTexts[tabKey] || '';
              const currentFilteredRecords = filteredRecords[tabKey] || [];
              const currentPagination = localPagination[tabKey] || { current: 1, pageSize: 20 };
              const currentSelectedColumns = selectedColumns[tabKey] || [];
              const columns = getColumns(queryResult, tabKey);
              
              return {
                key: tabKey,
                label: (
                  <span>
                    查询 {index + 1}
                    {error ? (
                      <Tag color="red" style={{ marginLeft: 8 }}>失败</Tag>
                    ) : queryResult ? (
                      <Tag color="green" style={{ marginLeft: 8 }}>成功</Tag>
                    ) : null}
                  </span>
                ),
                children: error ? (
                  <div style={{ padding: '20px', textAlign: 'center' }}>
                    <Tag color="red" style={{ fontSize: '14px', padding: '8px 16px' }}>
                      执行失败: {error}
                    </Tag>
                    <div style={{ marginTop: '16px', color: '#666', fontSize: '12px' }}>
                      SQL: {item.sql.substring(0, 100)}{item.sql.length > 100 ? '...' : ''}
                    </div>
                  </div>
                ) : queryResult ? (
                  <div>
                    <div style={{ marginBottom: 16 }}>
                      <Space>
                        <Tag color="blue">
                          共 {queryResult.total} 条记录
                          {searchText && (
                            <span style={{ marginLeft: 8 }}>
                              (筛选后: {currentFilteredRecords.length} 条)
                            </span>
                          )}
                        </Tag>
                        {queryResult?.records?.[0] && (
                          <Tag color="green">
                            {currentSelectedColumns.length > 0
                              ? `${columns.length} / ${Object.keys(queryResult.records[0]).length} 列`
                              : `${Object.keys(queryResult.records[0]).length} 列`}
                          </Tag>
                        )}
                      </Space>
                      <Space style={{ float: 'right' }}>
                        <Select
                          mode="multiple"
                          placeholder="选择要显示的列..."
                          value={currentSelectedColumns}
                          onChange={(value) => {
                            setSelectedColumns(prev => ({ ...prev, [tabKey]: value }));
                          }}
                          allowClear
                          style={{ width: 300 }}
                          maxTagCount="responsive"
                          showSearch
                          filterOption={(input, option) =>
                            String(option?.label ?? '').toLowerCase().includes(input.toLowerCase())
                          }
                        >
                          {queryResult?.records?.[0] &&
                            Object.keys(queryResult.records[0]).map((key) => (
                              <Select.Option key={key} value={key} label={key}>
                                {key}
                              </Select.Option>
                            ))}
                        </Select>
                        <Input
                          placeholder="搜索字段值..."
                          prefix={<SearchOutlined />}
                          value={searchText}
                          onChange={(e) => {
                            setSearchTexts(prev => ({ ...prev, [tabKey]: e.target.value }));
                          }}
                          allowClear
                          style={{ width: 250 }}
                        />
                        <Button
                          icon={<DownloadOutlined />}
                          onClick={() => {
                            message.info('导出功能开发中...');
                          }}
                        >
                          导出
                        </Button>
                      </Space>
                    </div>
                    <div ref={tableContainerRef}>
                      <Table
                        columns={columns}
                        dataSource={
                          searchText.trim()
                            ? currentFilteredRecords.slice(
                                (currentPagination.current - 1) * currentPagination.pageSize,
                                currentPagination.current * currentPagination.pageSize
                              )
                            : currentFilteredRecords
                        }
                        rowKey={(record, index) => {
                          return record.key !== undefined ? String(record.key) : String(index);
                        }}
                        pagination={
                          searchText.trim()
                            ? {
                                current: currentPagination.current,
                                pageSize: currentPagination.pageSize,
                                total: currentFilteredRecords.length,
                                showSizeChanger: true,
                                showQuickJumper: true,
                                showTotal: (total, range) =>
                                  `第 ${range[0]}-${range[1]} 条，共 ${total} 条（筛选后）`,
                                pageSizeOptions: ['10', '20', '50', '100', '200'],
                                onChange: (page, pageSize) => {
                                  setLocalPagination(prev => ({ ...prev, [tabKey]: { current: page, pageSize } }));
                                },
                                onShowSizeChange: (page, pageSize) => {
                                  setLocalPagination(prev => ({ ...prev, [tabKey]: { current: 1, pageSize } }));
                                },
                              }
                            : {
                                current: queryResult.current,
                                pageSize: queryResult.size,
                                total: queryResult.total,
                                showSizeChanger: true,
                                showQuickJumper: true,
                                showTotal: (total, range) =>
                                  `第 ${range[0]}-${range[1]} 条，共 ${total} 条`,
                                pageSizeOptions: ['10', '20', '50', '100', '200'],
                                onChange: (page, pageSize) => {
                                  handlePageChange(page, pageSize, tabKey);
                                },
                                onShowSizeChange: (page, pageSize) => {
                                  handlePageChange(page, pageSize, tabKey);
                                },
                              }
                        }
                        scroll={{ x: 'max-content', y: 600 }}
                        size="small"
                        bordered
                        onRow={(record) => ({
                          onDoubleClick: canExecuteUpdate ? () => handleEdit(record) : undefined,
                          style: { cursor: canExecuteUpdate ? 'pointer' : 'default' },
                        })}
                        style={{
                          fontSize: '13px',
                        }}
                      />
                    </div>
                  </div>
                ) : null,
              };
            })}
          />
        </Card>
      )}

      <Modal
        title="编辑记录"
        open={editModalVisible}
        onOk={handleSaveEdit}
        onCancel={() => setEditModalVisible(false)}
        width={600}
      >
        <Form form={form} layout="vertical">
          {editingRecord &&
            Object.keys(editingRecord)
              .filter((key) => key.toUpperCase() !== 'RN') // 排除行号"RN"字段
              .map((key) => (
                <Form.Item key={key} name={key} label={key}>
                  <Input />
                </Form.Item>
              ))}
        </Form>
      </Modal>
    </div>
  );
};

export default QueryEditor;

