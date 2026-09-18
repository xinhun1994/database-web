// @AI-Begin x9Qr4 20260909 Claude
import React, { useEffect, useState } from 'react';
import { Alert, Button, Checkbox, Form, Input, InputNumber, Modal, Space, message } from 'antd';
import { DeleteOutlined, MinusCircleOutlined, PlusOutlined } from '@ant-design/icons';
import api from '../../utils/api';

/** 单个分区的前缀删除位点：删除 offset 严格小于 beforeOffset 的所有消息 */
export interface KafkaDeletePartitionSpec {
  partition: number;
  beforeOffset: number;
}

interface DeleteMessagesModalProps {
  open: boolean;
  connectionId: number;
  topic: string;
  /** 打开弹窗时预填的分区位点；为空时给一条空白行手工填写 */
  initialSpecs: KafkaDeletePartitionSpec[];
  onClose: () => void;
  /** 删除请求结束（成功或部分失败）后的回调，父组件负责关闭弹窗并刷新消息列表 */
  onDeleted: () => void;
}

interface DeleteFormValues {
  partitions: KafkaDeletePartitionSpec[];
  reason: string;
}

const DeleteMessagesModal: React.FC<DeleteMessagesModalProps> = ({
  open,
  connectionId,
  topic,
  initialSpecs,
  onClose,
  onDeleted,
}) => {
  const [form] = Form.useForm<DeleteFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const [acknowledged, setAcknowledged] = useState(false);

  useEffect(() => {
    if (open) {
      form.setFieldsValue({
        partitions: initialSpecs.length > 0 ? initialSpecs : [{ partition: 0, beforeOffset: 1 }],
        reason: '',
      });
      setAcknowledged(false);
    }
  }, [open, initialSpecs, form]);

  const handleOk = async () => {
    const values = await form.validateFields();
    if (!values.partitions || values.partitions.length === 0) {
      message.warning('请至少填写一个分区');
      return;
    }
    setSubmitting(true);
    try {
      const res: any = await api.delete(
        `/kafka/${connectionId}/topics/${encodeURIComponent(topic)}/messages`,
        { data: { partitions: values.partitions, reason: values.reason, saslUserIndex: 0 } },
      );
      if (res?.code !== 200) {
        message.error(res?.message || '删除失败');
        return;
      }
      // 逐分区展示 broker 返回的实际低水位，提示真实删除范围
      const results: any[] = res.data?.results || [];
      const watermarks = results
        .filter((r) => r.success)
        .map((r) => `分区${r.partition}→低水位${r.lowWatermark}`)
        .join('；');
      message.success(watermarks ? `删除成功：${watermarks}` : '删除完成');
      onDeleted();
    } catch (e: any) {
      // 后端在部分分区失败时返回 400，但成功分区可能已生效，需刷新列表确认
      message.error(e.response?.data?.message || e.message || '删除失败');
      onDeleted();
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      title={`删除消息 · ${topic}`}
      open={open}
      onCancel={onClose}
      width={640}
      destroyOnClose
      footer={[
        <Button key="cancel" onClick={onClose}>
          取消
        </Button>,
        <Button
          key="ok"
          type="primary"
          danger
          icon={<DeleteOutlined />}
          loading={submitting}
          disabled={!acknowledged}
          onClick={handleOk}
        >
          确认删除
        </Button>,
      ]}
    >
      <Alert
        type="error"
        showIcon
        banner
        style={{ marginBottom: 16 }}
        message="危险操作：Kafka 仅支持按分区前缀删除"
        description="将删除各分区 offset 严格小于 beforeOffset 的所有消息，低水位前移且不可恢复，无法只删除中间某一条；实际删除范围以 broker 返回的低水位为准（beforeOffset 超过最新位点会近乎清空整个分区）。"
      />
      <Form form={form} layout="vertical">
        <Form.List name="partitions">
          {(fields, { add, remove }) => (
            <>
              {fields.map((field) => (
                <Space key={field.key} align="baseline" style={{ display: 'flex' }}>
                  <Form.Item
                    name={[field.name, 'partition']}
                    label="分区"
                    rules={[{ required: true, message: '必填' }]}
                  >
                    <InputNumber min={0} precision={0} style={{ width: 120 }} placeholder="分区号" />
                  </Form.Item>
                  <Form.Item
                    name={[field.name, 'beforeOffset']}
                    label="删除到位点之前（beforeOffset）"
                    rules={[{ required: true, message: '必填' }]}
                  >
                    <InputNumber min={1} precision={0} style={{ width: 220 }} placeholder="offset < 该值的消息将删除" />
                  </Form.Item>
                  <MinusCircleOutlined
                    style={{ color: '#ff4d4f' }}
                    onClick={() => remove(field.name)}
                  />
                </Space>
              ))}
              <Button type="dashed" block icon={<PlusOutlined />} onClick={() => add({ partition: 0, beforeOffset: 1 })}>
                添加分区
              </Button>
            </>
          )}
        </Form.List>
        <Form.Item
          name="reason"
          label="删除原因"
          style={{ marginTop: 16 }}
          rules={[{ required: true, whitespace: true, message: '删除原因必填（将写入审计记录）' }]}
        >
          <Input.TextArea rows={3} allowClear placeholder="请说明删除原因，该内容会写入删除审计记录" />
        </Form.Item>
        <Checkbox checked={acknowledged} onChange={(e) => setAcknowledged(e.target.checked)}>
          我已知晓前缀删除不可恢复，确认删除以上位点之前的全部消息
        </Checkbox>
      </Form>
    </Modal>
  );
};

export default DeleteMessagesModal;
// @AI-End x9Qr4 20260909 Claude
