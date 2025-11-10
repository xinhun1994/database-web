import React, { useState, useEffect } from 'react';
import {
  Table,
  Button,
  Modal,
  Form,
  Input,
  Select,
  InputNumber,
  Switch,
  message,
  Popconfirm,
  Space,
  notification,
  Typography,
} from 'antd';
import { PlusOutlined, EditOutlined, DeleteOutlined, CheckCircleOutlined } from '@ant-design/icons';
import api from '../utils/api';
import { ConnectionConfig, Result } from '../types';

const ConnectionManager: React.FC = () => {
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [loading, setLoading] = useState(false);
  const [modalVisible, setModalVisible] = useState(false);
  const [editingId, setEditingId] = useState<number | undefined>();
  const [form] = Form.useForm();
  const [databaseType, setDatabaseType] = useState<'oracle' | 'mysql' | 'dm' | 'redis' | undefined>();

  useEffect(() => {
    loadConnections();
  }, []);

  const loadConnections = async () => {
    setLoading(true);
    try {
      const result = await api.get('/connection');
      setConnections(result.data || []);
    } catch (error: any) {
      message.error('加载连接列表失败: ' + error.message);
    } finally {
      setLoading(false);
    }
  };

  const handleAdd = () => {
    setEditingId(undefined);
    setDatabaseType(undefined);
    form.resetFields();
    form.setFieldsValue({ autoCommit: true });
    setModalVisible(true);
  };

  const handleEdit = (record: ConnectionConfig) => {
    setEditingId(record.id);
    setDatabaseType(record.databaseType);
    form.setFieldsValue(record);
    setModalVisible(true);
  };

  const handleDatabaseTypeChange = (value: 'oracle' | 'mysql' | 'dm' | 'redis') => {
    setDatabaseType(value);
    // 切换数据库类型时，重置相关字段
    if (value === 'redis') {
      form.setFieldsValue({
        database: undefined,
        username: undefined,
        schema: undefined,
        autoCommit: undefined,
      });
    } else {
      form.setFieldsValue({
        autoCommit: true,
      });
    }
  };

  const handleDelete = async (id: number) => {
    try {
      await api.delete(`/connection/${id}`);
      message.success('删除成功');
      loadConnections();
    } catch (error: any) {
      message.error('删除失败: ' + error.message);
    }
  };

  const handleTest = async (record: ConnectionConfig) => {
    try {
      const result = await api.post('/connection/test', record) as Result<{success: boolean, message: string}>;
      // 检查响应结构：result 是 Result 对象，包含 code, message, data
      // data 是 {success: boolean, message: string} 对象
      if (result.code === 200 && result.data?.success === true) {
        // 使用 notification 显示更美观的成功提示
        const dbTypeMap: Record<string, string> = {
          oracle: 'Oracle',
          mysql: 'MySQL',
          dm: '达梦 (DM)',
          redis: 'Redis',
        };
        const dbTypeName = dbTypeMap[record.databaseType] || record.databaseType;
        
        notification.success({
          message: (
            <span style={{ fontSize: '16px', fontWeight: 500, color: '#52c41a' }}>
              <CheckCircleOutlined style={{ color: '#52c41a', marginRight: 8 }} />
              连接成功
            </span>
          ),
          description: (
            <div style={{ marginTop: 8 }}>
              <Typography.Text strong style={{ fontSize: '14px' }}>连接信息：</Typography.Text>
              <div style={{ 
                marginTop: 12, 
                padding: '12px',
                backgroundColor: '#f6ffed',
                borderRadius: '4px',
                border: '1px solid #b7eb8f',
                lineHeight: '24px',
                fontSize: '13px'
              }}>
                <div style={{ marginBottom: 6 }}>
                  <Typography.Text type="secondary" style={{ fontSize: '12px' }}>数据库类型：</Typography.Text>
                  <Typography.Text strong style={{ marginLeft: 8 }}>{dbTypeName}</Typography.Text>
                </div>
                <div style={{ marginBottom: 6 }}>
                  <Typography.Text type="secondary" style={{ fontSize: '12px' }}>主机地址：</Typography.Text>
                  <Typography.Text strong style={{ marginLeft: 8 }}>{record.host}:{record.port}</Typography.Text>
                </div>
                {record.database && (
                  <div style={{ marginBottom: 6 }}>
                    <Typography.Text type="secondary" style={{ fontSize: '12px' }}>数据库：</Typography.Text>
                    <Typography.Text strong style={{ marginLeft: 8 }}>{record.database}</Typography.Text>
                  </div>
                )}
                {record.username && (
                  <div>
                    <Typography.Text type="secondary" style={{ fontSize: '12px' }}>用户名：</Typography.Text>
                    <Typography.Text strong style={{ marginLeft: 8 }}>{record.username}</Typography.Text>
                  </div>
                )}
              </div>
            </div>
          ),
          duration: 5,
          placement: 'topRight',
          style: {
            borderLeft: '4px solid #52c41a',
          },
        });
      } else {
        const errorMsg = result.data?.message || result.message || '连接测试失败';
        message.error(errorMsg);
      }
    } catch (error: any) {
      message.error('连接测试失败: ' + error.message);
    }
  };

  const handleSubmit = async () => {
    try {
      const values = await form.validateFields();
      // 对于 Redis 类型，database 和 username 字段可以为空
      if (values.databaseType === 'redis') {
        values.database = values.database || '';
        values.username = values.username || '';
        values.schema = undefined;
        values.autoCommit = undefined;
      }
      if (editingId) {
        await api.put(`/connection/${editingId}`, values);
        message.success('更新成功');
      } else {
        await api.post('/connection', values);
        message.success('创建成功');
      }
      setModalVisible(false);
      loadConnections();
    } catch (error: any) {
      message.error('操作失败: ' + error.message);
    }
  };

  const columns = [
    {
      title: '名称',
      dataIndex: 'name',
      key: 'name',
    },
    {
      title: '数据库类型',
      dataIndex: 'databaseType',
      key: 'databaseType',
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
    },
    {
      title: '用户名',
      dataIndex: 'username',
      key: 'username',
    },
    {
      title: '自动提交',
      dataIndex: 'autoCommit',
      key: 'autoCommit',
      render: (value: boolean) => (value ? '是' : '否'),
    },
    {
      title: '操作',
      key: 'action',
      render: (_: any, record: ConnectionConfig) => (
        <Space>
          <Button
            type="link"
            icon={<CheckCircleOutlined />}
            onClick={() => handleTest(record)}
          >
            测试
          </Button>
          <Button
            type="link"
            icon={<EditOutlined />}
            onClick={() => handleEdit(record)}
          >
            编辑
          </Button>
          <Popconfirm
            title="确定删除吗？"
            onConfirm={() => record.id && handleDelete(record.id)}
          >
            <Button type="link" danger icon={<DeleteOutlined />}>
              删除
            </Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  return (
    <div>
      <div style={{ marginBottom: 16 }}>
        <Button type="primary" icon={<PlusOutlined />} onClick={handleAdd}>
          新建连接
        </Button>
      </div>
      <Table
        columns={columns}
        dataSource={connections}
        rowKey="id"
        loading={loading}
      />
      <Modal
        title={editingId ? '编辑连接' : '新建连接'}
        open={modalVisible}
        onOk={handleSubmit}
        onCancel={() => {
          setModalVisible(false);
          setDatabaseType(undefined);
        }}
        width={600}
      >
        <Form form={form} layout="vertical">
          <Form.Item
            name="name"
            label="连接名称"
            rules={[{ required: true, message: '请输入连接名称' }]}
          >
            <Input placeholder="请输入连接名称" />
          </Form.Item>
          <Form.Item
            name="databaseType"
            label="数据库类型"
            rules={[{ required: true, message: '请选择数据库类型' }]}
          >
            <Select
              placeholder="请选择数据库类型"
              onChange={handleDatabaseTypeChange}
            >
              <Select.Option value="oracle">Oracle</Select.Option>
              <Select.Option value="mysql">MySQL</Select.Option>
              <Select.Option value="dm">达梦 (DM)</Select.Option>
              <Select.Option value="redis">Redis</Select.Option>
            </Select>
          </Form.Item>
          <Form.Item
            name="host"
            label="主机地址"
            rules={[{ required: true, message: '请输入主机地址' }]}
          >
            <Input placeholder="例如: localhost 或 192.168.1.100" />
          </Form.Item>
          <Form.Item
            name="port"
            label="端口"
            rules={[{ required: true, message: '请输入端口' }]}
          >
            <InputNumber
              min={1}
              max={65535}
              style={{ width: '100%' }}
              placeholder={
                databaseType === 'oracle' ? '1521' :
                databaseType === 'mysql' ? '3306' :
                databaseType === 'dm' ? '5236' :
                databaseType === 'redis' ? '6379' : '请输入端口'
              }
            />
          </Form.Item>
          {databaseType !== 'redis' && (
            <>
              <Form.Item
                name="database"
                label={databaseType === 'oracle' ? 'SID/服务名' : databaseType === 'dm' ? 'Schema' : '数据库名'}
                rules={[{ required: true, message: `请输入${databaseType === 'oracle' ? 'SID/服务名' : databaseType === 'dm' ? 'Schema' : '数据库名'}` }]}
              >
                <Input
                  placeholder={
                    databaseType === 'oracle' ? '例如: ORCL 或 XE' :
                    databaseType === 'mysql' ? '例如: testdb' :
                    databaseType === 'dm' ? '例如: SYSDBA' : ''
                  }
                />
              </Form.Item>
              <Form.Item
                name="username"
                label="用户名"
                rules={[{ required: true, message: '请输入用户名' }]}
              >
                <Input placeholder="请输入数据库用户名" />
              </Form.Item>
            </>
          )}
          <Form.Item
            name="password"
            label="密码"
            rules={databaseType === 'redis' ? [] : [{ required: true, message: '请输入密码' }]}
          >
            <Input.Password placeholder={databaseType === 'redis' ? '密码（可选）' : '请输入密码'} />
          </Form.Item>
          {databaseType === 'oracle' && (
            <Form.Item
              name="schema"
              label="Schema（可选）"
            >
              <Input placeholder="例如: SCOTT" />
            </Form.Item>
          )}
          {databaseType !== 'redis' && (
            <Form.Item
              name="autoCommit"
              label="自动提交"
              valuePropName="checked"
            >
              <Switch />
            </Form.Item>
          )}
        </Form>
      </Modal>
    </div>
  );
};

export default ConnectionManager;

