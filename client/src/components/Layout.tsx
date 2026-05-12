import React, { useState } from 'react';
import { Layout as AntLayout, Menu, Dropdown, Button, Space, Modal, Form, Input, message } from 'antd';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import {
  DatabaseOutlined,
  SearchOutlined,
  UsergroupAddOutlined,
  LinkOutlined,
  HistoryOutlined,
  UserOutlined,
  LogoutOutlined,
  LockOutlined,
  RobotOutlined,
  FileTextOutlined,
  SettingOutlined,
  BarChartOutlined,
} from '@ant-design/icons';
import { useAuth } from '../contexts/AuthContext';
import { useAIConfig } from '../contexts/AIConfigContext';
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
  const [changePasswordVisible, setChangePasswordVisible] = useState(false);
  const [changePasswordForm] = Form.useForm();

  const menuItems = [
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
    {
      key: '/query',
      icon: <SearchOutlined />,
      label: <Link to="/query">SQL查询</Link>,
    },
    {
      key: '/query-history',
      icon: <HistoryOutlined />,
      label: <Link to="/query-history">执行记录</Link>,
    },
    {
      key: '/statistics-query',
      icon: <BarChartOutlined />,
      label: <Link to="/statistics-query">统计查询</Link>,
    },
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
    ...(hasRole('ADMIN') || hasRole('EXECUTE') ? [{
      key: '/batch-execution',
      icon: <FileTextOutlined />,
      label: <Link to="/batch-execution">批量执行</Link>,
    }] : []),
    ...(aiEnabled ? [{
      key: '/ai-chat',
      icon: <RobotOutlined />,
      label: <Link to="/ai-chat">AI 智能问答</Link>,
    }] : []),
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

