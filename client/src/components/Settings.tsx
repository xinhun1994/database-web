import React, { useState, useEffect } from 'react';
import {
  Card,
  Form,
  InputNumber,
  Button,
  message,
  Space,
  Typography,
  Divider,
  Alert,
  Switch,
  Menu,
} from 'antd';
import {
  SaveOutlined,
  ReloadOutlined,
  SettingOutlined,
  RobotOutlined,
  QuestionCircleOutlined,
} from '@ant-design/icons';
import api from '../utils/api';
import { SystemSettingsDTO } from '../types';
import AIModelSettingsPanel from './AIModelSettingsPanel';

const { Title } = Typography;

type SettingsSection = 'general' | 'ai' | 'help';

const Settings: React.FC = () => {
  const [form] = Form.useForm();
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [executionNeverTimeout, setExecutionNeverTimeout] = useState(false);
  const [queryNeverTimeout, setQueryNeverTimeout] = useState(false);
  const [activeSection, setActiveSection] = useState<SettingsSection>('general');

  useEffect(() => {
    loadSettings();
  }, []);

  const loadSettings = async () => {
    setLoading(true);
    try {
      const result = await api.get('/settings');
      const settings: SystemSettingsDTO = result.data;
      const executionTimeout = settings.sqlExecutionConnectionTimeout;
      const queryTimeout = settings.sqlQueryConnectionTimeout;
      
      // 检查是否为永不超时（0值）
      setExecutionNeverTimeout(executionTimeout === 0);
      setQueryNeverTimeout(queryTimeout === 0);
      
      form.setFieldsValue({
        sqlExecutionConnectionTimeout: executionTimeout === 0 ? 60000 : executionTimeout,
        sqlQueryConnectionTimeout: queryTimeout === 0 ? 60000 : queryTimeout,
        kafkaLagWarningThreshold: settings.kafkaLagWarningThreshold ?? 1000,
        kafkaLagCriticalThreshold: settings.kafkaLagCriticalThreshold ?? 10000,
      });
    } catch (error: any) {
      message.error('加载设置失败: ' + error.message);
    } finally {
      setLoading(false);
    }
  };

  const handleSave = async () => {
    try {
      const values = await form.validateFields();
      // 如果选择了永不超时，设置为0
      const settings: SystemSettingsDTO = {
        sqlExecutionConnectionTimeout: executionNeverTimeout ? 0 : values.sqlExecutionConnectionTimeout,
        sqlQueryConnectionTimeout: queryNeverTimeout ? 0 : values.sqlQueryConnectionTimeout,
        kafkaLagWarningThreshold: values.kafkaLagWarningThreshold,
        kafkaLagCriticalThreshold: values.kafkaLagCriticalThreshold,
      };
      setSaving(true);
      await api.put('/settings', settings);
      message.success('设置保存成功');
    } catch (error: any) {
      if (error.errorFields) {
        // 表单验证错误
        return;
      }
      message.error('保存设置失败: ' + error.message);
    } finally {
      setSaving(false);
    }
  };

  const handleReset = () => {
    form.resetFields();
    loadSettings();
  };

  const renderGeneralSection = () => (
    <>
      <Alert
        message="连接超时设置说明"
        description={
          <div>
            <p>• <strong>SQL执行连接超时时间</strong>：用于建立数据库连接时的超时时间（毫秒）。适用于所有数据库操作。</p>
            <p>• <strong>SQL查询连接超时时间</strong>：用于SQL查询操作的连接超时时间（毫秒）。适用于查询操作。</p>
            <p>• 可以设置为<strong>永不超时</strong>（0值），适用于网络环境极不稳定的情况。</p>
            <p>• 最小值为1000毫秒（1秒），建议设置为30000毫秒（30秒）以上。</p>
          </div>
        }
        type="info"
        showIcon
        style={{ marginBottom: '24px' }}
      />

      <Card title="数据库连接超时设置" loading={loading}>
        <Form
          form={form}
          layout="vertical"
          onFinish={handleSave}
        >
          <Form.Item
            label="SQL执行连接超时时间"
            tooltip="用于建立数据库连接时的超时时间，适用于所有数据库操作"
          >
            <Space direction="vertical" style={{ width: '100%' }}>
              <Space>
                <Switch
                  checked={executionNeverTimeout}
                  onChange={(checked) => {
                    setExecutionNeverTimeout(checked);
                    if (checked) {
                      form.setFieldsValue({ sqlExecutionConnectionTimeout: 0 });
                    } else {
                      form.setFieldsValue({ sqlExecutionConnectionTimeout: 60000 });
                    }
                  }}
                />
                <span>永不超时</span>
              </Space>
              {!executionNeverTimeout && (
                <Form.Item
                  name="sqlExecutionConnectionTimeout"
                  rules={[
                    { required: true, message: '请输入SQL执行连接超时时间' },
                    { type: 'number', min: 1000, message: '超时时间不能小于1000毫秒' },
                  ]}
                  style={{ marginBottom: 0 }}
                >
                  <InputNumber
                    style={{ width: '100%' }}
                    min={1000}
                    max={300000}
                    step={1000}
                    addonAfter="ms"
                    placeholder="请输入超时时间"
                  />
                </Form.Item>
              )}
            </Space>
          </Form.Item>

          <Form.Item
            label="SQL查询连接超时时间"
            tooltip="用于SQL查询操作的连接超时时间"
          >
            <Space direction="vertical" style={{ width: '100%' }}>
              <Space>
                <Switch
                  checked={queryNeverTimeout}
                  onChange={(checked) => {
                    setQueryNeverTimeout(checked);
                    if (checked) {
                      form.setFieldsValue({ sqlQueryConnectionTimeout: 0 });
                    } else {
                      form.setFieldsValue({ sqlQueryConnectionTimeout: 60000 });
                    }
                  }}
                />
                <span>永不超时</span>
              </Space>
              {!queryNeverTimeout && (
                <Form.Item
                  name="sqlQueryConnectionTimeout"
                  rules={[
                    { required: true, message: '请输入SQL查询连接超时时间' },
                    { type: 'number', min: 1000, message: '超时时间不能小于1000毫秒' },
                  ]}
                  style={{ marginBottom: 0 }}
                >
                  <InputNumber
                    style={{ width: '100%' }}
                    min={1000}
                    max={300000}
                    step={1000}
                    addonAfter="ms"
                    placeholder="请输入超时时间"
                  />
                </Form.Item>
              )}
            </Space>
          </Form.Item>

          {/* @AI-Begin p2L8m 20260512 @@Qoder */}
          <Divider orientation="left">Kafka 消费 Lag 阈值</Divider>
          <Form.Item
            label="告警阈值（含）"
            name="kafkaLagWarningThreshold"
            rules={[{ required: true, message: '请输入告警阈值' }, { type: 'number', min: 0 }]}
            tooltip="Lag 小于等于该值时为 NORMAL"
          >
            <InputNumber style={{ width: '100%' }} min={0} step={100} addonAfter="条消息" />
          </Form.Item>
          <Form.Item
            label="严重阈值（含）"
            name="kafkaLagCriticalThreshold"
            rules={[{ required: true, message: '请输入严重阈值' }, { type: 'number', min: 0 }]}
            tooltip="Lag 大于告警阈值且小于等于该值时为 WARNING，大于该值为 CRITICAL"
          >
            <InputNumber style={{ width: '100%' }} min={0} step={1000} addonAfter="条消息" />
          </Form.Item>
          {/* @AI-End p2L8m 20260512 @@Qoder */}

          <Divider />

          <Form.Item>
            <Space>
              <Button
                type="primary"
                icon={<SaveOutlined />}
                onClick={handleSave}
                loading={saving}
              >
                保存设置
              </Button>
              <Button
                icon={<ReloadOutlined />}
                onClick={handleReset}
                disabled={loading || saving}
              >
                重置
              </Button>
            </Space>
          </Form.Item>
        </Form>
      </Card>
    </>
  );

  const renderHelpSection = () => (
    <Card title="设置说明">
      <div style={{ lineHeight: '1.8' }}>
        <Title level={4}>超时时间建议值</Title>
        <ul>
          <li><strong>本地网络环境</strong>：30000-60000毫秒（30-60秒）</li>
          <li><strong>跨网络环境</strong>：60000-120000毫秒（60-120秒）</li>
          <li><strong>网络延迟较高环境</strong>：120000-180000毫秒（120-180秒）</li>
          <li><strong>网络极不稳定环境</strong>：永不超时（0值）</li>
        </ul>

        <Divider />

        <Title level={4}>注意事项</Title>
        <ul>
          <li>超时时间设置过短可能导致连接失败，特别是在网络延迟较高的环境下</li>
          <li>超时时间设置过长可能导致等待时间过长，影响用户体验</li>
          <li><strong>永不超时</strong>选项适用于网络环境极不稳定的情况，但可能导致连接长时间挂起</li>
          <li>修改设置后，新的连接将使用新的超时时间，已建立的连接不受影响</li>
          <li>建议根据实际网络环境调整超时时间</li>
        </ul>
      </div>
    </Card>
  );

  const menuItems = [
    { key: 'general', icon: <SettingOutlined />, label: '常规设置' },
    { key: 'ai', icon: <RobotOutlined />, label: 'AI 大模型配置' },
    { key: 'help', icon: <QuestionCircleOutlined />, label: '设置说明' },
  ];

  return (
    <div style={{ padding: '24px', maxWidth: '1200px', margin: '0 auto' }}>
      <Title level={2}>系统设置</Title>

      <div style={{ display: 'flex', gap: '24px', alignItems: 'flex-start' }}>
        <Card
          bodyStyle={{ padding: 0 }}
          style={{ width: 220, flexShrink: 0 }}
        >
          <Menu
            mode="inline"
            selectedKeys={[activeSection]}
            onClick={({ key }) => setActiveSection(key as SettingsSection)}
            items={menuItems}
            style={{ borderInlineEnd: 'none' }}
          />
        </Card>

        <div style={{ flex: 1, minWidth: 0 }}>
          {activeSection === 'general' && renderGeneralSection()}
          {activeSection === 'ai' && <AIModelSettingsPanel />}
          {activeSection === 'help' && renderHelpSection()}
        </div>
      </div>
    </div>
  );
};

export default Settings;

