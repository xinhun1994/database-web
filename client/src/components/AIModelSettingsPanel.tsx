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
  Tooltip,
} from 'antd';
import {
  SaveOutlined,
  ReloadOutlined,
  ApiOutlined,
  PlusOutlined,
  MinusCircleOutlined,
} from '@ant-design/icons';
import api from '../utils/api';
import {
  AIModelSettingsDTO,
  AIFeatureFlagsDTO,
  AIModelOptionDTO,
  AIModelProviderEntryDTO,
  AIModelProviderType,
} from '../types';
import { useAIConfig } from '../contexts/AIConfigContext';

const { Text } = Typography;
const { Panel } = Collapse;

interface ModelSelectOption {
  value: string;
  label: string;
}

// @AI-Begin A9kM2 20260929 Claude Code
/** Provider 方言选项：generic 覆盖任意 OpenAI 兼容端点 */
const PROVIDER_TYPE_OPTIONS: Array<{ value: AIModelProviderType; label: string }> = [
  { value: 'generic', label: '通用 (OpenAI 兼容)' },
  { value: 'deepseek', label: 'DeepSeek' },
  { value: 'doubao', label: '豆包 (Doubao)' },
];

/** 方言对应的 Base URL 兜底值（新建条目时预填，可改） */
const DEFAULT_BASE_URL_BY_TYPE: Record<AIModelProviderType, string> = {
  generic: '',
  deepseek: 'https://api.deepseek.com',
  doubao: 'https://ark.cn-beijing.volces.com/api/v3/',
};

const newProviderId = () =>
  `p_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
// @AI-End A9kM2 20260929 Claude Code

const defaultFeatures = (): AIFeatureFlagsDTO => ({
  sqlGeneration: true,
  sqlOptimization: true,
  queryAnalysis: true,
  chat: true,
  // @AI-Begin Af1FP 20261015 Claude Code
  agent: true,
  // @AI-End Af1FP 20261015 Claude Code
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
  // @AI-Begin Af2FP 20261015 Claude Code
  { key: 'agent', label: 'AI 智能体', hint: '悬浮小助手自主查询数据库，写操作需确认' },
  // @AI-End Af2FP 20261015 Claude Code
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

// @AI-Begin C7vR4 20260929 Claude Code
/** 单条 Provider 条目的连接参数默认值 */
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

/** 新增条目：type 默认 generic，因此不显示思考模式开关 */
const createProviderEntry = (): AIModelProviderEntryDTO => ({
  id: newProviderId(),
  name: '',
  type: 'generic',
  ...defaultProviderConfig(),
});
// @AI-End C7vR4 20260929 Claude Code

const AIModelSettingsPanel: React.FC = () => {
  const [form] = Form.useForm<AIModelSettingsDTO>();
  const { refresh: refreshAIConfig } = useAIConfig();
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [testingProvider, setTestingProvider] = useState<string | null>(null);
  // @AI-Begin D2wX8 20260929 Claude Code
  // 按条目 id 索引（而非下标）：增删/重排条目时模型下拉不会串行
  const [modelOptions, setModelOptions] = useState<Record<string, ModelSelectOption[]>>({});
  const [loadingModels, setLoadingModels] = useState<Record<string, boolean>>({});
  const watchedProviders = Form.useWatch('providers', form) as
    | AIModelProviderEntryDTO[]
    | undefined;
  // @AI-End D2wX8 20260929 Claude Code

  // @AI-Begin E6pL3 20260929 Claude Code
  /** 从表单当前值里按 id 取条目（绝不按下标取） */
  const findEntry = (id: string): AIModelProviderEntryDTO | undefined => {
    const entries = (form.getFieldValue('providers') as AIModelProviderEntryDTO[]) || [];
    return entries.find((item) => item?.id === id);
  };

  const loadModels = async (id: string, silent = false) => {
    const entry = findEntry(id);
    const apiKey = entry?.apiKey;
    const baseUrl = entry?.baseUrl;
    const apiKeyConfigured = entry?.apiKeyConfigured;

    if (!apiKey && !apiKeyConfigured) {
      if (!silent) {
        message.warning('请先配置 API Key 后再获取模型列表');
      }
      return;
    }

    setLoadingModels((prev) => ({ ...prev, [id]: true }));
    try {
      const result = await api.post('/settings/ai-model/models', {
        provider: id,
        apiKey: apiKey || undefined,
        baseUrl: baseUrl || undefined,
      });
      const models: AIModelOptionDTO[] = result.data || [];
      setModelOptions((prev) => ({
        ...prev,
        [id]: models.map((item) => ({
          value: item.id,
          label: item.name && item.name !== item.id ? `${item.name} (${item.id})` : item.id,
        })),
      }));
    } catch (error: any) {
      if (!silent) {
        const label = entry?.name || id;
        message.error(`获取 ${label} 模型列表失败: ` + (error.message || '未知错误'));
      }
    } finally {
      setLoadingModels((prev) => ({ ...prev, [id]: false }));
    }
  };

  const getModelSelectOptions = (id: string): ModelSelectOption[] => {
    const options = [...(modelOptions[id] || [])];
    const current = findEntry(id)?.model;
    if (current && !options.some((item) => item.value === current)) {
      options.unshift({ value: current, label: `${current}（已保存）` });
    }
    return options;
  };
  // @AI-End E6pL3 20260929 Claude Code

  // @AI-Begin G8sT5 20260929 Claude Code
  const loadSettings = async () => {
    setLoading(true);
    try {
      const result = await api.get('/settings/ai-model');
      const data: AIModelSettingsDTO = result.data;
      const providers: AIModelProviderEntryDTO[] = (data.providers || []).map((entry) => ({
        ...defaultProviderConfig(),
        ...entry,
        // API Key 永不回显：留空即表示不修改
        apiKey: '',
        apiKeyConfigured: entry.apiKeyConfigured,
        type: entry.type || 'generic',
        baseUrl: entry.baseUrl || DEFAULT_BASE_URL_BY_TYPE[entry.type || 'generic'],
      }));
      form.setFieldsValue({
        enabled: data.enabled ?? true,
        defaultProvider: data.defaultProvider ?? providers[0]?.id,
        features: { ...defaultFeatures(), ...data.features },
        providers,
      });
      setModelOptions({});
      await Promise.all(providers.map((entry) => loadModels(entry.id, true)));
    } catch (error: any) {
      message.error('加载 AI 大模型配置失败: ' + (error.message || '未知错误'));
    } finally {
      setLoading(false);
    }
  };
  // @AI-End G8sT5 20260929 Claude Code

  useEffect(() => {
    loadSettings();
  }, []);

  // @AI-Begin H1yN6 20260929 Claude Code
  const handleSave = async () => {
    try {
      const values = await form.validateFields();
      const providers = (values.providers || []).map((entry) => ({
        ...entry,
        apiKeyConfigured: undefined,
      }));
      if (providers.length === 0) {
        message.warning('请至少保留一条模型配置');
        return;
      }
      if (!providers.some((entry) => entry.id === values.defaultProvider)) {
        message.warning('默认 Provider 必须指向一条存在的模型配置');
        return;
      }
      const payload: AIModelSettingsDTO = {
        enabled: values.enabled,
        defaultProvider: values.defaultProvider,
        features: values.features,
        providers,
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
  // @AI-End H1yN6 20260929 Claude Code

  // @AI-Begin I5jK3 20260929 Claude Code
  const handleTest = async (id: string) => {
    const entry = findEntry(id);
    const label = entry?.name || id;
    setTestingProvider(id);
    try {
      await api.post('/settings/ai-model/test', {
        provider: id,
        apiKey: entry?.apiKey || undefined,
        baseUrl: entry?.baseUrl || undefined,
        model: entry?.model || undefined,
        type: entry?.type || 'generic',
      });
      message.success(`${label} 连接测试成功`);
    } catch (error: any) {
      message.error(`${label} 连接测试失败: ` + (error.message || '未知错误'));
    } finally {
      setTestingProvider(null);
    }
  };
  // @AI-End I5jK3 20260929 Claude Code

  // @AI-Begin J7mB4 20260929 Claude Code
  /** 删除条目后若默认项被删掉，自动改指第一条 */
  const handleRemove = (remove: (index: number) => void, index: number) => {
    const entries = (form.getFieldValue('providers') as AIModelProviderEntryDTO[]) || [];
    const removed = entries[index];
    remove(index);
    if (removed && form.getFieldValue('defaultProvider') === removed.id) {
      const remaining = entries.filter((_, i) => i !== index);
      form.setFieldsValue({ defaultProvider: remaining[0]?.id });
    }
  };
  // @AI-End J7mB4 20260929 Claude Code

  // @AI-Begin K2cV8 20260929 Claude Code
  const renderProviderFields = (fieldName: number, id: string, type?: AIModelProviderType) => (
    <>
      <Form.Item
        label="显示名称"
        name={[fieldName, 'name']}
        rules={[{ required: true, message: '请输入显示名称' }]}
      >
        <Input placeholder="用于页面展示与日志，如：内网 vLLM" />
      </Form.Item>
      <Form.Item label="协议方言" name={[fieldName, 'type']} tooltip="决定是否发送厂商扩展字段">
        <Select options={PROVIDER_TYPE_OPTIONS} />
      </Form.Item>
      <Form.Item
        label="API Key"
        name={[fieldName, 'apiKey']}
        extra={
          <Form.Item noStyle shouldUpdate>
            {() => {
              const configured = form.getFieldValue(['providers', fieldName, 'apiKeyConfigured']);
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
        name={[fieldName, 'baseUrl']}
        rules={[{ required: true, message: '请输入 Base URL' }]}
      >
        <Input placeholder="OpenAI 兼容 API 基础地址，如 https://api.openai.com/v1" />
      </Form.Item>
      <Form.Item
        label="模型 ID"
        name={[fieldName, 'model']}
        rules={[{ required: true, message: '请选择模型 ID' }]}
        extra={
          <Button
            type="link"
            size="small"
            icon={<ReloadOutlined />}
            loading={loadingModels[id]}
            onClick={() => loadModels(id)}
            style={{ padding: 0, height: 'auto' }}
          >
            刷新模型列表
          </Button>
        }
      >
        <Select
          showSearch
          placeholder="请选择模型"
          loading={loadingModels[id]}
          options={getModelSelectOptions(id)}
          optionFilterProp="label"
          onDropdownVisibleChange={(open) => {
            if (open && (modelOptions[id] || []).length === 0) {
              loadModels(id, true);
            }
          }}
          notFoundContent={
            loadingModels[id] ? (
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
        <Form.Item label="Temperature" name={[fieldName, 'temperature']}>
          <InputNumber min={0} max={2} step={0.1} style={{ width: 120 }} />
        </Form.Item>
        <Form.Item label="Max Tokens" name={[fieldName, 'maxTokens']}>
          <InputNumber min={1} max={32000} step={100} style={{ width: 120 }} />
        </Form.Item>
        <Form.Item label="重试次数" name={[fieldName, 'retryCount']}>
          <InputNumber min={0} max={5} style={{ width: 120 }} />
        </Form.Item>
      </Space>
      <Space size="large" wrap style={{ width: '100%' }}>
        <Form.Item label="连接超时(ms)" name={[fieldName, 'connectTimeout']}>
          <InputNumber min={1000} step={1000} style={{ width: 140 }} />
        </Form.Item>
        <Form.Item label="读取超时(ms)" name={[fieldName, 'readTimeout']}>
          <InputNumber min={1000} step={1000} style={{ width: 140 }} />
        </Form.Item>
        <Form.Item label="写入超时(ms)" name={[fieldName, 'writeTimeout']}>
          <InputNumber min={1000} step={1000} style={{ width: 140 }} />
        </Form.Item>
      </Space>
      {type === 'doubao' && (
        <Form.Item
          label="思考模式"
          name={[fieldName, 'enableThinking']}
          valuePropName="checked"
          tooltip="仅豆包协议支持；该字段发给其他端点会被判为非法参数"
        >
          <Switch />
        </Form.Item>
      )}
      <Button
        icon={<ApiOutlined />}
        loading={testingProvider === id}
        onClick={() => handleTest(id)}
      >
        测试连接
      </Button>
    </>
  );
  // @AI-End K2cV8 20260929 Claude Code

  return (
    <Card title="AI 配置" loading={loading} style={{ marginTop: 24 }}>
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        message="配置说明"
        description={
          <ul style={{ margin: 0, paddingLeft: 20 }}>
            <li>可添加任意数量的 OpenAI 兼容端点（vLLM / Ollama / OneAPI / 自建网关等），并指定其中一个为默认。</li>
            <li>配置保存在系统数据库中，保存后立即生效，无需重启服务。</li>
            <li>关闭「启用 AI 功能」后，所有 AI 子功能将不可用。</li>
            <li>API Key 不会回显；修改其他项时密钥可留空。</li>
            <li>模型 ID 将从 Provider 接口自动拉取，以下拉方式选择。</li>
          </ul>
        }
      />

      <Form form={form} layout="vertical">
        <Space align="center" style={{ marginBottom: 16 }}>
          <Form.Item name="enabled" label="启用 AI 功能" valuePropName="checked" style={{ marginBottom: 0 }}>
            <Switch />
          </Form.Item>
          {/* @AI-Begin M3rF7 20260929 Claude Code */}
          <Form.Item
            name="defaultProvider"
            label="默认 Provider"
            rules={[{ required: true, message: '请选择默认 Provider' }]}
            style={{ marginBottom: 0, minWidth: 220 }}
          >
            <Select
              options={(watchedProviders || []).map((entry) => ({
                value: entry?.id,
                label: entry?.name || entry?.id || '未命名',
              }))}
              notFoundContent="请先添加模型配置"
            />
          </Form.Item>
          {/* @AI-End M3rF7 20260929 Claude Code */}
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

        {/* @AI-Begin N9tH5 20260929 Claude Code */}
        <Form.List name="providers">
          {(fields, { add, remove }) => (
            <>
              <Collapse defaultActiveKey={[]}>
                {fields.map((field, index) => {
                  const entry = watchedProviders?.[field.name];
                  const id = entry?.id || `index_${field.name}`;
                  const header = entry?.name || `模型配置 ${index + 1}`;
                  return (
                    <Panel
                      key={field.key}
                      header={header}
                      extra={
                        <Tooltip title={fields.length <= 1 ? '至少保留一条配置' : '删除此配置'}>
                          <Button
                            type="text"
                            danger
                            size="small"
                            icon={<MinusCircleOutlined />}
                            disabled={fields.length <= 1}
                            onClick={(e) => {
                              e.stopPropagation();
                              handleRemove(remove, field.name);
                            }}
                          />
                        </Tooltip>
                      }
                    >
                      <Form.Item name={[field.name, 'id']} hidden>
                        <Input />
                      </Form.Item>
                      <Form.Item name={[field.name, 'apiKeyConfigured']} hidden>
                        <Input />
                      </Form.Item>
                      {renderProviderFields(field.name, id, entry?.type)}
                    </Panel>
                  );
                })}
              </Collapse>
              <Button
                type="dashed"
                block
                icon={<PlusOutlined />}
                onClick={() => add(createProviderEntry())}
                style={{ marginTop: 12 }}
              >
                添加模型配置
              </Button>
            </>
          )}
        </Form.List>
        {/* @AI-End N9tH5 20260929 Claude Code */}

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
