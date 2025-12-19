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
} from 'antd';
import { DatabaseOutlined, SearchOutlined, CopyOutlined, FileTextOutlined } from '@ant-design/icons';
import api from '../utils/api';
import { ConnectionConfig, DatabaseObject, TableStructure } from '../types';

// 定义不同数据库类型支持的对象类型
const SUPPORTED_OBJECTS: Record<string, string[]> = {
  oracle: ['tables', 'views', 'indexes', 'synonyms', 'procedures', 'triggers'],
  mysql: ['tables', 'views', 'indexes', 'procedures', 'triggers'],
  dm: ['tables', 'views', 'indexes', 'synonyms', 'procedures', 'triggers'],
  gaussdb: ['tables', 'views', 'indexes', 'procedures', 'triggers'],
  redis: [], // Redis 不支持传统关系型数据库对象
};

const DatabaseExplorer: React.FC = () => {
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
  const [tableStructure, setTableStructure] = useState<TableStructure | null>(null);
  const [loading, setLoading] = useState(false);
  const [searchTexts, setSearchTexts] = useState<Record<string, string>>({});
  const [ddlModalVisible, setDdlModalVisible] = useState(false);
  const [ddlContent, setDdlContent] = useState('');
  const [ddlLoading, setDdlLoading] = useState(false);

  useEffect(() => {
    loadConnections();
  }, []);

  const loadConnections = async () => {
    try {
      const result = await api.get('/connection');
      setConnections(result.data || []);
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
      
      const results = await Promise.all(requests);
      
      // 重置所有数据
      setTables([]);
      setViews([]);
      setIndexes([]);
      setSynonyms([]);
      setProcedures([]);
      setTriggers([]);
      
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

  // 生成DDL
  const generateDdl = async (objectType: string, objectName: string) => {
    if (!selectedConnectionId) return;
    setDdlLoading(true);
    setDdlModalVisible(true);
    try {
      const params: any = { objectType, objectName };
      if (schema) {
        params.schema = schema;
      }
      const result = await api.get(`/object/${selectedConnectionId}/ddl`, { params });
      setDdlContent(result.data || '');
    } catch (error: any) {
      message.error('生成DDL失败: ' + error.message);
      setDdlContent('生成DDL失败: ' + error.message);
    } finally {
      setDdlLoading(false);
    }
  };

  // 复制DDL到剪贴板
  const copyDdl = () => {
    navigator.clipboard.writeText(ddlContent).then(() => {
      message.success('DDL已复制到剪贴板');
    }).catch(() => {
      message.error('复制失败');
    });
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
          onClick={() => generateDdl('procedure', record.procedureName || '')}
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
            <Input
              placeholder="搜索表名、Schema或备注"
              prefix={<SearchOutlined />}
              value={searchTexts['tables'] || ''}
              onChange={(e) => setSearchTexts({ ...searchTexts, tables: e.target.value })}
              style={{ marginBottom: 16 }}
              allowClear
            />
            <Table
              columns={tableColumns}
              dataSource={filteredTables}
              rowKey="tableName"
              loading={loading}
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
            <Card title={`表结构: ${tableStructure.tableName}`}>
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
        onCancel={() => setDdlModalVisible(false)}
        width={800}
        footer={[
          <Button key="copy" icon={<CopyOutlined />} onClick={copyDdl}>
            复制
          </Button>,
          <Button key="close" onClick={() => setDdlModalVisible(false)}>
            关闭
          </Button>,
        ]}
      >
        <div style={{ maxHeight: '500px', overflow: 'auto' }}>
          {ddlLoading ? (
            <div style={{ textAlign: 'center', padding: '20px' }}>加载中...</div>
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
    </div>
  );
};

export default DatabaseExplorer;

