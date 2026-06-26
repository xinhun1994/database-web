// @AI-Begin Og1Ev 20260625 Claude
import React, { useEffect, useState } from 'react';
import { Modal, Steps, Button, Space, Typography } from 'antd';
import { useAuth } from '../contexts/AuthContext';

const { Paragraph, Text } = Typography;

// @AI-Begin Og2Ev 20260625 Claude
// 模块级守卫：RouteCacheContainer 会同时渲染多个 Layout（多份本组件），
// Modal 渲染在 body portal 会层叠；此处保证整个会话内只由一个实例弹出。
let onboardingClaimed = false;
// @AI-End Og2Ev 20260625 Claude

interface OnboardingGuideProps {
  onChangePassword: () => void;
  onGoConnections: () => void;
}

/**
 * 新手引导：首次登录提示改默认密码、创建连接。按用户名记忆「已完成」。
 */
const OnboardingGuide: React.FC<OnboardingGuideProps> = ({ onChangePassword, onGoConnections }) => {
  const { user, hasRole } = useAuth();
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (!user?.username) {
      return;
    }
    // @AI-Begin Og3Ev 20260625 Claude
    const key = `onboarding-done-${user.username}`;
    if (localStorage.getItem(key) !== '1' && !onboardingClaimed) {
      onboardingClaimed = true; // 只允许一个实例弹出
      setOpen(true);
    }
    // @AI-End Og3Ev 20260625 Claude
  }, [user?.username]);

  const dismiss = () => {
    // @AI-Begin Og4Ev 20260625 Claude
    if (user?.username) {
      localStorage.setItem(`onboarding-done-${user.username}`, '1');
    }
    onboardingClaimed = true;
    setOpen(false);
    // @AI-End Og4Ev 20260625 Claude
  };

  return (
    <Modal title="欢迎使用 · 快速上手" open={open} onCancel={dismiss} footer={<Button onClick={dismiss}>我知道了，不再提示</Button>}>
      <Paragraph type="secondary">完成下面几步，快速开始你的数据库管理工作：</Paragraph>
      <Steps
        direction="vertical"
        size="small"
        current={-1}
        items={[
          {
            title: '修改默认密码',
            description: (
              <Space direction="vertical">
                <Text type="secondary">默认账号密码较弱，请尽快修改。</Text>
                <Button size="small" onClick={() => { dismiss(); onChangePassword(); }}>去修改密码</Button>
              </Space>
            ),
          },
          ...(hasRole('ADMIN') ? [{
            title: '创建数据库连接',
            description: (
              <Space direction="vertical">
                <Text type="secondary">在「连接管理」中添加 Oracle/MySQL/达梦/GaussDB/Redis/Kafka 连接，并设置环境与写保护。</Text>
                <Button size="small" onClick={() => { dismiss(); onGoConnections(); }}>去创建连接</Button>
              </Space>
            ),
          }] : []),
          {
            title: '开始查询与可视化',
            description: <Text type="secondary">在「SQL查询」执行语句，或在「数据看板」把结果一键出图。</Text>,
          },
        ]}
      />
    </Modal>
  );
};

export default OnboardingGuide;
// @AI-End Og1Ev 20260625 Claude
