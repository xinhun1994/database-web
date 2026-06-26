import React, { useState, useEffect } from 'react';
import {
  Table,
  Button,
  Select,
  Tag,
  Space,
  message,
  Popconfirm,
  Modal,
  Input,
  Typography,
  Tooltip,
  DatePicker,
  Checkbox,
  Form,
} from 'antd';
import {
  DeleteOutlined,
  ReloadOutlined,
  EyeOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  SearchOutlined,
  // @AI-Begin Rk7Wq 20260626 Claude
  StarOutlined,
  // @AI-End Rk7Wq 20260626 Claude
} from '@ant-design/icons';
import api from '../utils/api';
import { QueryHistory as QueryHistoryType, ConnectionConfig } from '../types';
import { formatDateTimeForDisplay } from '../utils/dateFormat';
import type { Dayjs } from 'dayjs';

const { TextArea } = Input;
const { Text } = Typography;

const { RangePicker } = DatePicker;

const QueryHistoryComponent: React.FC = () => {
  const [histories, setHistories] = useState<QueryHistoryType[]>([]);
  const [loading, setLoading] = useState(false);
  const [current, setCurrent] = useState(1);
  const [size, setSize] = useState(20);
  const [total, setTotal] = useState(0);
  const [selectedConnectionId, setSelectedConnectionId] = useState<number | undefined>();
  const [connections, setConnections] = useState<ConnectionConfig[]>([]);
  const [sqlModalVisible, setSqlModalVisible] = useState(false);
  const [selectedSql, setSelectedSql] = useState<string>('');
  const [searchKeyword, setSearchKeyword] = useState<string>('');
  const [clearModalVisible, setClearModalVisible] = useState(false);
  const [clearAll, setClearAll] = useState(false);
  const [clearLoading, setClearLoading] = useState(false);
  const [clearRange, setClearRange] = useState<[Dayjs | null, Dayjs | null] | null>(null);
  // @AI-Begin mT3Xp 20260626 Claude
  const [favoriteModalVisible, setFavoriteModalVisible] = useState(false);
  const [favoriteSql, setFavoriteSql] = useState<string>('');
  const [favoriteLoading, setFavoriteLoading] = useState(false);
  const [favoriteForm] = Form.useForm();
  // @AI-End mT3Xp 20260626 Claude

  useEffect(() => {
    loadConnections();
  }, []);

  useEffect(() => {
    loadHistories();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [current, size, selectedConnectionId]);

  // 搜索关键词变化时，延迟搜索（避免频繁请求）
  useEffect(() => {
    const timer = setTimeout(() => {
      if (searchKeyword !== undefined) {
        setCurrent(1); // 搜索时重置到第一页
        loadHistories();
      }
    }, 500); // 500ms 防抖

    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchKeyword]);

  const loadConnections = async () => {
    try {
      const result = await api.get('/connection');
      // @AI-Begin f9K3s 20260512 @@Qoder
      // 排除 Redis / Kafka（仅 SQL 执行记录）
      const filteredConnections = (result.data || []).filter(
        (conn: ConnectionConfig) => conn.databaseType !== 'redis' && conn.databaseType !== 'kafka'
      );
      // @AI-End f9K3s 20260512 @@Qoder
      setConnections(filteredConnections);
    } catch (error: any) {
      message.error('加载连接列表失败: ' + error.message);
    }
  };

  const loadHistories = async () => {
    setLoading(true);
    try {
      let result;
      const params: any = { current, size };
      
      // 如果有搜索关键词，添加到参数中
      if (searchKeyword && searchKeyword.trim()) {
        params.keyword = searchKeyword.trim();
      }
      
      if (selectedConnectionId) {
        // 使用指定连接的接口
        result = await api.get(`/query-history/connection/${selectedConnectionId}`, {
          params,
        });
      } else {
        // 使用通用查询接口
        result = await api.get('/query-history', {
          params,
        });
      }
      setHistories(result.data?.records || []);
      setTotal(result.data?.total || 0);
    } catch (error: any) {
      message.error('加载执行记录失败: ' + error.message);
    } finally {
      setLoading(false);
    }
  };

  const handleSearch = () => {
    setCurrent(1); // 搜索时重置到第一页
    loadHistories();
  };

  const handleDelete = async (id: number) => {
    try {
      await api.delete(`/query-history/${id}`);
      message.success('删除成功');
      loadHistories();
    } catch (error: any) {
      message.error('删除失败: ' + error.message);
    }
  };

  const handleViewSql = (sql: string) => {
    setSelectedSql(sql);
    setSqlModalVisible(true);
  };
  
  const resetClearForm = () => {
    setClearRange(null);
    setClearAll(false);
  };
  
  const openClearModal = () => {
    resetClearForm();
    setClearModalVisible(true);
  };
  
  const closeClearModal = () => {
    setClearModalVisible(false);
    resetClearForm();
  };
  
  const handleClearRecords = async () => {
    if (!clearAll && (!clearRange || !clearRange[0] || !clearRange[1])) {
      message.warning('请选择完整的执行时间范围');
      return;
    }
    
    setClearLoading(true);
    try {
      const payload: any = {
        deleteAll: clearAll,
      };
      
      if (!clearAll && clearRange && clearRange[0] && clearRange[1]) {
        payload.startTime = clearRange[0].format('YYYY-MM-DD HH:mm:ss');
        payload.endTime = clearRange[1].format('YYYY-MM-DD HH:mm:ss');
      }
      
      const result = await api.post('/query-history/clear', payload);
      const deleted = result?.data ?? 0;
      message.success(`已清除 ${deleted} 条执行记录`);
      closeClearModal();
      loadHistories();
    } catch (error: any) {
      message.error('清除失败: ' + error.message);
    } finally {
      setClearLoading(false);
    }
  };

  // @AI-Begin nP5Lz 20260626 Claude
  const openFavoriteModal = (sql: string) => {
    setFavoriteSql(sql);
    favoriteForm.resetFields();
    setFavoriteModalVisible(true);
  };

  const handleSaveFavorite = async () => {
    const values = await favoriteForm.validateFields();
    setFavoriteLoading(true);
    try {
      await api.post('/sql-snippets', { name: values.name, content: favoriteSql, shared: false });
      message.success('已收藏到"我的SQL"');
      setFavoriteModalVisible(false);
    } catch (e: any) {
      message.error(`收藏失败: ${e.message || e}`);
    } finally {
      setFavoriteLoading(false);
    }
  };
  // @AI-End nP5Lz 20260626 Claude

  const formatExecutionTime = (ms?: number) => {
    if (!ms) return '-';
    if (ms < 1000) {
      return `${ms}ms`;
    }
    return `${(ms / 1000).toFixed(2)}s`;
  };

  const columns = [
    {
      title: 'ID',
      dataIndex: 'id',
      key: 'id',
      width: 80,
    },
    {
      title: '连接名称',
      dataIndex: 'connectionName',
      key: 'connectionName',
      width: 150,
    },
    {
      title: '执行用户',
      dataIndex: 'username',
      key: 'username',
      width: 120,
      render: (username: string) => username || '-',
    },
    {
      title: 'SQL类型',
      dataIndex: 'sqlType',
      key: 'sqlType',
      width: 100,
      render: (type: string) => (
        <Tag color={getSqlTypeColor(type)}>{type || 'UNKNOWN'}</Tag>
      ),
    },
    {
      title: '执行状态',
      dataIndex: 'executionStatus',
      key: 'executionStatus',
      width: 100,
      render: (status: string) => {
        if (status === 'SUCCESS') {
          return (
            <Tag icon={<CheckCircleOutlined />} color="success">
              成功
            </Tag>
          );
        } else if (status === 'FAILED') {
          return (
            <Tag icon={<CloseCircleOutlined />} color="error">
              失败
            </Tag>
          );
        }
        return <Tag>{status || '-'}</Tag>;
      },
    },
    {
      title: 'SQL语句',
      dataIndex: 'sql',
      key: 'sql',
      ellipsis: {
        showTitle: false,
      },
      render: (sql: string) => (
        <Tooltip title={sql}>
          <Text
            style={{ cursor: 'pointer', color: '#1890ff' }}
            onClick={() => handleViewSql(sql)}
            ellipsis
          >
            {sql}
          </Text>
        </Tooltip>
      ),
    },
    {
      title: '影响行数',
      dataIndex: 'affectedRows',
      key: 'affectedRows',
      width: 100,
      render: (rows: number) => (rows !== null && rows !== undefined ? rows : '-'),
    },
    {
      title: '执行耗时',
      dataIndex: 'executionTimeMs',
      key: 'executionTimeMs',
      width: 120,
      render: (ms: number) => formatExecutionTime(ms),
    },
    {
      title: '执行时间',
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
      title: '错误信息',
      dataIndex: 'errorMessage',
      key: 'errorMessage',
      width: 200,
      ellipsis: {
        showTitle: false,
      },
      render: (error: string) => (
        error ? (
          <Tooltip title={error}>
            <Text type="danger" ellipsis style={{ maxWidth: 200 }}>
              {error}
            </Text>
          </Tooltip>
        ) : '-'
      ),
    },
    {
      title: '操作',
      key: 'action',
      // @AI-Begin Jp2Rv 20260626 Claude
      width: 230,
      // @AI-End Jp2Rv 20260626 Claude
      fixed: 'right' as const,
      render: (_: any, record: QueryHistoryType) => (
        <Space>
          <Button
            type="link"
            size="small"
            icon={<EyeOutlined />}
            onClick={() => handleViewSql(record.sql)}
          >
            查看
          </Button>
          {/* @AI-Begin Wc9Bv 20260626 Claude */}
          <Tooltip title="收藏到我的SQL">
            <Button
              type="link"
              size="small"
              icon={<StarOutlined />}
              onClick={() => openFavoriteModal(record.sql)}
            >
              收藏
            </Button>
          </Tooltip>
          {/* @AI-End Wc9Bv 20260626 Claude */}
          <Popconfirm
            title="确定要删除这条记录吗？"
            onConfirm={() => handleDelete(record.id!)}
            okText="确定"
            cancelText="取消"
          >
            <Button type="link" size="small" danger icon={<DeleteOutlined />}>
              删除
            </Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  const getSqlTypeColor = (type: string) => {
    const colorMap: Record<string, string> = {
      SELECT: 'blue',
      INSERT: 'green',
      UPDATE: 'orange',
      DELETE: 'red',
      CREATE: 'purple',
      DROP: 'volcano',
      ALTER: 'cyan',
      TRUNCATE: 'magenta',
    };
    return colorMap[type] || 'default';
  };

  return (
    <div>
      <div style={{ marginBottom: 16, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <Space>
          <Select
            style={{ width: 200 }}
            placeholder="筛选连接"
            allowClear
            value={selectedConnectionId}
            onChange={(value) => {
              setSelectedConnectionId(value);
              setCurrent(1);
            }}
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
                {conn.name}
              </Select.Option>
            ))}
          </Select>
          <Input.Search
            placeholder="搜索SQL、连接名称、用户名等"
            allowClear
            value={searchKeyword}
            onChange={(e) => setSearchKeyword(e.target.value)}
            onSearch={handleSearch}
            onPressEnter={handleSearch}
            style={{ width: 300 }}
            enterButton
          />
          <Button icon={<ReloadOutlined />} onClick={loadHistories}>
            刷新
          </Button>
          <Button danger icon={<DeleteOutlined />} onClick={openClearModal}>
            清除记录
          </Button>
        </Space>
      </div>

      <Table
        columns={columns}
        dataSource={histories}
        rowKey="id"
        loading={loading}
        // @AI-Begin Tp8Qr 20260626 Claude
        scroll={{ x: 1530 }}
        // @AI-End Tp8Qr 20260626 Claude
        pagination={{
          current,
          pageSize: size,
          total,
          showSizeChanger: true,
          showQuickJumper: true,
          showTotal: (total) => `共 ${total} 条`,
          onChange: (page, pageSize) => {
            setCurrent(page);
            setSize(pageSize);
          },
        }}
      />
      
      <Modal
        title="清除执行记录"
        open={clearModalVisible}
        onOk={handleClearRecords}
        onCancel={closeClearModal}
        confirmLoading={clearLoading}
        destroyOnClose
      >
        <Space direction="vertical" size="middle" style={{ width: '100%' }}>
          <Checkbox
            checked={clearAll}
            onChange={(e) => setClearAll(e.target.checked)}
          >
            全部清除
          </Checkbox>
          {!clearAll && (
            <div>
              <RangePicker
                showTime
                allowClear
                value={clearRange}
                onChange={(values) => setClearRange(values)}
                style={{ width: '100%' }}
                format="YYYY-MM-DD HH:mm:ss"
              />
              <Text type="secondary" style={{ display: 'block', marginTop: 8 }}>
                将删除所选时间范围内的执行记录
              </Text>
            </div>
          )}
        </Space>
      </Modal>

      <Modal
        title="SQL语句"
        open={sqlModalVisible}
        onCancel={() => setSqlModalVisible(false)}
        footer={[
          <Button key="close" onClick={() => setSqlModalVisible(false)}>
            关闭
          </Button>,
        ]}
        width={800}
      >
        <TextArea
          value={selectedSql}
          readOnly
          rows={15}
          style={{ fontFamily: 'monospace' }}
        />
      </Modal>

      {/* @AI-Begin Hv2Ks 20260626 Claude */}
      <Modal
        title="收藏到我的SQL"
        open={favoriteModalVisible}
        onOk={handleSaveFavorite}
        onCancel={() => setFavoriteModalVisible(false)}
        confirmLoading={favoriteLoading}
        okText="收藏"
        cancelText="取消"
        destroyOnClose
      >
        <Form form={favoriteForm} layout="vertical">
          <Form.Item name="name" label="收藏名称" rules={[{ required: true, message: '请输入收藏名称' }]}>
            <Input placeholder="为这条SQL起个名字" />
          </Form.Item>
          <Form.Item label="SQL内容">
            <TextArea value={favoriteSql} readOnly rows={6} style={{ fontFamily: 'monospace' }} />
          </Form.Item>
        </Form>
      </Modal>
      {/* @AI-End Hv2Ks 20260626 Claude */}
    </div>
  );
};

export default QueryHistoryComponent;

