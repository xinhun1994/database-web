// @AI-Begin Mm1Ev 20260625 Claude
import React, { useCallback, useEffect, useState } from 'react';
import { Table, Button, Modal, Form, Input, Select, Switch, Space, Popconfirm, message, Tag } from 'antd';
import { PlusOutlined, EditOutlined, DeleteOutlined } from '@ant-design/icons';
import api from '../utils/api';

interface MaskingRule {
  id?: number;
  columnPattern: string;
  maskType: string;
  minRoleToView: string;
  enabled: boolean;
}

const MASK_TYPES = ['PHONE', 'IDCARD', 'EMAIL', 'BANKCARD', 'CUSTOM'];
const ROLES = ['ADMIN', 'EXECUTE', 'QUERY'];

const MaskingRuleManager: React.FC = () => {
  const [rules, setRules] = useState<MaskingRule[]>([]);
  const [loading, setLoading] = useState(false);
  const [open, setOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | undefined>();
  const [form] = Form.useForm();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res: any = await api.get('/masking-rules');
      setRules(res.data || []);
    } catch (e: any) {
      message.error(`加载脱敏规则失败: ${e.message || e}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const openCreate = () => {
    setEditingId(undefined);
    form.resetFields();
    form.setFieldsValue({ maskType: 'CUSTOM', minRoleToView: 'ADMIN', enabled: true });
    setOpen(true);
  };

  const openEdit = (rule: MaskingRule) => {
    setEditingId(rule.id);
    form.setFieldsValue(rule);
    setOpen(true);
  };

  const handleSave = async () => {
    const values = await form.validateFields();
    if (editingId) {
      await api.put(`/masking-rules/${editingId}`, values);
      message.success('规则已更新');
    } else {
      await api.post('/masking-rules', values);
      message.success('规则已创建');
    }
    setOpen(false);
    load();
  };

  const handleDelete = async (id?: number) => {
    if (!id) return;
    await api.delete(`/masking-rules/${id}`);
    message.success('规则已删除');
    load();
  };

  const columns = [
    { title: '列匹配（正则）', dataIndex: 'columnPattern', key: 'columnPattern' },
    { title: '掩码类型', dataIndex: 'maskType', key: 'maskType', render: (v: string) => <Tag>{v}</Tag> },
    { title: '可见最低角色', dataIndex: 'minRoleToView', key: 'minRoleToView', render: (v: string) => <Tag color="blue">{v}</Tag> },
    { title: '启用', dataIndex: 'enabled', key: 'enabled', render: (v: boolean) => (v ? <Tag color="green">是</Tag> : <Tag>否</Tag>) },
    {
      title: '操作', key: 'action', width: 160,
      render: (_: any, r: MaskingRule) => (
        <Space>
          <Button type="link" icon={<EditOutlined />} onClick={() => openEdit(r)}>编辑</Button>
          <Popconfirm title="删除该规则？" onConfirm={() => handleDelete(r.id)}>
            <Button type="link" danger icon={<DeleteOutlined />}>删除</Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  return (
    <div style={{ padding: 16 }}>
      <Space style={{ marginBottom: 16 }}>
        <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>新建脱敏规则</Button>
      </Space>
      <Table rowKey="id" size="small" loading={loading} columns={columns} dataSource={rules} pagination={false} />
      <Modal title={editingId ? '编辑脱敏规则' : '新建脱敏规则'} open={open} onOk={handleSave} onCancel={() => setOpen(false)}>
        <Form form={form} layout="vertical">
          <Form.Item name="columnPattern" label="列名匹配（正则，忽略大小写）" rules={[{ required: true, message: '请输入列匹配' }]}>
            <Input placeholder="如 .*PHONE.* 或 MOBILE" />
          </Form.Item>
          <Form.Item name="maskType" label="掩码类型" rules={[{ required: true }]}>
            <Select options={MASK_TYPES.map((t) => ({ value: t, label: t }))} />
          </Form.Item>
          <Form.Item name="minRoleToView" label="可见明文所需最低角色" rules={[{ required: true }]}>
            <Select options={ROLES.map((r) => ({ value: r, label: r }))} />
          </Form.Item>
          <Form.Item name="enabled" label="启用" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
};

export default MaskingRuleManager;
// @AI-End Mm1Ev 20260625 Claude
