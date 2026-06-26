// @AI-Begin Sm1Ev 20260625 Claude
import React, { useCallback, useEffect, useState } from 'react';
import { Table, Button, Modal, Form, Input, Switch, Space, Popconfirm, message, Tag, Tooltip } from 'antd';
import { PlusOutlined, EditOutlined, DeleteOutlined, CopyOutlined } from '@ant-design/icons';
import api from '../utils/api';
import { useAuth } from '../contexts/AuthContext';

interface SqlSnippet {
  id?: number;
  ownerUsername?: string;
  name: string;
  content: string;
  tags?: string;
  groupName?: string;
  shared?: boolean;
  params?: string;
}

const SqlSnippetManager: React.FC = () => {
  const { user } = useAuth();
  const [list, setList] = useState<SqlSnippet[]>([]);
  const [loading, setLoading] = useState(false);
  const [open, setOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | undefined>();
  const [form] = Form.useForm();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res: any = await api.get('/sql-snippets');
      setList(res.data || []);
    } catch (e: any) {
      message.error(`加载收藏失败: ${e.message || e}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const openCreate = () => {
    setEditingId(undefined);
    form.resetFields();
    form.setFieldsValue({ shared: false });
    setOpen(true);
  };

  const openEdit = (s: SqlSnippet) => {
    setEditingId(s.id);
    form.setFieldsValue(s);
    setOpen(true);
  };

  const handleSave = async () => {
    const values = await form.validateFields();
    if (editingId) {
      await api.put(`/sql-snippets/${editingId}`, values);
      message.success('已更新');
    } else {
      await api.post('/sql-snippets', values);
      message.success('已收藏');
    }
    setOpen(false);
    load();
  };

  const handleDelete = async (id?: number) => {
    if (!id) return;
    await api.delete(`/sql-snippets/${id}`);
    message.success('已删除');
    load();
  };

  const copyContent = (content: string) => {
    navigator.clipboard?.writeText(content);
    message.success('已复制到剪贴板');
  };

  const columns = [
    { title: '名称', dataIndex: 'name', key: 'name', width: 160 },
    { title: '分组', dataIndex: 'groupName', key: 'groupName', width: 120, render: (v: string) => v ? <Tag>{v}</Tag> : '-' },
    { title: '标签', dataIndex: 'tags', key: 'tags', width: 160, ellipsis: true },
    { title: 'SQL', dataIndex: 'content', key: 'content', ellipsis: true },
    { title: '所有者', dataIndex: 'ownerUsername', key: 'ownerUsername', width: 110 },
    { title: '共享', dataIndex: 'shared', key: 'shared', width: 70, render: (v: boolean) => v ? <Tag color="green">是</Tag> : <Tag>否</Tag> },
    {
      title: '操作', key: 'action', width: 200,
      render: (_: any, s: SqlSnippet) => {
        const owned = s.ownerUsername === user?.username;
        return (
          <Space>
            <Tooltip title="复制 SQL"><Button type="link" icon={<CopyOutlined />} onClick={() => copyContent(s.content)} /></Tooltip>
            {owned && <Button type="link" icon={<EditOutlined />} onClick={() => openEdit(s)}>编辑</Button>}
            {owned && (
              <Popconfirm title="删除该收藏？" onConfirm={() => handleDelete(s.id)}>
                <Button type="link" danger icon={<DeleteOutlined />}>删除</Button>
              </Popconfirm>
            )}
          </Space>
        );
      },
    },
  ];

  return (
    <div style={{ padding: 16 }}>
      <Space style={{ marginBottom: 16 }}>
        <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>新建收藏</Button>
      </Space>
      <Table rowKey="id" size="small" loading={loading} columns={columns} dataSource={list} pagination={false} />
      <Modal title={editingId ? '编辑收藏' : '新建收藏'} open={open} onOk={handleSave} onCancel={() => setOpen(false)} width={640}>
        <Form form={form} layout="vertical">
          <Form.Item name="name" label="名称" rules={[{ required: true, message: '请输入名称' }]}>
            <Input />
          </Form.Item>
          <Form.Item name="content" label="SQL 内容（占位用 :name）" rules={[{ required: true, message: '请输入 SQL' }]}>
            <Input.TextArea rows={4} placeholder="SELECT * FROM t WHERE d > :startDate" />
          </Form.Item>
          <Form.Item name="groupName" label="分组"><Input placeholder="如：日常报表" /></Form.Item>
          <Form.Item name="tags" label="标签（逗号分隔）"><Input placeholder="如：报表,核对" /></Form.Item>
          <Form.Item name="params" label="声明占位（JSON 数组）" tooltip='渲染时仅替换已声明占位，如 ["startDate"]'>
            <Input placeholder='["startDate","endDate"]' />
          </Form.Item>
          <Form.Item name="shared" label="团队共享（共享后他人只读可见）" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
};

export default SqlSnippetManager;
// @AI-End Sm1Ev 20260625 Claude
