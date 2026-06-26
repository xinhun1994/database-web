import React, { useEffect, useState } from 'react';
import {
  Card,
  Form,
  Input,
  InputNumber,
  Button,
  message,
  Space,
  Switch,
  Select,
  Collapse,
  Alert,
  Typography,
  Spin,
} from 'antd';
import { SaveOutlined, ReloadOutlined, ApiOutlined } from '@ant-design/icons';
import api from '../utils/api';
import { AIModelSettingsDTO, AIFeatureFlagsDTO, AIModelOptionDTO } from '../types';
import { useAIConfig } from '../contexts/AIConfigContext';

const { Text } = Typography;
const { Panel } = Collapse;

type ProviderName = 'deepseek' | 'doubao';

interface ModelSelectOption {
  value: string;
  label: string;
}

const defaultProviderConfig = () => ({
  apiKey: '',
  baseUrl: '',
  model: '',
  temperature: 0.3,
  maxTokens: 2000,
  connectTimeout: 10000,
  readTimeout: 120000,
  writeTimeout: 30000,
  retryCount: 2,
  enableThinking: true,
});

const defaultFeatures = (): AIFeatureFlagsDTO => ({
  sqlGeneration: true,
  sqlOptimization: true,
  queryAnalysis: true,
  chat: true,
  sqlAudit: true,
  errorFix: true,
  autocomplete: false,
  insights: false,
  auditEnforceOnExecute: false,
});

const FEATURE_ITEMS: Array<{ key: keyof AIFeatureFlagsDTO; label: string; hint?: string }> = [
  { key: 'sqlGeneration', label: 'SQL 智能生成', hint: '自然语言转 SQL' },
  { key: 'sqlOptimization', label: 'SQL 优化', hint: '性能分析与优化建议' },
  { key: 'queryAnalysis', label: '查询结果分析', hint: '统计与 AI 洞察' },
  { key: 'chat', label: 'AI 对话 / Copilot', hint: '智能问答与助手面板' },
  { key: 'sqlAudit', label: 'SQL 安全审计', hint: '执行前风险检测' },
  { key: 'errorFix', label: 'SQL 错误修复', hint: '执行失败时 AI 修复建议' },
  { key: 'autocomplete', label: 'SQL 智能补全', hint: '编辑器 AI 补全（建议关闭）' },
  { key: 'insights', label: '数据库洞察', hint: 'Schema 结构与关系分析' },
  {
    key: 'auditEnforceOnExecute',
    label: '执行前强制审计',
    hint: '开启后 HIGH 风险 SQL 将被阻断',
  },
];

const AIModelSettingsPanel: React.FC = () => {
  const [form] = Form.useForm<AIModelSettingsDTO>();
  const { refresh: refreshAIConfig } = useAIConfig();
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [testingProvider, setTestingProvider] = useState<string | null>(null);
  const [modelOptions, setModelOptions] = useState<Record<ProviderName, ModelSelectOption[]>>({
    deepseek: [],
    doubao: [],
  });
  const [loadingModels, setLoadingModels] = useState<Record<ProviderName, boolean>>({
    deepseek: false,
    doubao: false,
  });

  const loadModels = async (provider: ProviderName, silent = false) => {
    const apiKey = form.getFieldValue([provider, 'apiKey']);
    const baseUrl = form.getFieldValue([provider, 'baseUrl']);
    const apiKeyConfigured = form.getFieldValue([provider, 'apiKeyConfigured']);

    if (!apiKey && !apiKeyConfigured) {
      if (!silent) {
        message.warning('请先配置 API Key 后再获取模型列表');
      }
      return;
    }

    setLoadingModels((prev) => ({ ...prev, [provider]: true }));
    try {
      const result = await api.post('/settings/ai-model/models', {
        provider,
        apiKey: apiKey || undefined,
        baseUrl: baseUrl || undefined,
      });
      const models: AIModelOptionDTO[] = result.data || [];
      setModelOptions((prev) => ({
        ...prev,
        [provider]: models.map((item) => ({
          value: item.id,
          label: item.name && item.name !== item.id ? `${item.name} (${item.id})` : item.id,
        })),
      }));
    } catch (error: any) {
      if (!silent) {
        message.error(`获取 ${provider} 模型列表失败: ` + (error.message || '未知错误'));
      }
    } finally {
      setLoadingModels((prev) => ({ ...prev, [provider]: false }));
    }
  };

  const getModelSelectOptions = (provider: ProviderName): ModelSelectOption[] => {
    const options = [...(modelOptions[provider] || [])];
    const current = form.getFieldValue([provider, 'model']);
    if (current && !options.some((item) => item.value === current)) {
      options.unshift({ value: current, label: `${current}（已保存）` });
    }
    return options;
  };

  const loadSettings = async () => {
    setLoading(true);
    try {
      const result = await api.get('/settings/ai-model');
      const data: AIModelSettingsDTO = result.data;
      form.setFieldsValue({
        enabled: data.enabled ?? true,
        defaultProvider: data.defaultProvider ?? 'deepseek',
        features: { ...defaultFeatures(), ...data.features },
        deepseek: {
          ...defaultProviderConfig(),
          ...data.deepseek,
          apiKey: '',
          apiKeyConfigured: data.deepseek?.apiKeyConfigured,
          baseUrl: data.deepseek?.baseUrl || 'https://api.deepseek.com',
          model: data.deepseek?.model || 'deepseek-chat',
        },
        doubao: {
          ...defaultProviderConfig(),
          ...data.doubao,
          apiKey: '',
          apiKeyConfigured: data.doubao?.apiKeyConfigured,
          baseUrl: data.doubao?.baseUrl || 'https://ark.cn-beijing.volces.com/api/v3/',
        },
      });
      await Promise.all([loadModels('deepseek', true), loadModels('doubao', true)]);
    } catch (error: any) {
      message.error('加载 AI 大模型配置失败: ' + (error.message || '未知错误'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadSettings();
  }, []);

  const handleSave = async () => {
    try {
      const values = await form.validateFields();
      const payload: AIModelSettingsDTO = {
        enabled: values.enabled,
        defaultProvider: values.defaultProvider,
        features: values.features,
        deepseek: { ...values.deepseek, apiKeyConfigured: undefined },
        doubao: { ...values.doubao, apiKeyConfigured: undefined },
      };
      setSaving(true);
      await api.put('/settings/ai-model', payload);
      message.success('AI 大模型配置已保存');
      await loadSettings();
      await refreshAIConfig();
    } catch (error: any) {
      if (error?.errorFields) {
        return;
      }
      message.error('保存失败: ' + (error.message || '未知错误'));
    } finally {
      setSaving(false);
    }
  };

  const handleTest = async (provider: string) => {
    setTestingProvider(provider);
    try {
      await api.post('/settings/ai-model/test', { provider });
      message.success(`${provider} 连接测试成功`);
    } catch (error: any) {
      message.error(`${provider} 连接测试失败: ` + (error.message || '未知错误'));
    } finally {
      setTestingProvider(null);
    }
  };

  const renderProviderFields = (name: ProviderName, showThinking = false) => (
    <>
      <Form.Item
        label="API Key"
        name={[name, 'apiKey']}
        extra={
          <Form.Item noStyle shouldUpdate>
            {() => {
              const configured = form.getFieldValue([name, 'apiKeyConfigured']);
              return configured ? (
                <Text type="secondary">已配置密钥，留空则不修改</Text>
              ) : (
                <Text type="warning">尚未配置 API Key</Text>
              );
            }}
          </Form.Item>
        }
      >
        <Input.Password placeholder="留空表示不修改已保存的密钥" autoComplete="new-password" />
      </Form.Item>
      <Form.Item
        label="Base URL"
        name={[name, 'baseUrl']}
        rules={[{ required: true, message: '请输入 Base URL' }]}
      >
        <Input placeholder="API 基础地址" />
      </Form.Item>
      <Form.Item
        label="模型 ID"
        name={[name, 'model']}
        rules={[{ required: true, message: '请选择模型 ID' }]}
        extra={
          <Button
            type="link"
            size="small"
            icon={<ReloadOutlined />}
            loading={loadingModels[name]}
            onClick={() => loadModels(name)}
            style={{ padding: 0, height: 'auto' }}
          >
            刷新模型列表
          </Button>
        }
      >
        <Select
          showSearch
          placeholder="请选择模型"
          loading={loadingModels[name]}
          options={getModelSelectOptions(name)}
          optionFilterProp="label"
          onDropdownVisibleChange={(open) => {
            if (open && modelOptions[name].length === 0) {
              loadModels(name, true);
            }
          }}
          notFoundContent={
            loadingModels[name] ? (
              <div style={{ textAlign: 'center', padding: 8 }}>
                <Spin size="small" />
              </div>
            ) : (
              '暂无可用模型，请先配置 API Key 后刷新'
            )
          }
        />
      </Form.Item>
      <Space size="large" wrap style={{ width: '100%' }}>
        <Form.Item label="Temperature" name={[name, 'temperature']}>
          <InputNumber min={0} max={2} step={0.1} style={{ width: 120 }} />
        </Form.Item>
        <Form.Item label="Max Tokens" name={[name, 'maxTokens']}>
          <InputNumber min={1} max={32000} step={100} style={{ width: 120 }} />
        </Form.Item>
        <Form.Item label="重试次数" name={[name, 'retryCount']}>
          <InputNumber min={0} max={5} style={{ width: 120 }} />
        </Form.Item>
      </Space>
      <Space size="large" wrap style={{ width: '100%' }}>
        <Form.Item label="连接超时(ms)" name={[name, 'connectTimeout']}>
          <InputNumber min={1000} step={1000} style={{ width: 140 }} />
        </Form.Item>
        <Form.Item label="读取超时(ms)" name={[name, 'readTimeout']}>
          <InputNumber min={1000} step={1000} style={{ width: 140 }} />
        </Form.Item>
        <Form.Item label="写入超时(ms)" name={[name, 'writeTimeout']}>
          <InputNumber min={1000} step={1000} style={{ width: 140 }} />
        </Form.Item>
      </Space>
      {showThinking && (
        <Form.Item label="思考模式" name={[name, 'enableThinking']} valuePropName="checked">
          <Switch />
        </Form.Item>
      )}
      <Button
        icon={<ApiOutlined />}
        loading={testingProvider === name}
        onClick={() => handleTest(name)}
      >
        测试 {name} 连接
      </Button>
    </>
  );

  return (
    <Card title="AI 配置" loading={loading} style={{ marginTop: 24 }}>
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        message="配置说明"
        description={
          <ul style={{ margin: 0, paddingLeft: 20 }}>
            <li>配置保存在系统数据库中，保存后立即生效，无需重启服务。</li>
            <li>关闭「启用 AI 功能」后，所有 AI 子功能将不可用。</li>
            <li>API Key 不会回显；修改其他项时密钥可留空。</li>
            <li>模型 ID 将从 Provider 接口自动拉取，以下拉方式选择。</li>
          </ul>
        }
      />

      <Form form={form} layout="vertical">
        <Form.Item name={['deepseek', 'apiKeyConfigured']} hidden>
          <Input />
        </Form.Item>
        <Form.Item name={['doubao', 'apiKeyConfigured']} hidden>
          <Input />
        </Form.Item>

        <Space align="center" style={{ marginBottom: 16 }}>
          <Form.Item name="enabled" label="启用 AI 功能" valuePropName="checked" style={{ marginBottom: 0 }}>
            <Switch />
          </Form.Item>
          <Form.Item
            name="defaultProvider"
            label="默认 Provider"
            rules={[{ required: true, message: '请选择默认 Provider' }]}
            style={{ marginBottom: 0, minWidth: 220 }}
          >
            <Select
              options={[
                { value: 'deepseek', label: 'DeepSeek' },
                { value: 'doubao', label: '豆包 (Doubao)' },
              ]}
            />
          </Form.Item>
        </Space>

        <Form.Item noStyle shouldUpdate={(prev, cur) => prev.enabled !== cur.enabled}>
          {({ getFieldValue }) => {
            const aiEnabled = getFieldValue('enabled');
            return (
              <Card
                size="small"
                title="AI 功能开关"
                style={{ marginBottom: 16, opacity: aiEnabled ? 1 : 0.6 }}
              >
                <div
                  style={{
                    display: 'grid',
                    gridTemplateColumns: 'repeat(auto-fill, minmax(240px, 1fr))',
                    gap: '8px 24px',
                  }}
                >
                  {FEATURE_ITEMS.map(({ key, label, hint }) => (
                    <Form.Item
                      key={key}
                      name={['features', key]}
                      label={label}
                      valuePropName="checked"
                      tooltip={hint}
                      style={{ marginBottom: 8 }}
                    >
                      <Switch disabled={!aiEnabled} />
                    </Form.Item>
                  ))}
                </div>
              </Card>
            );
          }}
        </Form.Item>

        <Collapse defaultActiveKey={[]}>
          <Panel header="DeepSeek 配置" key="deepseek">
            {renderProviderFields('deepseek')}
          </Panel>
          <Panel header="豆包 (Doubao) 配置" key="doubao">
            {renderProviderFields('doubao', true)}
          </Panel>
        </Collapse>

        <Space style={{ marginTop: 24 }}>
          <Button type="primary" icon={<SaveOutlined />} onClick={handleSave} loading={saving}>
            保存配置
          </Button>
          <Button icon={<ReloadOutlined />} onClick={loadSettings} disabled={loading || saving}>
            重新加载
          </Button>
        </Space>
      </Form>
    </Card>
  );
};

export default AIModelSettingsPanel;
