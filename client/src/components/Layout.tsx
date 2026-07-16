import React, { useState } from 'react';
import { Layout as AntLayout, Menu, Dropdown, Button, Space, Modal, Form, Input, message } from 'antd';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import {
  DatabaseOutlined,
  SearchOutlined,
  UsergroupAddOutlined,
  LinkOutlined,
  // @AI-Begin fG2pS 20260626 Claude
  // HistoryOutlined 已移除（执行记录导航已删除）
  // @AI-End fG2pS 20260626 Claude
  UserOutlined,
  LogoutOutlined,
  LockOutlined,
  RobotOutlined,
  FileTextOutlined,
  SettingOutlined,
  BarChartOutlined,
  // @AI-Begin Li2Ev 20260625 Claude
  ThunderboltOutlined,
  // @AI-End Li2Ev 20260625 Claude
  // @AI-Begin AC004 20260626 Claude
  AuditOutlined,
  // @AI-End AC004 20260626 Claude
  // @AI-Begin ET004 20260626 Claude
  CloudDownloadOutlined,
  // @AI-End ET004 20260626 Claude
} from '@ant-design/icons';
import { useAuth } from '../contexts/AuthContext';
import { useAIConfig } from '../contexts/AIConfigContext';
// @AI-Begin Lt5Ev 20260625 Claude
import { useTheme } from '../contexts/ThemeContext';
import { useTransaction } from '../contexts/TransactionContext';
import { BulbOutlined, GlobalOutlined } from '@ant-design/icons';
import { Tag } from 'antd';
import { useTranslation } from 'react-i18next';
import OnboardingGuide from './OnboardingGuide';
// @AI-End Lt5Ev 20260625 Claude
import api from '../utils/api';
import md5 from 'md5';

const { Header, Content } = AntLayout;

interface LayoutProps {
  children: React.ReactNode;
}

const Layout: React.FC<LayoutProps> = ({ children }) => {
  const location = useLocation();
  const navigate = useNavigate();
  const { user, logout, hasRole, token } = useAuth();
  const { aiEnabled } = useAIConfig();
  // @AI-Begin Lt6Ev 20260625 Claude
  const { isDark, toggleTheme } = useTheme();
  const tx = useTransaction();
  const { i18n } = useTranslation();
  const toggleLang = () => {
    const next = i18n.language === 'zh' ? 'en' : 'zh';
    i18n.changeLanguage(next);
    localStorage.setItem('app-lang', next);
  };
  // @AI-End Lt6Ev 20260625 Claude
  const [changePasswordVisible, setChangePasswordVisible] = useState(false);
  const [changePasswordForm] = Form.useForm();

  const menuItems = [
    // @AI-Begin Xk9Lm 20260706 Claude
    // 核心功能页签置于最左侧：SQL查询、统计查询、批量执行、Redis管理、Kafka管理
    {
      key: '/query',
      icon: <SearchOutlined />,
      label: <Link to="/query">SQL查询</Link>,
    },
    {
      key: '/statistics-query',
      icon: <BarChartOutlined />,
      label: <Link to="/statistics-query">统计查询</Link>,
    },
    ...(hasRole('ADMIN') || hasRole('EXECUTE') ? [{
      key: '/batch-execution',
      icon: <FileTextOutlined />,
      label: <Link to="/batch-execution">批量执行</Link>,
    }] : []),
    {
      key: '/redis',
      icon: <DatabaseOutlined />,
      label: <Link to="/redis">Redis管理</Link>,
    },
    ...(hasRole('ADMIN') || hasRole('EXECUTE') ? [{
      key: '/kafka',
      icon: <DatabaseOutlined />,
      label: <Link to="/kafka">Kafka管理</Link>,
    }] : []),
    // @AI-End Xk9Lm 20260706 Claude
    ...(hasRole('ADMIN') ? [{
      key: '/connection',
      icon: <LinkOutlined />,
      label: <Link to="/connection">连接管理</Link>,
    }] : []),
    {
      key: '/explorer',
      icon: <DatabaseOutlined />,
      label: <Link to="/explorer">数据库对象</Link>,
    },
    // @AI-Begin tJ5kL 20260626 Claude
    // 执行记录已嵌入SQL查询页签，移除独立导航
    // @AI-End tJ5kL 20260626 Claude
    // @AI-Begin Lm1Ev 20260625 Claude
    {
      key: '/dashboard',
      icon: <BarChartOutlined />,
      label: <Link to="/dashboard">数据看板</Link>,
    },
    ...(hasRole('ADMIN') || hasRole('EXECUTE') ? [{
      key: '/performance',
      icon: <ThunderboltOutlined />,
      label: <Link to="/performance">性能分析</Link>,
    }] : []),
    // @AI-End Lm1Ev 20260625 Claude
    // @AI-Begin Lm4Ev 20260625 Claude
    ...(aiEnabled && (hasRole('ADMIN') || hasRole('EXECUTE')) ? [{
      key: '/copilot',
      icon: <RobotOutlined />,
      label: <Link to="/copilot">AI Copilot</Link>,
    }] : []),
    ...(hasRole('ADMIN') ? [{
      key: '/ai-usage',
      icon: <BarChartOutlined />,
      label: <Link to="/ai-usage">AI 用量</Link>,
    }] : []),
    // @AI-End Lm4Ev 20260625 Claude
    // @AI-Begin Lm3Ev 20260625 Claude
    {
      key: '/sql-snippets',
      icon: <FileTextOutlined />,
      label: <Link to="/sql-snippets">我的 SQL</Link>,
    },
    // @AI-Begin ET005 20260626 Claude
    {
      key: '/export-tasks',
      icon: <CloudDownloadOutlined />,
      label: <Link to="/export-tasks">导出任务</Link>,
    },
    // @AI-End ET005 20260626 Claude
    ...(hasRole('ADMIN') ? [{
      key: '/masking-rules',
      icon: <LockOutlined />,
      label: <Link to="/masking-rules">脱敏规则</Link>,
    }] : []),
    ...(hasRole('ADMIN') ? [{
      key: '/grants',
      icon: <LinkOutlined />,
      label: <Link to="/grants">连接授权</Link>,
    }] : []),
    // @AI-End Lm3Ev 20260625 Claude
    // @AI-Begin AC005 20260626 Claude
    ...(hasRole('ADMIN') ? [{
      key: '/audit',
      icon: <AuditOutlined />,
      label: <Link to="/audit">审计中心</Link>,
    }] : []),
    // @AI-End AC005 20260626 Claude
    ...(hasRole('ADMIN') ? [{
      key: '/user',
      icon: <UsergroupAddOutlined />,
      label: <Link to="/user">用户管理</Link>,
    }] : []),
  ];

  const handleChangePassword = async () => {
    try {
      const values = await changePasswordForm.validateFields();
      // 密码在传输前做 MD5，与后端约定一致
      await api.post('/auth/change-password', {
        oldPassword: md5(values.oldPassword),
        newPassword: md5(values.newPassword),
      }, {
        headers: {
          Authorization: `Bearer ${token}`,
        },
      });
      message.success('密码修改成功');
      setChangePasswordVisible(false);
      changePasswordForm.resetFields();
    } catch (error: any) {
      message.error(error.response?.data?.message || error.message || '密码修改失败');
    }
  };

  const userMenuItems = [
    {
      key: 'username',
      label: (
        <span>
          <UserOutlined /> {user?.username} ({user?.role === 'ADMIN' ? '管理员' : user?.role === 'EXECUTE' ? '执行角色' : '查询角色'})
        </span>
      ),
      disabled: true,
    },
    {
      type: 'divider' as const,
    },
    ...(hasRole('ADMIN') ? [{
      key: 'settings',
      label: (
        <span>
          <SettingOutlined /> 系统设置
        </span>
      ),
      onClick: () => {
        navigate('/settings');
      },
    }, {
      type: 'divider' as const,
    }] : []),
    // @AI-Begin Lt7Ev 20260625 Claude
    {
      key: 'toggleTheme',
      label: (
        <span>
          <BulbOutlined /> {isDark ? '切换到亮色' : '切换到暗色'}
        </span>
      ),
      onClick: toggleTheme,
    },
    {
      key: 'toggleLang',
      label: (
        <span>
          <GlobalOutlined /> 语言 / Language
        </span>
      ),
      onClick: toggleLang,
    },
    {
      type: 'divider' as const,
    },
    // @AI-End Lt7Ev 20260625 Claude
    {
      key: 'changePassword',
      label: (
        <span>
          <LockOutlined /> 修改密码
        </span>
      ),
      onClick: () => {
        setChangePasswordVisible(true);
        changePasswordForm.resetFields();
      },
    },
    {
      type: 'divider' as const,
    },
    {
      key: 'logout',
      label: (
        <span>
          <LogoutOutlined /> 退出登录
        </span>
      ),
      onClick: () => {
        logout();
        navigate('/login');
      },
    },
  ];

  return (
    <AntLayout className="app-container">
      <Header style={{ display: 'flex', alignItems: 'center', background: '#001529', justifyContent: 'space-between' }}>
        <div style={{ display: 'flex', alignItems: 'center', flex: 1 }}>
          <div style={{ color: '#fff', fontSize: '20px', fontWeight: 'bold', marginRight: '40px' }}>
            数据库管理系统
          </div>
          <Menu
            theme="dark"
            mode="horizontal"
            selectedKeys={[location.pathname]}
            items={menuItems}
            style={{ flex: 1, minWidth: 0 }}
          />
        </div>
        {/* @AI-Begin Lt8Ev 20260625 Claude */}
        {tx.connectionId != null && (
          <Space style={{ marginRight: 16 }} size={4}>
            <Tag color={tx.autoCommit ? 'green' : 'gold'}>
              {tx.connectionName ? `${tx.connectionName} · ` : ''}
              {tx.autoCommit ? '自动提交' : '手动提交'}
            </Tag>
            {!tx.autoCommit && (
              <Tag color={tx.hasUncommitted ? 'red' : 'default'}>
                {tx.hasUncommitted ? '有未提交事务' : '无未提交更改'}
              </Tag>
            )}
          </Space>
        )}
        {/* @AI-End Lt8Ev 20260625 Claude */}
        <Dropdown menu={{ items: userMenuItems }} placement="bottomRight">
          <Button type="text" style={{ color: '#fff' }}>
            <Space>
              <UserOutlined />
              {user?.username}
            </Space>
          </Button>
        </Dropdown>
      </Header>
      <Content className="content-container">{children}</Content>
      {/* @AI-Begin Lt9Ev 20260625 Claude */}
      <OnboardingGuide
        onChangePassword={() => { setChangePasswordVisible(true); changePasswordForm.resetFields(); }}
        onGoConnections={() => navigate('/connection')}
      />
      {/* @AI-End Lt9Ev 20260625 Claude */}
      <Modal
        title="修改密码"
        open={changePasswordVisible}
        onOk={handleChangePassword}
        onCancel={() => {
          setChangePasswordVisible(false);
          changePasswordForm.resetFields();
        }}
        width={500}
      >
        <Form form={changePasswordForm} layout="vertical">
          <Form.Item
            name="oldPassword"
            label="旧密码"
            rules={[{ required: true, message: '请输入旧密码' }]}
          >
            <Input.Password placeholder="请输入旧密码" />
          </Form.Item>
          <Form.Item
            name="newPassword"
            label="新密码"
            rules={[
              { required: true, message: '请输入新密码' },
              { min: 6, message: '密码长度至少6位' },
            ]}
          >
            <Input.Password placeholder="请输入新密码（至少6位）" />
          </Form.Item>
          <Form.Item
            name="confirmPassword"
            label="确认新密码"
            dependencies={['newPassword']}
            rules={[
              { required: true, message: '请确认新密码' },
              ({ getFieldValue }) => ({
                validator(_, value) {
                  if (!value || getFieldValue('newPassword') === value) {
                    return Promise.resolve();
                  }
                  return Promise.reject(new Error('两次输入的密码不一致'));
                },
              }),
            ]}
          >
            <Input.Password placeholder="请再次输入新密码" />
          </Form.Item>
        </Form>
      </Modal>
    </AntLayout>
  );
};

export default Layout;

