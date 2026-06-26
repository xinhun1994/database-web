// @AI-Begin Um1Ev 20260625 Claude
import React, { useCallback, useEffect, useState } from 'react';
import { Select, Button, Table, Space, Popconfirm, message, Tag, Card } from 'antd';
import { PlusOutlined, DeleteOutlined } from '@ant-design/icons';
import api from '../utils/api';

interface SimpleUser { id: number; username: string; role: string; }
interface SimpleConn { id: number; name: string; }
interface Grant { id: number; userId: number; targetType: string; targetId: number; permission: string; }

const UserGrantManager: React.FC = () => {
  const [users, setUsers] = useState<SimpleUser[]>([]);
  const [connections, setConnections] = useState<SimpleConn[]>([]);
  const [userId, setUserId] = useState<number | undefined>();
  const [grants, setGrants] = useState<Grant[]>([]);
  const [connId, setConnId] = useState<number | undefined>();
  const [perm, setPerm] = useState<string>('READ');
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    api.get('/user').then((res: any) => setUsers(res.data || [])).catch(() => {});
    api.get('/connection').then((res: any) => setConnections(res.data || [])).catch(() => {});
  }, []);

  const loadGrants = useCallback(async (uid: number) => {
    setLoading(true);
    try {
      const res: any = await api.get('/grants', { params: { userId: uid } });
      setGrants(res.data || []);
    } catch (e: any) {
      message.error(`加载授权失败: ${e.message || e}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { if (userId) loadGrants(userId); else setGrants([]); }, [userId, loadGrants]);

  const addGrant = async () => {
    if (!userId || !connId) { message.warning('请选择用户与连接'); return; }
    await api.post('/grants', { userId, targetType: 'CONNECTION', targetId: connId, permission: perm });
    message.success('授权已添加');
    loadGrants(userId);
  };

  const revoke = async (id: number) => {
    await api.delete(`/grants/${id}`);
    if (userId) loadGrants(userId);
  };

  const connName = (id: number) => connections.find((c) => c.id === id)?.name || `#${id}`;

  const columns = [
    { title: '类型', dataIndex: 'targetType', key: 'targetType', width: 120, render: (v: string) => <Tag>{v}</Tag> },
    { title: '目标', dataIndex: 'targetId', key: 'targetId', render: (v: number, r: Grant) => r.targetType === 'CONNECTION' ? connName(v) : `组#${v}` },
    { title: '权限', dataIndex: 'permission', key: 'permission', width: 100, render: (v: string) => <Tag color={v === 'WRITE' ? 'orange' : 'blue'}>{v}</Tag> },
    {
      title: '操作', key: 'action', width: 120,
      render: (_: any, r: Grant) => (
        <Popconfirm title="撤销该授权？" onConfirm={() => revoke(r.id)}>
          <Button type="link" danger icon={<DeleteOutlined />}>撤销</Button>
        </Popconfirm>
      ),
    },
  ];

  return (
    <div style={{ padding: 16 }}>
      <Card size="small" style={{ marginBottom: 16 }}>
        <Space wrap>
          <Select
            style={{ width: 220 }} placeholder="选择用户" value={userId} onChange={setUserId} showSearch optionFilterProp="label"
            options={users.map((u) => ({ value: u.id, label: `${u.username}（${u.role}）` }))}
          />
          <Select
            style={{ width: 220 }} placeholder="选择连接" value={connId} onChange={setConnId} showSearch optionFilterProp="label"
            options={connections.map((c) => ({ value: c.id, label: c.name }))}
          />
          <Select
            style={{ width: 120 }} value={perm} onChange={setPerm}
            options={[{ value: 'READ', label: 'READ' }, { value: 'WRITE', label: 'WRITE' }]}
          />
          <Button type="primary" icon={<PlusOutlined />} onClick={addGrant} disabled={!userId}>授予</Button>
        </Space>
      </Card>
      <Table rowKey="id" size="small" loading={loading} columns={columns} dataSource={grants} pagination={false}
        locale={{ emptyText: userId ? '该用户暂无授权（ADMIN 无需授权即可访问全部）' : '请先选择用户' }} />
    </div>
  );
};

export default UserGrantManager;
// @AI-End Um1Ev 20260625 Claude
