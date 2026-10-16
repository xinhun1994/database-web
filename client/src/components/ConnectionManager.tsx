import React, { useState, useEffect, useMemo, useRef } from 'react';
import {
  Table,
  Button,
  Modal,
  Form,
  Input,
  Select,
  InputNumber,
  Switch,
  Radio,
  message,
  Popconfirm,
  Space,
  notification,
  Typography,
  Tabs,
  Tag,
  List,
  Card,
  Checkbox,
} from 'antd';
import { PlusOutlined, EditOutlined, DeleteOutlined, CheckCircleOutlined, ApartmentOutlined, SearchOutlined, MinusCircleOutlined, CopyOutlined, UploadOutlined, DownloadOutlined } from '@ant-design/icons';
import api from '../utils/api';
import { ConnectionConfig, Result, ConnectionGroup, ConnectionGroupDetail } from '../types';

const ConnectionManager: React.FC = () => {
  const [activeTab, setActiveTab] = useState<string>('connections');
  
  // 连接管理相关状态
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [loading, setLoading] = useState(false);
  const [modalVisible, setModalVisible] = useState(false);
  const [editingId, setEditingId] = useState<number | undefined>();
  const [form] = Form.useForm();
  // @AI-Begin PgFc1 20260721 Claude
  const [databaseType, setDatabaseType] = useState<'oracle' | 'mysql' | 'dm' | 'gaussdb' | 'postgresql' | 'redis' | 'kafka' | undefined>();
  // @AI-End PgFc1 20260721 Claude
  const [redisClusterMode, setRedisClusterMode] = useState<boolean>(false);
  // @AI-Begin K8jR2 20260706 Claude
  const [testLoading, setTestLoading] = useState(false);
  // @AI-End K8jR2 20260706 Claude

  // 分组管理相关状态
  const [groups, setGroups] = useState<ConnectionGroupDetail[]>([]);
  const [groupLoading, setGroupLoading] = useState(false);
  const [groupModalVisible, setGroupModalVisible] = useState(false);
  const [editingGroupId, setEditingGroupId] = useState<number | undefined>();
  const [groupForm] = Form.useForm();
  const [groupConnectionsModalVisible, setGroupConnectionsModalVisible] = useState(false);
  const [currentGroupId, setCurrentGroupId] = useState<number | undefined>();
  const [connectionSearchText, setConnectionSearchText] = useState<string>('');
  const [selectedConnectionIds, setSelectedConnectionIds] = useState<number[]>([]);
  const importInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (activeTab === 'connections') {
      loadConnections();
    } else if (activeTab === 'groups') {
      loadGroups();
    }
  }, [activeTab]);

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
    setRedisClusterMode(false);
    form.resetFields();
    form.setFieldsValue({
      autoCommit: true,
      // @AI-Begin Fd7Ev 20260625 Claude
      env: 'DEV',
      writeProtection: 'NONE',
      // @AI-End Fd7Ev 20260625 Claude
      // @AI-Begin Pq3Mn 20260706 Claude
      dynamicParams: [],
      // @AI-End Pq3Mn 20260706 Claude
      // @AI-Begin L5fGt 20260708 Claude
      connectType: 'SID',
      // @AI-End L5fGt 20260708 Claude
      // @AI-Begin Aw3Ud 20261009 Claude Code
      oracleLoginRole: 'DEFAULT',
      // @AI-End Aw3Ud 20261009 Claude Code
      username: '',
      password: '',
      database: '',
      host: '',
      port: undefined,
      schema: '',
      redisClusterMode: false,
      redisClusterNodes: undefined,
    });
    setModalVisible(true);
  };

  const handleEdit = (record: ConnectionConfig) => {
    setEditingId(record.id);
    setDatabaseType(record.databaseType);
    
    // 处理动态参数：如果是字符串则解析为对象，如果是对象则直接使用
    let dynamicParams: Record<string, string> = {};
    if (record.dynamicParams) {
      if (typeof record.dynamicParams === 'string') {
        try {
          dynamicParams = JSON.parse(record.dynamicParams);
        } catch (e) {
          console.warn('解析动态参数失败', e);
          dynamicParams = {};
        }
      } else {
        dynamicParams = record.dynamicParams;
      }
    }
    
    // 提取Redis集群配置
    let redisClusterMode = false;
    let redisClusterNodes = undefined;
    if (record.databaseType === 'redis') {
      redisClusterMode = dynamicParams.redisClusterMode === 'true';
      redisClusterNodes = dynamicParams.redisClusterNodes;
      // 从dynamicParams中移除集群配置，避免在动态参数列表中显示
      delete dynamicParams.redisClusterMode;
      delete dynamicParams.redisClusterNodes;
    }
    setRedisClusterMode(redisClusterMode);
    
    // 转换为表单需要的格式：数组格式 [{key: 'param1', value: 'value1'}, ...]
    const paramsArray = Object.entries(dynamicParams)
      .filter(([key]) => key && key.trim()) // 过滤掉空的key
      .map(([key, value]) => ({
        key,
        value: value || '',
      }));
    
    form.setFieldsValue({
      ...record,
      redisClusterMode: redisClusterMode,
      redisClusterNodes: redisClusterNodes,
      // @AI-Begin Rt7Ws 20260706 Claude
      dynamicParams: record.databaseType === 'redis' ? undefined : paramsArray,
      // @AI-End Rt7Ws 20260706 Claude
    });
    setModalVisible(true);
  };

  // 复制连接：以当前记录为模板，打开”新建连接”弹窗
  const handleCopy = (record: ConnectionConfig) => {
    setEditingId(undefined);
    setDatabaseType(record.databaseType);

    // 处理动态参数，复用与编辑相同的解析逻辑
    let dynamicParams: Record<string, string> = {};
    if (record.dynamicParams) {
      if (typeof record.dynamicParams === 'string') {
        const trimmed = record.dynamicParams.trim();
        if (trimmed) {
          try {
            dynamicParams = JSON.parse(trimmed);
          } catch (e) {
            console.warn('解析动态参数失败', e);
            dynamicParams = {};
          }
        }
      } else {
        dynamicParams = record.dynamicParams;
      }
    }

    let redisClusterMode = false;
    let redisClusterNodes = undefined as any;
    if (record.databaseType === 'redis') {
      redisClusterMode = dynamicParams.redisClusterMode === 'true';
      redisClusterNodes = (dynamicParams as any).redisClusterNodes;
      delete (dynamicParams as any).redisClusterMode;
      delete (dynamicParams as any).redisClusterNodes;
    }
    setRedisClusterMode(redisClusterMode);

    const paramsArray = Object.entries(dynamicParams)
      .filter(([key]) => key && key.trim())
      .map(([key, value]) => ({
        key,
        value: value || '',
      }));

    // 名称加后缀，id 清空，其它字段复用
    form.setFieldsValue({
      ...record,
      id: undefined,
      name: `${record.name}_副本`,
      redisClusterMode,
      redisClusterNodes,
      // @AI-Begin Xy9Zb 20260706 Claude
      dynamicParams: record.databaseType === 'redis' ? undefined : paramsArray,
      // @AI-End Xy9Zb 20260706 Claude
    });
    setModalVisible(true);
  };

  // @AI-Begin PgFc2 20260721 Claude
  const handleDatabaseTypeChange = (value: 'oracle' | 'mysql' | 'dm' | 'gaussdb' | 'postgresql' | 'redis' | 'kafka') => {
  // @AI-End PgFc2 20260721 Claude
    setDatabaseType(value);
    setRedisClusterMode(false);
    // 切换数据库类型时，重置相关字段
    if (value === 'redis') {
      form.setFieldsValue({
        database: undefined,
        username: undefined,
        schema: undefined,
        autoCommit: undefined,
        redisClusterMode: false,
        redisClusterNodes: undefined,
        host: undefined,
        port: undefined,
      });
    } else if (value === 'kafka') {
      form.setFieldsValue({
        autoCommit: true,
        redisClusterMode: false,
        redisClusterNodes: undefined,
        database: '',
        username: '',
        password: '',
        schema: undefined,
        port: form.getFieldValue('port') || 9092,
      });
    // @AI-Begin N9cHj 20260708 Claude
    } else if (value === 'oracle') {
      form.setFieldsValue({
        autoCommit: true,
        redisClusterMode: false,
        redisClusterNodes: undefined,
        connectType: 'SID',
        // @AI-Begin Bx8Ve 20261009 Claude Code
        oracleLoginRole: 'DEFAULT',
        // @AI-End Bx8Ve 20261009 Claude Code
      });
    // @AI-End N9cHj 20260708 Claude
    } else {
      form.setFieldsValue({
        autoCommit: true,
        redisClusterMode: false,
        redisClusterNodes: undefined,
      });
    }

    // GaussDB 默认端口 8000（你们环境常用），并提示多主机可在 host 中携带端口列表
    if (value === 'gaussdb') {
      const currentPort = form.getFieldValue('port');
      if (!currentPort) {
        form.setFieldsValue({ port: 8000 });
      }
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
      // 兼容：后端期望 dynamicParams 为对象(Map)，但列表返回的 dynamicParams 可能是 JSON 字符串
      let dynamicParamsToSend: any = record.dynamicParams;
      if (typeof record.dynamicParams === 'string') {
        const trimmed = record.dynamicParams.trim();
        if (trimmed) {
          try {
            dynamicParamsToSend = JSON.parse(trimmed);
          } catch (e) {
            // 解析失败则不传，避免后端反序列化报错影响连接测试
            dynamicParamsToSend = undefined;
          }
        } else {
          dynamicParamsToSend = undefined;
        }
      }

      const payload: any = {
        ...record,
        dynamicParams: dynamicParamsToSend,
      };

      const result = await api.post('/connection/test', payload) as Result<{success: boolean, message: string}>;
      // 检查响应结构：result 是 Result 对象，包含 code, message, data
      // data 是 {success: boolean, message: string} 对象
      if (result.code === 200 && result.data?.success === true) {
        // 使用 notification 显示更美观的成功提示
        const dbTypeMap: Record<string, string> = {
          oracle: 'Oracle',
          mysql: 'MySQL',
          dm: '达梦 (DM)',
          gaussdb: 'GaussDB（华为高斯）',
          // @AI-Begin PgFc3 20260721 Claude
          postgresql: 'PostgreSQL',
          // @AI-End PgFc3 20260721 Claude
          redis: 'Redis',
          kafka: 'Kafka',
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
                  <Typography.Text strong style={{ marginLeft: 8 }}>
                    {record.databaseType === 'gaussdb' ? record.host : `${record.host}:${record.port}`}
                  </Typography.Text>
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
        
        // 处理Redis集群配置
        if (values.redisClusterMode && values.redisClusterNodes) {
          // 集群模式下，host和port可以为空或使用默认值（实际不使用）
          if (!values.host || values.host.trim() === '') {
            values.host = 'cluster'; // 使用占位符，实际不使用
          }
          if (!values.port) {
            values.port = 6379; // 使用默认端口，实际不使用
          }
          
          // 将集群配置存储到dynamicParams中
          if (!values.dynamicParams) {
            values.dynamicParams = {};
          }
          if (typeof values.dynamicParams === 'object' && !Array.isArray(values.dynamicParams)) {
            values.dynamicParams.redisClusterMode = 'true';
            values.dynamicParams.redisClusterNodes = values.redisClusterNodes;
          } else {
            values.dynamicParams = {
              redisClusterMode: 'true',
              redisClusterNodes: values.redisClusterNodes,
            };
          }
        } else {
          // 非集群模式，清除集群配置
          if (values.dynamicParams && typeof values.dynamicParams === 'object' && !Array.isArray(values.dynamicParams)) {
            delete values.dynamicParams.redisClusterMode;
            delete values.dynamicParams.redisClusterNodes;
            if (Object.keys(values.dynamicParams).length === 0) {
              values.dynamicParams = undefined;
            }
          }
        }
        // 移除临时字段
        delete values.redisClusterMode;
        delete values.redisClusterNodes;
      }

      if (values.databaseType === 'kafka') {
        values.database = values.database || '';
        values.username = values.username || '';
        values.password = values.password || '';
        values.schema = undefined;
        values.autoCommit = undefined;
      }
      
      // 处理动态参数：将数组格式转换为对象格式
      if (values.dynamicParams && Array.isArray(values.dynamicParams)) {
        const paramsObj: Record<string, string> = {};
        values.dynamicParams.forEach((item: { key: string; value: string }) => {
          if (item.key && item.key.trim()) {
            paramsObj[item.key.trim()] = item.value || '';
          }
        });
        values.dynamicParams = Object.keys(paramsObj).length > 0 ? paramsObj : undefined;
      } else if (values.dynamicParams && typeof values.dynamicParams === 'object') {
        // 已经是对象格式，保持不变
      } else {
        values.dynamicParams = undefined;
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

  // @AI-Begin L5mN9 20260706 Claude
  const handleFormTest = async () => {
    setTestLoading(true);
    try {
      const rawValues = form.getFieldsValue();

      // 基本校验：数据库类型必填
      if (!rawValues.databaseType) {
        message.warning('请先选择数据库类型');
        return;
      }

      const values = { ...rawValues };

      // Redis 类型处理
      if (values.databaseType === 'redis') {
        values.database = values.database || '';
        values.username = values.username || '';
        values.schema = undefined;
        values.autoCommit = undefined;

        if (values.redisClusterMode && values.redisClusterNodes) {
          if (!values.host || values.host.trim() === '') {
            values.host = 'cluster';
          }
          if (!values.port) {
            values.port = 6379;
          }
          if (!values.dynamicParams || Array.isArray(values.dynamicParams)) {
            values.dynamicParams = {};
          }
          values.dynamicParams.redisClusterMode = 'true';
          values.dynamicParams.redisClusterNodes = values.redisClusterNodes;
        }
        delete values.redisClusterMode;
        delete values.redisClusterNodes;
      }

      // Kafka 类型处理
      if (values.databaseType === 'kafka') {
        values.database = values.database || '';
        values.username = values.username || '';
        values.password = values.password || '';
        values.schema = undefined;
        values.autoCommit = undefined;
      }

      // 动态参数：数组转对象
      if (values.dynamicParams && Array.isArray(values.dynamicParams)) {
        const paramsObj: Record<string, string> = {};
        values.dynamicParams.forEach((item: { key: string; value: string }) => {
          if (item.key && item.key.trim()) {
            paramsObj[item.key.trim()] = item.value || '';
          }
        });
        values.dynamicParams = Object.keys(paramsObj).length > 0 ? paramsObj : undefined;
      }

      // @AI-Begin K8mP2 20260707 Claude
      // 剔除连接表非连接字段，保留后端需要的字段（name 是后端必填字段，不能删除）
      delete values.env;
      // @AI-End K8mP2 20260707 Claude
      delete values.writeProtection;
      delete values.groupId;

      const result = await api.post('/connection/test', values) as Result<{success: boolean, message: string}>;

      if (result.code === 200 && result.data?.success === true) {
        const dbTypeMap: Record<string, string> = {
          oracle: 'Oracle',
          mysql: 'MySQL',
          dm: '达梦 (DM)',
          gaussdb: 'GaussDB（华为高斯）',
          // @AI-Begin PgFc4 20260721 Claude
          postgresql: 'PostgreSQL',
          // @AI-End PgFc4 20260721 Claude
          redis: 'Redis',
          kafka: 'Kafka',
        };
        const dbTypeName = dbTypeMap[values.databaseType] || values.databaseType;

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
                  <Typography.Text strong style={{ marginLeft: 8 }}>
                    {values.databaseType === 'gaussdb' ? values.host : `${values.host}:${values.port}`}
                  </Typography.Text>
                </div>
                {values.database && (
                  <div style={{ marginBottom: 6 }}>
                    <Typography.Text type="secondary" style={{ fontSize: '12px' }}>数据库：</Typography.Text>
                    <Typography.Text strong style={{ marginLeft: 8 }}>{values.database}</Typography.Text>
                  </div>
                )}
                {values.username && (
                  <div>
                    <Typography.Text type="secondary" style={{ fontSize: '12px' }}>用户名：</Typography.Text>
                    <Typography.Text strong style={{ marginLeft: 8 }}>{values.username}</Typography.Text>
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
    } finally {
      setTestLoading(false);
    }
  };
  // @AI-End L5mN9 20260706 Claude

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
    // @AI-Begin Cl3Ev 20260625 Claude
    {
      title: '环境',
      dataIndex: 'env',
      key: 'env',
      render: (value: string) => {
        const env = value || 'DEV';
        const colorMap: Record<string, string> = {
          DEV: 'default',
          TEST: 'blue',
          STAGING: 'orange',
          PROD: 'red',
        };
        return <Tag color={colorMap[env] || 'default'}>{env}</Tag>;
      },
    },
    {
      title: '写保护',
      dataIndex: 'writeProtection',
      key: 'writeProtection',
      render: (value: string) => {
        const wp = value || 'NONE';
        if (wp === 'NONE') {
          return '-';
        }
        return <Tag color={wp === 'READ_ONLY' ? 'red' : 'orange'}>{wp}</Tag>;
      },
    },
    // @AI-End Cl3Ev 20260625 Claude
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
          <Button
            type="link"
            icon={<CopyOutlined />}
            onClick={() => handleCopy(record)}
          >
            复制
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

  // 导出所有连接为 JSON 文件
  const handleExportConnections = () => {
    if (!connections.length) {
      message.info('当前没有可导出的连接');
      return;
    }
    // 导出时不包含 id，避免与目标环境已有 ID 冲突
    const data = connections.map(({ id, ...rest }) => rest);
    const blob = new Blob([JSON.stringify(data, null, 2)], {
      type: 'application/json;charset=utf-8',
    });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'connections-export.json';
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
    message.success('连接导出成功');
  };

  // 点击“导入”按钮
  const handleImportClick = () => {
    importInputRef.current?.click();
  };

  // 处理导入文件
  const handleImportFileChange: React.ChangeEventHandler<HTMLInputElement> = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      const parsed = JSON.parse(text);
      const list: any[] = Array.isArray(parsed) ? parsed : parsed?.connections || [];
      if (!Array.isArray(list) || !list.length) {
        throw new Error('导入文件中未找到连接数据');
      }
      let successCount = 0;
      for (const item of list) {
        try {
          const { id, ...rest } = item;
          await api.post('/connection', rest);
          successCount++;
        } catch (innerErr: any) {
          console.error('导入单条连接失败:', innerErr);
        }
      }
      message.success(`导入完成，成功 ${successCount} 条`);
      loadConnections();
    } catch (err: any) {
      console.error('导入连接失败:', err);
      message.error('导入连接失败: ' + (err.message || '文件格式错误'));
    } finally {
      // 重置 input，否则同一文件无法再次触发 change
      if (e.target) {
        e.target.value = '';
      }
    }
  };

  // 分组管理相关函数
  const loadGroups = async () => {
    setGroupLoading(true);
    try {
      const result = await api.get('/connection-group/details');
      // result 是 Result 包装：{ code, message, data: [...] }
      setGroups(result.data || []);
    } catch (error: any) {
      message.error('加载分组列表失败: ' + error.message);
    } finally {
      setGroupLoading(false);
    }
  };

  const handleAddGroup = () => {
    setEditingGroupId(undefined);
    groupForm.resetFields();
    setGroupModalVisible(true);
  };

  const handleEditGroup = (group: ConnectionGroupDetail) => {
    setEditingGroupId(group.id);
    groupForm.setFieldsValue({
      name: group.name,
      description: group.description,
      connectionIds: group.connections?.map(c => c.id) || [],
    });
    setGroupModalVisible(true);
  };

  const handleDeleteGroup = async (id: number) => {
    try {
      await api.delete(`/connection-group/${id}`);
      message.success('删除成功');
      loadGroups();
    } catch (error: any) {
      message.error('删除失败: ' + error.message);
    }
  };

  const handleGroupSubmit = async () => {
    try {
      const values = await groupForm.validateFields();
      if (editingGroupId) {
        await api.put(`/connection-group/${editingGroupId}`, values);
        message.success('更新成功');
      } else {
        await api.post('/connection-group', values);
        message.success('创建成功');
      }
      setGroupModalVisible(false);
      loadGroups();
    } catch (error: any) {
      message.error('操作失败: ' + error.message);
    }
  };

  const handleManageGroupConnections = (group: ConnectionGroupDetail) => {
    setCurrentGroupId(group.id);
    const connectionIds = group.connections?.map(c => c.id) || [];
    setSelectedConnectionIds(connectionIds);
    setConnectionSearchText('');
    setGroupConnectionsModalVisible(true);
  };

  const handleGroupConnectionsSubmit = async () => {
    if (!currentGroupId) return;
    try {
      await api.put(`/connection-group/${currentGroupId}/connections`, selectedConnectionIds);
      message.success('更新成功');
      setGroupConnectionsModalVisible(false);
      setSelectedConnectionIds([]);
      setConnectionSearchText('');
      loadGroups();
    } catch (error: any) {
      message.error('操作失败: ' + error.message);
    }
  };

  // 过滤连接列表（根据搜索文本）
  const filteredConnections = useMemo(() => {
    if (!connectionSearchText.trim()) {
      return connections;
    }
    const searchLower = connectionSearchText.toLowerCase();
    return connections.filter(conn => {
      // 搜索连接名称
      if (conn.name?.toLowerCase().includes(searchLower)) return true;
      // 搜索数据库类型
      if (conn.databaseType?.toLowerCase().includes(searchLower)) return true;
      // 搜索主机地址
      if (conn.host?.toLowerCase().includes(searchLower)) return true;
      // 搜索端口
      if (conn.port?.toString().includes(searchLower)) return true;
      // 搜索数据库名
      if (conn.database?.toLowerCase().includes(searchLower)) return true;
      // 搜索用户名
      if (conn.username?.toLowerCase().includes(searchLower)) return true;
      return false;
    });
  }, [connections, connectionSearchText]);

  // 处理连接选择
  const handleConnectionToggle = (connectionId: number, checked: boolean) => {
    if (checked) {
      setSelectedConnectionIds([...selectedConnectionIds, connectionId]);
    } else {
      setSelectedConnectionIds(selectedConnectionIds.filter(id => id !== connectionId));
    }
  };

  // 全选/取消全选
  const handleSelectAll = (checked: boolean) => {
    if (checked) {
      const allIds = filteredConnections.map(conn => conn.id).filter((id): id is number => id !== undefined);
      const combinedIds = [...selectedConnectionIds, ...allIds];
      const newIds = Array.from(new Set(combinedIds));
      setSelectedConnectionIds(newIds);
    } else {
      const filteredIds = filteredConnections.map(conn => conn.id).filter((id): id is number => id !== undefined);
      setSelectedConnectionIds(selectedConnectionIds.filter(id => !filteredIds.includes(id)));
    }
  };

  // 连接列表表格列定义
  const connectionTableColumns = [
    {
      title: (
        <Checkbox
          indeterminate={
            filteredConnections.length > 0 &&
            filteredConnections.some(conn => selectedConnectionIds.includes(conn.id!)) &&
            !filteredConnections.every(conn => selectedConnectionIds.includes(conn.id!))
          }
          checked={
            filteredConnections.length > 0 &&
            filteredConnections.every(conn => selectedConnectionIds.includes(conn.id!))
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
          checked={record.id !== undefined && selectedConnectionIds.includes(record.id)}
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

  const groupColumns = [
    {
      title: '分组名称',
      dataIndex: 'name',
      key: 'name',
    },
    {
      title: '描述',
      dataIndex: 'description',
      key: 'description',
      render: (text: string) => text || '-',
    },
    {
      title: '连接数量',
      key: 'connectionCount',
      render: (_: any, record: ConnectionGroupDetail) => (
        <Tag color="blue">{record.connections?.length || 0}</Tag>
      ),
    },
    {
      title: '连接列表',
      key: 'connections',
      render: (_: any, record: ConnectionGroupDetail) => (
        <Space wrap>
          {record.connections?.slice(0, 3).map(conn => (
            <Tag key={conn.id}>{conn.name}</Tag>
          ))}
          {record.connections && record.connections.length > 3 && (
            <Tag>+{record.connections.length - 3}</Tag>
          )}
        </Space>
      ),
    },
    {
      title: '操作',
      key: 'action',
      render: (_: any, record: ConnectionGroupDetail) => (
        <Space>
          <Button
            type="link"
            icon={<EditOutlined />}
            onClick={() => handleEditGroup(record)}
          >
            编辑
          </Button>
          <Button
            type="link"
            icon={<ApartmentOutlined />}
            onClick={() => handleManageGroupConnections(record)}
          >
            管理连接
          </Button>
          <Popconfirm
            title="确定删除吗？"
            onConfirm={() => record.id && handleDeleteGroup(record.id)}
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
      <Tabs activeKey={activeTab} onChange={setActiveTab}>
        <Tabs.TabPane tab="连接管理" key="connections">
          <div style={{ marginBottom: 16, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <Space>
              <Button type="primary" icon={<PlusOutlined />} onClick={handleAdd}>
                新建连接
              </Button>
              <Button icon={<DownloadOutlined />} onClick={handleExportConnections}>
                导出连接
              </Button>
              <Button icon={<UploadOutlined />} onClick={handleImportClick}>
                导入连接
              </Button>
              <input
                type="file"
                accept="application/json"
                ref={importInputRef}
                style={{ display: 'none' }}
                onChange={handleImportFileChange}
              />
            </Space>
            <Input
              placeholder="搜索连接（名称、类型、主机、端口、数据库、用户名）"
              prefix={<SearchOutlined />}
              value={connectionSearchText}
              onChange={(e) => setConnectionSearchText(e.target.value)}
              allowClear
              style={{ width: 350 }}
            />
          </div>
          <Table
            columns={columns}
            dataSource={filteredConnections}
            rowKey="id"
            loading={loading}
            pagination={{
              showSizeChanger: true,
              showTotal: (total) => `共 ${total} 条`,
            }}
          />
        </Tabs.TabPane>
        
        <Tabs.TabPane tab="分组管理" key="groups">
          <div style={{ marginBottom: 16 }}>
            <Button type="primary" icon={<PlusOutlined />} onClick={handleAddGroup}>
              新建分组
            </Button>
          </div>
          <Table
            columns={groupColumns}
            dataSource={groups}
            rowKey="id"
            loading={groupLoading}
            expandable={{
              expandedRowRender: (record: ConnectionGroupDetail) => (
                <List
                  bordered
                  dataSource={record.connections || []}
                  renderItem={(conn) => (
                    <List.Item>
                      <Space>
                        <Tag>{conn.databaseType}</Tag>
                        <Typography.Text strong>{conn.name}</Typography.Text>
                        <Typography.Text type="secondary">
                          {conn.host}:{conn.port}
                        </Typography.Text>
                        {conn.database && (
                          <Typography.Text type="secondary">
                            {conn.database}
                          </Typography.Text>
                        )}
                      </Space>
                    </List.Item>
                  )}
                  locale={{ emptyText: '该分组暂无连接' }}
                />
              ),
            }}
          />
        </Tabs.TabPane>
      </Tabs>

      {/* 连接编辑模态框 */}
      <Modal
        title={editingId ? '编辑连接' : '新建连接'}
        open={modalVisible}
        onCancel={() => {
          setModalVisible(false);
          setDatabaseType(undefined);
          setRedisClusterMode(false);
        }}
        width={600}
        footer={
          // @AI-Begin V7dP3 20260706 Claude
          [
            <Button key="test" onClick={handleFormTest} loading={testLoading}>
              测试连接
            </Button>,
            <Button key="cancel" onClick={() => {
              setModalVisible(false);
              setDatabaseType(undefined);
              setRedisClusterMode(false);
            }}>
              取消
            </Button>,
            <Button key="submit" type="primary" onClick={handleSubmit}>
              确定
            </Button>,
          ]
          // @AI-End V7dP3 20260706 Claude
        }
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
                <Select.Option value="gaussdb">GaussDB (华为高斯)</Select.Option>
                {/* @AI-Begin PgFc5 20260721 Claude */}
                <Select.Option value="postgresql">PostgreSQL</Select.Option>
                {/* @AI-End PgFc5 20260721 Claude */}
              <Select.Option value="redis">Redis</Select.Option>
              <Select.Option value="kafka">Kafka</Select.Option>
            </Select>
          </Form.Item>
          <Form.Item
            name="host"
            label="主机地址"
            rules={[
              {
                validator: (_: any, value: string) => {
                  // 如果是Redis集群模式，host不是必填
                  if (databaseType === 'redis' && redisClusterMode) {
                    return Promise.resolve();
                  }
                  if (!value || value.trim() === '') {
                    if (databaseType === 'kafka') {
                      return Promise.reject(new Error('请输入 Broker 地址（可多 host:port 逗号分隔）'));
                    }
                    return Promise.reject(new Error('请输入主机地址'));
                  }
                  return Promise.resolve();
                },
              },
            ]}
          >
            <Input
              disabled={databaseType === 'redis' && redisClusterMode}
              placeholder={
                databaseType === 'gaussdb'
                  ? '例如: 3.151.15.139:8000,3.151.15.17:8000'
                  : databaseType === 'kafka'
                  ? '例如: broker1:9092,broker2:9092 或 localhost'
                  : '例如: localhost 或 192.168.1.100'
              }
            />
          </Form.Item>
          <Form.Item
            name="port"
            label="端口"
            rules={[
              {
                validator: (_: any, value: number) => {
                  if (databaseType === 'redis' && redisClusterMode) {
                    return Promise.resolve();
                  }
                  if (databaseType === 'kafka') {
                    return Promise.resolve();
                  }
                  if (!value) {
                    return Promise.reject(new Error('请输入端口'));
                  }
                  return Promise.resolve();
                },
              },
            ]}
          >
            <InputNumber
              disabled={databaseType === 'redis' && redisClusterMode}
              min={1}
              max={65535}
              style={{ width: '100%' }}
              placeholder={
                databaseType === 'oracle' ? '1521' :
                databaseType === 'mysql' ? '3306' :
                databaseType === 'dm' ? '5236' :
                databaseType === 'gaussdb' ? '8000' :
                // @AI-Begin PgFc6 20260721 Claude
                databaseType === 'postgresql' ? '5432' :
                // @AI-End PgFc6 20260721 Claude
                databaseType === 'redis' ? '6379' :
                databaseType === 'kafka' ? '9092' : '请输入端口'
              }
            />
          </Form.Item>
          {databaseType !== 'redis' && databaseType !== 'kafka' && (
            <>
              <Form.Item
                name="database"
                // @AI-Begin R5tYg 20260708 Claude
                label={databaseType === 'oracle' ? '数据库标识' : databaseType === 'dm' ? 'Schema' : '数据库名'}
                rules={[{ required: true, message: `请输入${databaseType === 'oracle' ? '数据库标识' : databaseType === 'dm' ? 'Schema' : '数据库名'}` }]}
              >
                <Input
                  placeholder={
                    databaseType === 'oracle' ? '例如: ORCL 或 XEPDB1' :
                    databaseType === 'mysql' ? '例如: testdb' :
                    databaseType === 'dm' ? '例如: SYSDBA' :
                    databaseType === 'gaussdb' ? '例如: zhushuju' :
                    // @AI-Begin PgFc7 20260721 Claude
                    databaseType === 'postgresql' ? '例如: mydb' :
                    // @AI-End PgFc7 20260721 Claude
                    ''
                  }
                />
              </Form.Item>
              {/* @AI-Begin U3vWx 20260708 Claude */}
              {databaseType === 'oracle' && (
                <Form.Item
                  name="connectType"
                  label="连接方式"
                  rules={[{ required: true, message: '请选择连接方式' }]}
                  initialValue="SID"
                >
                  <Radio.Group>
                    <Radio value="SID">SID</Radio>
                    <Radio value="SERVICE_NAME">Service Name</Radio>
                  </Radio.Group>
                </Form.Item>
              )}
              {/* @AI-End U3vWx 20260708 Claude */}
              {/* @AI-Begin Zv6Tc 20261009 Claude Code */}
              {databaseType === 'oracle' && (
                <Form.Item
                  name="oracleLoginRole"
                  label="登录身份"
                  initialValue="DEFAULT"
                  tooltip="以超级管理员身份连接时选 SYSDBA/SYSOPER：用户名须填 SYS，且服务端需启用口令文件认证（REMOTE_LOGIN_PASSWORDFILE=EXCLUSIVE）并已授予该身份，否则仍会报 ORA-01031/ORA-28009"
                >
                  <Select
                    options={[
                      { value: 'DEFAULT', label: '默认（普通用户）' },
                      { value: 'SYSDBA', label: 'SYSDBA（超级管理员）' },
                      { value: 'SYSOPER', label: 'SYSOPER（操作员）' },
                    ]}
                  />
                </Form.Item>
              )}
              {/* @AI-End Zv6Tc 20261009 Claude Code */}
              {/* @AI-End R5tYg 20260708 Claude */}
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
            rules={databaseType === 'redis' || databaseType === 'kafka' ? [] : [{ required: true, message: '请输入密码' }]}
          >
            <Input.Password placeholder={databaseType === 'redis' || databaseType === 'kafka' ? '密码（可选）' : '请输入密码'} />
          </Form.Item>
          {databaseType === 'redis' && (
            <>
              <Form.Item
                name="redisClusterMode"
                label="集群模式"
                valuePropName="checked"
              >
                <Switch
                  onChange={(checked) => {
                    setRedisClusterMode(checked);
                    if (checked) {
                      // 开启集群模式时，清空host和port
                      form.setFieldsValue({ 
                        redisClusterNodes: undefined,
                        host: undefined,
                        port: undefined,
                      });
                    } else {
                      // 关闭集群模式时，清空集群节点
                      form.setFieldsValue({ redisClusterNodes: undefined });
                    }
                  }}
                />
              </Form.Item>
              {redisClusterMode && (
                <Form.Item
                  name="redisClusterNodes"
                  label="集群节点"
                  rules={[
                    { required: true, message: '请输入集群节点' },
                    {
                      validator: (_: any, value: string) => {
                        if (!value || value.trim() === '') {
                          return Promise.reject(new Error('请输入集群节点'));
                        }
                        // 验证节点格式：host:port,host:port
                        const nodes = value.split(',').map(n => n.trim()).filter(n => n);
                        if (nodes.length === 0) {
                          return Promise.reject(new Error('至少需要一个集群节点'));
                        }
                        for (const node of nodes) {
                          const parts = node.split(':');
                          if (parts.length !== 2) {
                            return Promise.reject(new Error(`节点格式错误: ${node}，应为 host:port`));
                          }
                          const port = parseInt(parts[1]);
                          if (isNaN(port) || port < 1 || port > 65535) {
                            return Promise.reject(new Error(`端口无效: ${parts[1]}`));
                          }
                        }
                        return Promise.resolve();
                      },
                    },
                  ]}
                  tooltip="格式：host1:port1,host2:port2,host3:port3（多个节点用逗号分隔）"
                >
                  <Input
                    placeholder="例如: 192.168.1.10:6379,192.168.1.11:6379,192.168.1.12:6379"
                    style={{ fontFamily: 'monospace' }}
                  />
                </Form.Item>
              )}
            </>
          )}
          {/* @AI-Begin PgFc8 20260721 Claude */}
          {(databaseType === 'oracle' || databaseType === 'gaussdb' || databaseType === 'postgresql') && (
            <Form.Item
              name="schema"
              label={(databaseType === 'gaussdb' || databaseType === 'postgresql') ? 'Schema（将写入 currentSchema，可选）' : 'Schema（可选）'}
            >
              <Input placeholder={databaseType === 'gaussdb' ? '例如: fdmp_sc' : databaseType === 'postgresql' ? '例如: public' : '例如: SCOTT'} />
            </Form.Item>
          )}
          {/* @AI-End PgFc8 20260721 Claude */}
          {databaseType !== 'redis' && databaseType !== 'kafka' && (
            <Form.Item
              name="autoCommit"
              label="自动提交"
              valuePropName="checked"
            >
              <Switch />
            </Form.Item>
          )}
          {/* @AI-Begin Fm5Ev 20260625 Claude */}
          <Form.Item name="env" label="环境" tooltip="用于区分连接所属环境，PROD 将以红色醒目标识">
            <Select
              options={[
                { value: 'DEV', label: 'DEV 开发' },
                { value: 'TEST', label: 'TEST 测试' },
                { value: 'STAGING', label: 'STAGING 预发' },
                { value: 'PROD', label: 'PROD 生产' },
              ]}
            />
          </Form.Item>
          {databaseType !== 'redis' && databaseType !== 'kafka' && (
            <Form.Item
              name="writeProtection"
              label="写保护"
              tooltip="NONE 不限制；CONFIRM 写操作需二次确认；READ_ONLY 禁止任何写操作"
            >
              <Select
                options={[
                  { value: 'NONE', label: 'NONE 不限制' },
                  { value: 'CONFIRM', label: 'CONFIRM 写需二次确认' },
                  { value: 'READ_ONLY', label: 'READ_ONLY 只读' },
                ]}
              />
            </Form.Item>
          )}
          {/* @AI-End Fm5Ev 20260625 Claude */}
          <Form.Item
            name="dynamicParams"
            label="动态参数配置"
            tooltip="配置的参数可以在批量执行SQL文件时自动替换SQL中的 ${参数名} 占位符"
          >
            <Form.List name="dynamicParams">
              {(fields, { add, remove }) => (
                <>
                  {fields.map(({ key, name, ...restField }) => (
                    <Space key={key} style={{ display: 'flex', marginBottom: 8 }} align="baseline">
                      <Form.Item
                        {...restField}
                        name={[name, 'key']}
                        rules={[
                          { required: true, message: '请输入参数名' },
                          { pattern: /^[a-zA-Z_][a-zA-Z0-9_]*$/, message: '参数名只能包含字母、数字和下划线，且不能以数字开头' },
                        ]}
                        style={{ marginBottom: 0, width: 200 }}
                      >
                        <Input placeholder="参数名（如：tableName）" />
                      </Form.Item>
                      <Form.Item
                        {...restField}
                        name={[name, 'value']}
                        style={{ marginBottom: 0, flex: 1 }}
                      >
                        <Input placeholder="参数值（可为空，如：users）" />
                      </Form.Item>
                      <MinusCircleOutlined
                        onClick={() => remove(name)}
                        style={{ color: '#ff4d4f', cursor: 'pointer' }}
                      />
                    </Space>
                  ))}
                  <Form.Item style={{ marginBottom: 0 }}>
                    <Button
                      type="dashed"
                      onClick={() => add()}
                      block
                      icon={<PlusOutlined />}
                    >
                      添加参数
                    </Button>
                  </Form.Item>
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    提示：在SQL中使用 {'${参数名}'} 作为占位符，执行时会被自动替换为对应的参数值
                  </Typography.Text>
                </>
              )}
            </Form.List>
          </Form.Item>
        </Form>
      </Modal>

      {/* 分组编辑模态框 */}
      <Modal
        title={editingGroupId ? '编辑分组' : '新建分组'}
        open={groupModalVisible}
        onOk={handleGroupSubmit}
        onCancel={() => {
          setGroupModalVisible(false);
          setEditingGroupId(undefined);
        }}
        width={600}
      >
        <Form form={groupForm} layout="vertical">
          <Form.Item
            name="name"
            label="分组名称"
            rules={[{ required: true, message: '请输入分组名称' }]}
          >
            <Input placeholder="请输入分组名称" />
          </Form.Item>
          <Form.Item
            name="description"
            label="描述"
          >
            <Input.TextArea rows={3} placeholder="请输入分组描述（可选）" />
          </Form.Item>
          <Form.Item
            name="connectionIds"
            label="选择连接"
          >
            <Select
              mode="multiple"
              placeholder="请选择要添加到分组的连接"
              style={{ width: '100%' }}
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
              {connections.map(conn => (
                <Select.Option key={conn.id} value={conn.id}>
                  {conn.name} ({conn.databaseType})
                </Select.Option>
              ))}
            </Select>
          </Form.Item>
        </Form>
      </Modal>

      {/* 分组连接管理模态框 */}
      <Modal
        title="管理分组连接"
        open={groupConnectionsModalVisible}
        onOk={handleGroupConnectionsSubmit}
        onCancel={() => {
          setGroupConnectionsModalVisible(false);
          setCurrentGroupId(undefined);
          setConnectionSearchText('');
          setSelectedConnectionIds([]);
        }}
        width={800}
        okText="保存"
        cancelText="取消"
      >
        <Space direction="vertical" style={{ width: '100%' }} size="middle">
          <Input
            placeholder="搜索连接（名称、类型、主机、数据库）"
            prefix={<SearchOutlined />}
            value={connectionSearchText}
            onChange={(e) => setConnectionSearchText(e.target.value)}
            allowClear
            style={{ marginBottom: 16 }}
          />
          
          <div style={{ marginBottom: 8 }}>
            <Typography.Text strong>
              已选择 {selectedConnectionIds.length} 个连接
            </Typography.Text>
          </div>

          <Table
            columns={connectionTableColumns}
            dataSource={filteredConnections}
            rowKey="id"
            pagination={{
              pageSize: 10,
              showSizeChanger: true,
              showTotal: (total) => `共 ${total} 条`,
            }}
            size="small"
            style={{ maxHeight: 400, overflow: 'auto' }}
          />

          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            提示：一个连接可以属于多个分组。已选择 {selectedConnectionIds.length} 个连接。
          </Typography.Text>
        </Space>
      </Modal>
    </div>
  );
};

export default ConnectionManager;

