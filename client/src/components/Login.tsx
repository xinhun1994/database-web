import React, { useEffect, useState } from 'react';
import { Form, Input, Button, Card } from 'antd';
import {
  UserOutlined,
  LockOutlined,
  DatabaseOutlined,
  SearchOutlined,
  ApiOutlined,
} from '@ant-design/icons';
import { useAuth } from '../contexts/AuthContext';
import { useNavigate } from 'react-router-dom';
import md5 from 'md5';
import LoginIllustration from './LoginIllustration';
import './Login.css';

const FEATURES = [
  { icon: <DatabaseOutlined />, text: '多类型数据库对象浏览' },
  { icon: <SearchOutlined />, text: 'SQL 查询与执行记录' },
  { icon: <ApiOutlined />, text: '统一连接与权限管理' },
];

const Login: React.FC = () => {
  const [loading, setLoading] = useState(false);
  const { login } = useAuth();
  const navigate = useNavigate();

  // @AI-Begin DBWAUTO 20260810 Claude Code
  // 工作台自动登录:URL 带 ?auto=admin 时,用内置管理员账号自动登录并进入查询页(供个人工作台接入)
  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    if (params.get('auto') === 'admin') {
      setLoading(true);
      login('admin', md5('admin'))
        .then(() => navigate('/query'))
        .catch(() => setLoading(false));
    }
  }, [login, navigate]);
  // @AI-End DBWAUTO 20260810 Claude Code

  const onFinish = async (values: { username: string; password: string }) => {
    setLoading(true);
    try {
      await login(values.username, md5(values.password));
      // @AI-Begin LGRED 20260710 xuderong
      navigate('/query');
      // @AI-End LGRED
    } catch {
      // 错误已在 AuthContext 中处理
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="login-page">
      <section className="login-brand">
        <div
          className="login-brand-bg"
          aria-hidden
          style={{ backgroundImage: `url(${process.env.PUBLIC_URL}/assets/login-bg.svg)` }}
        />
        <div className="login-brand-overlay" aria-hidden />

        <div className="login-brand-inner">
          <header className="login-brand-header">
            <img
              src={`${process.env.PUBLIC_URL}/assets/login-logo.svg`}
              alt=""
              className="login-logo"
              width={56}
              height={56}
            />
            <div>
              <h1 className="login-brand-title">数据库管理系统</h1>
              <p className="login-brand-subtitle">Database Management Console</p>
            </div>
          </header>

          <LoginIllustration />

          <ul className="login-features">
            {FEATURES.map((item) => (
              <li key={item.text}>
                <span className="login-feature-icon">{item.icon}</span>
                <span>{item.text}</span>
              </li>
            ))}
          </ul>
        </div>
      </section>

      <section className="login-form-section">
        <Card className="login-card" bordered={false}>
          <div className="login-card-header">
            <img
              src={`${process.env.PUBLIC_URL}/assets/login-logo.svg`}
              alt=""
              className="login-logo login-logo--compact"
              width={44}
              height={44}
            />
            <h2 className="login-card-title">欢迎登录</h2>
            <p className="login-card-desc">请使用您的账号访问数据库管理平台</p>
          </div>

          <Form
            name="login"
            onFinish={onFinish}
            autoComplete="off"
            size="large"
            layout="vertical"
          >
            <Form.Item
              name="username"
              label="用户名"
              rules={[{ required: true, message: '请输入用户名!' }]}
            >
              <Input prefix={<UserOutlined />} placeholder="请输入用户名" />
            </Form.Item>

            <Form.Item
              name="password"
              label="密码"
              rules={[{ required: true, message: '请输入密码!' }]}
            >
              <Input.Password prefix={<LockOutlined />} placeholder="请输入密码" />
            </Form.Item>

            <Form.Item className="login-submit-item">
              <Button
                type="primary"
                htmlType="submit"
                block
                loading={loading}
                className="login-submit-btn"
              >
                登 录
              </Button>
            </Form.Item>
          </Form>
        </Card>

        <p className="login-footer">© {new Date().getFullYear()} 数据库管理系统</p>
      </section>
    </div>
  );
};

export default Login;
