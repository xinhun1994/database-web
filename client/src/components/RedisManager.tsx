import React, { useState, useEffect, useCallback } from 'react';
import {
  Card,
  Select,
  Button,
  Input,
  Table,
  Space,
  message,
  Modal,
  Form,
  InputNumber,
  Popconfirm,
  Typography,
  Tag,
  Divider,
  Row,
  Col,
  Descriptions,
  List,
  Tooltip,
} from 'antd';
import {
  ReloadOutlined,
  DeleteOutlined,
  EditOutlined,
  SearchOutlined,
  ClearOutlined,
  DatabaseOutlined,
  PlusOutlined,
} from '@ant-design/icons';
import api, {
  getRedisKeys,
  getRedisValue,
  updateRedisValue,
  deleteRedisKeys,
  flushRedisDatabase,
  getRedisDatabaseKeyCount,
} from '../utils/api';
import type {
  ConnectionConfig,
  RedisKey,
  RedisValue,
  RedisKeyListRequest,
  RedisValueUpdateRequest,
  RedisDeleteRequest,
  RedisFlushRequest,
  RedisZSetItem,
  Result,
} from '../types';

const { TextArea } = Input;
const { Text, Title } = Typography;

const RedisManager: React.FC = () => {
  // 连接和database相关状态
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [selectedDatabase, setSelectedDatabase] = useState<number>(0);
  const [keyCount, setKeyCount] = useState<number>(0);
  const [databaseKeyCounts, setDatabaseKeyCounts] = useState<Record<number, number>>({});

  // Key列表相关状态
  const [keys, setKeys] = useState<RedisKey[]>([]);
  const [keysLoading, setKeysLoading] = useState(false);
  const [searchPattern, setSearchPattern] = useState<string>('');
  const [pagination, setPagination] = useState({ current: 1, pageSize: 20, total: 0 });
  const [selectedKeys, setSelectedKeys] = useState<React.Key[]>([]);

  // 值展示相关状态
  const [selectedKey, setSelectedKey] = useState<string | null>(null);
  const [keyValue, setKeyValue] = useState<RedisValue | null>(null);
  const [valueLoading, setValueLoading] = useState(false);

  // 编辑弹窗相关状态
  const [editModalVisible, setEditModalVisible] = useState(false);
  const [editForm] = Form.useForm();

  // 加载连接列表
  useEffect(() => {
    loadConnections();
  }, []);

  // 当连接改变时，加载所有database的key总数
  useEffect(() => {
    if (selectedConnectionId !== undefined) {
      loadAllDatabaseKeyCounts();
    }
  }, [selectedConnectionId]);

  // 当连接或database改变时，重新加载key列表
  useEffect(() => {
    if (selectedConnectionId !== undefined) {
      loadKeyCount();
      setPagination({ ...pagination, current: 1 }); // 重置到第一页
      loadKeys();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedConnectionId, selectedDatabase]);

  // 当选中key改变时，加载值
  useEffect(() => {
    if (selectedKey && selectedConnectionId !== undefined) {
      loadValue();
    } else {
      setKeyValue(null);
    }
  }, [selectedKey, selectedConnectionId, selectedDatabase]);

  const loadConnections = async () => {
    try {
      const result = await api.get<ConnectionConfig[]>('/connection');
      const redisConnections = (result.data || []).filter(
        (conn: ConnectionConfig) => conn.databaseType === 'redis'
      );
      setConnections(redisConnections);
    } catch (error: any) {
      message.error('加载连接列表失败: ' + error.message);
    }
  };

  const loadKeyCount = async () => {
    if (selectedConnectionId === undefined) return;
    try {
      const result = await getRedisDatabaseKeyCount(selectedConnectionId, selectedDatabase);
      setKeyCount(result.data || 0);
    } catch (error: any) {
      message.error('加载key总数失败: ' + error.message);
    }
  };

  const loadAllDatabaseKeyCounts = async () => {
    if (selectedConnectionId === undefined) return;
    const counts: Record<number, number> = {};
    // 并行加载所有database的key总数
    const promises = Array.from({ length: 16 }, (_, i) =>
      getRedisDatabaseKeyCount(selectedConnectionId, i)
        .then((result) => {
          counts[i] = result.data || 0;
        })
        .catch((error) => {
          // 如果某个database加载失败，设置为0
          counts[i] = 0;
        })
    );
    await Promise.all(promises);
    setDatabaseKeyCounts(counts);
    // 同时更新当前选中database的key总数
    if (counts[selectedDatabase] !== undefined) {
      setKeyCount(counts[selectedDatabase]);
    }
  };

  const loadKeys = async () => {
    await loadKeysWithPagination(pagination.current, pagination.pageSize);
  };

  const loadKeysWithPagination = async (page: number, pageSize: number) => {
    if (selectedConnectionId === undefined) return;
    setKeysLoading(true);
    try {
      const request: RedisKeyListRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        pattern: searchPattern || undefined,
        page,
        size: pageSize,
      };
      const result = await getRedisKeys(request);
      setKeys(result.data?.keys || []);
      setPagination({
        current: page,
        pageSize,
        total: result.data?.total || 0,
      });
    } catch (error: any) {
      message.error('加载key列表失败: ' + error.message);
    } finally {
      setKeysLoading(false);
    }
  };

  const loadValue = async () => {
    if (!selectedKey || selectedConnectionId === undefined) return;
    setValueLoading(true);
    try {
      const result = await getRedisValue({
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        key: selectedKey,
      });
      setKeyValue(result.data || null);
    } catch (error: any) {
      message.error('加载值失败: ' + error.message);
      setKeyValue(null);
    } finally {
      setValueLoading(false);
    }
  };

  const handleSearch = () => {
    setPagination({ ...pagination, current: 1 });
    loadKeys();
  };

  const handleRefresh = () => {
    loadKeyCount();
    loadKeys();
    if (selectedKey) {
      loadValue();
    }
  };

  const handleKeySelect = (record: RedisKey) => {
    setSelectedKey(record.key);
  };

  const handleDeleteKeys = async (keysToDelete: string[]) => {
    if (selectedConnectionId === undefined) return;
    try {
      const request: RedisDeleteRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        keys: keysToDelete,
      };
      await deleteRedisKeys(request);
      message.success(`成功删除 ${keysToDelete.length} 个key`);
      setSelectedKeys([]);
      if (keysToDelete.includes(selectedKey || '')) {
        setSelectedKey(null);
        setKeyValue(null);
      }
      loadKeyCount();
      loadKeys();
    } catch (error: any) {
      message.error('删除key失败: ' + error.message);
    }
  };

  const handleFlushDatabase = async () => {
    if (selectedConnectionId === undefined) return;
    try {
      const request: RedisFlushRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
      };
      await flushRedisDatabase(request);
      message.success('成功清空database');
      setSelectedKey(null);
      setKeyValue(null);
      setSelectedKeys([]);
      loadKeyCount();
      loadKeys();
    } catch (error: any) {
      message.error('清空database失败: ' + error.message);
    }
  };

  const handleFlushAll = async () => {
    if (selectedConnectionId === undefined) return;
    try {
      const request: RedisFlushRequest = {
        connectionId: selectedConnectionId,
      };
      await flushRedisDatabase(request);
      message.success('成功清空所有database');
      setSelectedKey(null);
      setKeyValue(null);
      setSelectedKeys([]);
      loadKeyCount();
      loadKeys();
    } catch (error: any) {
      message.error('清空所有database失败: ' + error.message);
    }
  };

  const handleEdit = () => {
    if (!keyValue) return;
    editForm.setFieldsValue({
      type: keyValue.type,
      value: formatValueForEdit(keyValue),
      ttl: keyValue.ttl > 0 ? keyValue.ttl : undefined,
    });
    setEditModalVisible(true);
  };

  const handleEditSave = async () => {
    if (!selectedKey || selectedConnectionId === undefined) return;
    try {
      const values = await editForm.validateFields();
      const request: RedisValueUpdateRequest = {
        connectionId: selectedConnectionId,
        database: selectedDatabase,
        key: selectedKey,
        type: values.type,
        value: formatValueForSave(values.type, values.value),
        ttl: values.ttl,
      };
      await updateRedisValue(request);
      message.success('更新成功');
      setEditModalVisible(false);
      loadKeyCount();
      loadKeys();
      loadValue();
    } catch (error: any) {
      message.error('更新失败: ' + error.message);
    }
  };

  const formatValueForEdit = (value: RedisValue): any => {
    switch (value.type) {
      case 'string':
        return value.value;
      case 'list':
      case 'set':
        return Array.isArray(value.value) ? value.value : [];
      case 'hash':
        return value.value && typeof value.value === 'object'
          ? Object.entries(value.value).map(([k, v]) => ({ key: k, value: v }))
          : [];
      case 'zset':
        return Array.isArray(value.value) ? value.value : [];
      default:
        return value.value;
    }
  };

  const formatValueForSave = (type: string, value: any): any => {
    switch (type) {
      case 'string':
        return value;
      case 'list':
      case 'set':
        return Array.isArray(value) ? value : [];
      case 'hash':
        if (Array.isArray(value)) {
          const hash: Record<string, string> = {};
          value.forEach((item: { key: string; value: string }) => {
            if (item.key) {
              hash[item.key] = item.value || '';
            }
          });
          return hash;
        }
        return value;
      case 'zset':
        return Array.isArray(value) ? value : [];
      default:
        return value;
    }
  };

  const renderValueDisplay = () => {
    if (!keyValue) {
      return <Text type="secondary">请选择一个key查看其值</Text>;
    }

    return (
      <div>
        <Descriptions column={1} bordered size="small" style={{ marginBottom: 16 }}>
          <Descriptions.Item label="Key">{keyValue.key}</Descriptions.Item>
          <Descriptions.Item label="类型">
            <Tag color={getTypeColor(keyValue.type)}>{keyValue.type.toUpperCase()}</Tag>
          </Descriptions.Item>
          <Descriptions.Item label="TTL">
            {keyValue.ttl === -1 ? '永不过期' : `${keyValue.ttl} 秒`}
          </Descriptions.Item>
          <Descriptions.Item label="大小">{keyValue.size}</Descriptions.Item>
        </Descriptions>
        <Divider />
        <Title level={5}>值:</Title>
        {renderValueContent()}
      </div>
    );
  };

  const renderValueContent = () => {
    if (!keyValue) return null;

    switch (keyValue.type) {
      case 'string':
        return (
          <TextArea
            value={String(keyValue.value || '')}
            readOnly
            autoSize={{ minRows: 3, maxRows: 10 }}
            style={{ fontFamily: 'monospace' }}
          />
        );
      case 'list':
        const listValue = Array.isArray(keyValue.value) ? keyValue.value : [];
        return (
          <List
            dataSource={listValue}
            renderItem={(item: string, index: number) => (
              <List.Item>
                <Text strong>[{index}]</Text> {item}
              </List.Item>
            )}
            style={{ maxHeight: 400, overflow: 'auto' }}
          />
        );
      case 'set':
        const setValue = Array.isArray(keyValue.value) ? keyValue.value : [];
        return (
          <List
            dataSource={setValue}
            renderItem={(item: string) => <List.Item>{item}</List.Item>}
            style={{ maxHeight: 400, overflow: 'auto' }}
          />
        );
      case 'hash':
        const hashValue =
          keyValue.value && typeof keyValue.value === 'object' && !Array.isArray(keyValue.value)
            ? Object.entries(keyValue.value as Record<string, string>)
            : [];
        return (
          <List
            dataSource={hashValue}
            renderItem={([key, value]: [string, string]) => (
              <List.Item>
                <Text strong>{key}:</Text> {String(value)}
              </List.Item>
            )}
            style={{ maxHeight: 400, overflow: 'auto' }}
          />
        );
      case 'zset':
        const zsetValue = Array.isArray(keyValue.value) ? keyValue.value : [];
        return (
          <List
            dataSource={zsetValue}
            renderItem={(item: RedisZSetItem) => (
              <List.Item>
                <Text strong>Score: {item.score}</Text> - {item.member}
              </List.Item>
            )}
            style={{ maxHeight: 400, overflow: 'auto' }}
          />
        );
      default:
        return <Text>{JSON.stringify(keyValue.value)}</Text>;
    }
  };

  const getTypeColor = (type: string): string => {
    const colors: Record<string, string> = {
      string: 'blue',
      list: 'green',
      set: 'orange',
      hash: 'purple',
      zset: 'cyan',
    };
    return colors[type] || 'default';
  };

  const renderEditForm = () => {
    const type = editForm.getFieldValue('type');
    if (!type) return null;

    switch (type) {
      case 'string':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <TextArea rows={6} />
          </Form.Item>
        );
      case 'list':
      case 'set':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <ListEditor />
          </Form.Item>
        );
      case 'hash':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <HashEditor />
          </Form.Item>
        );
      case 'zset':
        return (
          <Form.Item name="value" label="值" rules={[{ required: true, message: '请输入值' }]}>
            <ZSetEditor />
          </Form.Item>
        );
      default:
        return null;
    }
  };

  const keyColumns = [
    {
      title: 'Key',
      dataIndex: 'key',
      key: 'key',
      ellipsis: true,
    },
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
      width: 100,
      render: (type: string) => <Tag color={getTypeColor(type)}>{type.toUpperCase()}</Tag>,
    },
    {
      title: 'TTL',
      dataIndex: 'ttl',
      key: 'ttl',
      width: 120,
      render: (ttl: number) => (ttl === -1 ? '永不过期' : `${ttl} 秒`),
    },
    {
      title: '大小',
      dataIndex: 'size',
      key: 'size',
      width: 100,
    },
  ];

  return (
    <div style={{ padding: 24, height: '100%', display: 'flex', flexDirection: 'column' }}>
      {/* 顶部工具栏 */}
      <Card size="small" style={{ marginBottom: 16 }}>
        <Row gutter={16} align="middle">
          <Col>
            <Space>
              <span>连接:</span>
              <Select
                style={{ width: 200 }}
                placeholder="选择Redis连接"
                value={selectedConnectionId}
                onChange={(value) => {
                  setSelectedConnectionId(value);
                  setSelectedKey(null);
                  setKeyValue(null);
                  setSelectedKeys([]);
                }}
                showSearch
                filterOption={(input, option) => {
                  const conn = connections.find(c => c.id === option?.value);
                  if (!conn) return false;
                  const searchText = input.toLowerCase();
                  return (
                    conn.name?.toLowerCase().includes(searchText) ||
                    conn.host?.toLowerCase().includes(searchText) ||
                    false
                  );
                }}
              >
                {connections.map((conn) => (
                  <Select.Option key={conn.id} value={conn.id}>
                    {conn.name}
                  </Select.Option>
                ))}
              </Select>
            </Space>
          </Col>
          <Col>
            <Space>
              <span>Database:</span>
              <Select
                style={{ width: 150 }}
                value={selectedDatabase}
                onChange={(value) => {
                  setSelectedDatabase(value);
                  setSelectedKey(null);
                  setKeyValue(null);
                  setSelectedKeys([]);
                  // 更新当前选中database的key总数
                  if (databaseKeyCounts[value] !== undefined) {
                    setKeyCount(databaseKeyCounts[value]);
                  }
                }}
              >
                {Array.from({ length: 16 }, (_, i) => {
                  const count = databaseKeyCounts[i] !== undefined ? databaseKeyCounts[i] : 0;
                  return (
                    <Select.Option key={i} value={i}>
                      DB{i} ({count})
                    </Select.Option>
                  );
                })}
              </Select>
            </Space>
          </Col>
          <Col flex="auto" />
          <Col>
            <Space>
              <Button icon={<ReloadOutlined />} onClick={handleRefresh}>
                刷新
              </Button>
              <Popconfirm
                title="确定要清空当前database吗？"
                onConfirm={handleFlushDatabase}
                okText="确定"
                cancelText="取消"
              >
                <Button icon={<ClearOutlined />} danger>
                  清空当前DB
                </Button>
              </Popconfirm>
              <Popconfirm
                title="确定要清空所有database吗？此操作不可恢复！"
                onConfirm={handleFlushAll}
                okText="确定"
                cancelText="取消"
              >
                <Button icon={<ClearOutlined />} danger>
                  清空所有DB
                </Button>
              </Popconfirm>
            </Space>
          </Col>
        </Row>
      </Card>

      {/* 主内容区域 - 左右分栏 */}
      <Row gutter={16} style={{ flex: 1, minHeight: 0 }}>
        {/* 左侧 - Key列表 */}
        <Col span={10} style={{ display: 'flex', flexDirection: 'column' }}>
          <Card
            title="Key列表"
            size="small"
            style={{ flex: 1, display: 'flex', flexDirection: 'column' }}
            bodyStyle={{ flex: 1, display: 'flex', flexDirection: 'column', padding: 12 }}
          >
            <Space style={{ marginBottom: 12 }}>
              <Input
                placeholder="搜索key (支持通配符 * ?)"
                prefix={<SearchOutlined />}
                value={searchPattern}
                onChange={(e) => setSearchPattern(e.target.value)}
                onPressEnter={handleSearch}
                style={{ width: 300 }}
              />
              <Button type="primary" onClick={handleSearch}>
                搜索
              </Button>
              {selectedKeys.length > 0 && (
                <Popconfirm
                  title={`确定要删除选中的 ${selectedKeys.length} 个key吗？`}
                  onConfirm={() => handleDeleteKeys(selectedKeys as string[])}
                  okText="确定"
                  cancelText="取消"
                >
                  <Button danger icon={<DeleteOutlined />}>
                    删除选中
                  </Button>
                </Popconfirm>
              )}
            </Space>
            <Table
              columns={keyColumns}
              dataSource={keys}
              loading={keysLoading}
              rowKey="key"
              size="small"
              pagination={{
                ...pagination,
                showSizeChanger: true,
                showTotal: (total) => `共 ${total} 条`,
                onChange: (page, pageSize) => {
                  const newPagination = { ...pagination, current: page, pageSize };
                  setPagination(newPagination);
                  // 使用新的分页参数加载数据
                  loadKeysWithPagination(page, pageSize);
                },
              }}
              rowSelection={{
                selectedRowKeys: selectedKeys,
                onChange: (keys) => setSelectedKeys(keys),
              }}
              onRow={(record) => ({
                onClick: () => handleKeySelect(record),
                style: {
                  cursor: 'pointer',
                  backgroundColor: selectedKey === record.key ? '#e6f7ff' : undefined,
                },
              })}
              style={{ flex: 1, overflow: 'auto' }}
            />
          </Card>
        </Col>

        {/* 右侧 - 值展示 */}
        <Col span={14} style={{ display: 'flex', flexDirection: 'column' }}>
          <Card
            title="值详情"
            size="small"
            extra={
              keyValue && (
                <Space>
                  <Button icon={<EditOutlined />} onClick={handleEdit}>
                    编辑
                  </Button>
                  <Popconfirm
                    title="确定要删除这个key吗？"
                    onConfirm={() => handleDeleteKeys([selectedKey!])}
                    okText="确定"
                    cancelText="取消"
                  >
                    <Button danger icon={<DeleteOutlined />}>
                      删除
                    </Button>
                  </Popconfirm>
                </Space>
              )
            }
            style={{ flex: 1, display: 'flex', flexDirection: 'column' }}
            bodyStyle={{ flex: 1, overflow: 'auto' }}
            loading={valueLoading}
          >
            {renderValueDisplay()}
          </Card>
        </Col>
      </Row>

      {/* 编辑弹窗 */}
      <Modal
        title="编辑值"
        open={editModalVisible}
        onOk={handleEditSave}
        onCancel={() => setEditModalVisible(false)}
        width={800}
        destroyOnClose
      >
        <Form form={editForm} layout="vertical">
          <Form.Item name="type" label="类型">
            <Select disabled>
              <Select.Option value="string">STRING</Select.Option>
              <Select.Option value="list">LIST</Select.Option>
              <Select.Option value="set">SET</Select.Option>
              <Select.Option value="hash">HASH</Select.Option>
              <Select.Option value="zset">ZSET</Select.Option>
            </Select>
          </Form.Item>
          {renderEditForm()}
          <Form.Item name="ttl" label="TTL (秒，留空表示不设置)">
            <InputNumber min={-1} style={{ width: '100%' }} placeholder="留空表示不修改" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
};

// List/Set编辑器组件
const ListEditor: React.FC<{ value?: string[]; onChange?: (value: string[]) => void }> = ({
  value = [],
  onChange,
}) => {
  const [items, setItems] = useState<string[]>(value);

  useEffect(() => {
    setItems(value);
  }, [value]);

  const handleAdd = () => {
    const newItems = [...items, ''];
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleRemove = (index: number) => {
    const newItems = items.filter((_, i) => i !== index);
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleChange = (index: number, newValue: string) => {
    const newItems = [...items];
    newItems[index] = newValue;
    setItems(newItems);
    onChange?.(newItems);
  };

  return (
    <div>
      {items.map((item, index) => (
        <Space key={index} style={{ marginBottom: 8, width: '100%' }}>
          <Input
            value={item}
            onChange={(e) => handleChange(index, e.target.value)}
            placeholder={`项目 ${index + 1}`}
            style={{ flex: 1 }}
          />
          <Button danger icon={<DeleteOutlined />} onClick={() => handleRemove(index)}>
            删除
          </Button>
        </Space>
      ))}
      <Button type="dashed" onClick={handleAdd} block icon={<PlusOutlined />}>
        添加项目
      </Button>
    </div>
  );
};

// Hash编辑器组件
const HashEditor: React.FC<{
  value?: Array<{ key: string; value: string }>;
  onChange?: (value: Array<{ key: string; value: string }>) => void;
}> = ({ value = [], onChange }) => {
  const [items, setItems] = useState<Array<{ key: string; value: string }>>(value);

  useEffect(() => {
    setItems(value);
  }, [value]);

  const handleAdd = () => {
    const newItems = [...items, { key: '', value: '' }];
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleRemove = (index: number) => {
    const newItems = items.filter((_, i) => i !== index);
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleChange = (index: number, field: 'key' | 'value', newValue: string) => {
    const newItems = [...items];
    newItems[index] = { ...newItems[index], [field]: newValue };
    setItems(newItems);
    onChange?.(newItems);
  };

  return (
    <div>
      {items.map((item, index) => (
        <Space key={index} style={{ marginBottom: 8, width: '100%' }} align="baseline">
          <Input
            value={item.key}
            onChange={(e) => handleChange(index, 'key', e.target.value)}
            placeholder="键"
            style={{ width: 200 }}
          />
          <Input
            value={item.value}
            onChange={(e) => handleChange(index, 'value', e.target.value)}
            placeholder="值"
            style={{ flex: 1 }}
          />
          <Button danger icon={<DeleteOutlined />} onClick={() => handleRemove(index)}>
            删除
          </Button>
        </Space>
      ))}
      <Button type="dashed" onClick={handleAdd} block icon={<PlusOutlined />}>
        添加字段
      </Button>
    </div>
  );
};

// ZSet编辑器组件
const ZSetEditor: React.FC<{
  value?: RedisZSetItem[];
  onChange?: (value: RedisZSetItem[]) => void;
}> = ({ value = [], onChange }) => {
  const [items, setItems] = useState<RedisZSetItem[]>(value);

  useEffect(() => {
    setItems(value);
  }, [value]);

  const handleAdd = () => {
    const newItems = [...items, { member: '', score: 0 }];
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleRemove = (index: number) => {
    const newItems = items.filter((_, i) => i !== index);
    setItems(newItems);
    onChange?.(newItems);
  };

  const handleChange = (index: number, field: 'member' | 'score', newValue: string | number) => {
    const newItems = [...items];
    newItems[index] = { ...newItems[index], [field]: newValue };
    setItems(newItems);
    onChange?.(newItems);
  };

  return (
    <div>
      {items.map((item, index) => (
        <Space key={index} style={{ marginBottom: 8, width: '100%' }} align="baseline">
          <Input
            value={item.member}
            onChange={(e) => handleChange(index, 'member', e.target.value)}
            placeholder="成员"
            style={{ flex: 1 }}
          />
          <InputNumber
            value={item.score}
            onChange={(val) => handleChange(index, 'score', val || 0)}
            placeholder="分数"
            style={{ width: 150 }}
          />
          <Button danger icon={<DeleteOutlined />} onClick={() => handleRemove(index)}>
            删除
          </Button>
        </Space>
      ))}
      <Button type="dashed" onClick={handleAdd} block icon={<PlusOutlined />}>
        添加成员
      </Button>
    </div>
  );
};

export default RedisManager;

