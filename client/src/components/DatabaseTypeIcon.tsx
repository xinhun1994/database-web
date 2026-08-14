// @AI-Begin Xy7zW 20260813 Claude
import React from 'react';
import { DatabaseOutlined } from '@ant-design/icons';
import { SiMysql, SiPostgresql, SiRedis, SiApachekafka } from '@icons-pack/react-simple-icons';

// 官方 logo（simple-icons）：MySQL/PostgreSQL/Redis/Kafka 有官方图标
const BRAND_ICONS: Record<string, React.ComponentType<any>> = {
  mysql: SiMysql,
  postgresql: SiPostgresql,
  redis: SiRedis,
  kafka: SiApachekafka,
};

// 文字徽标类型：Oracle 因商标原因已从 simple-icons 移除，达梦/GaussDB 无官方图标，用品牌色文字徽标表示
const TEXT_BADGES: Record<string, { label: string; color: string }> = {
  oracle: { label: 'ORACLE', color: '#F80000' },
  dm: { label: 'DM', color: '#1E80FF' },
  gaussdb: { label: 'GaussDB', color: '#C7000B' },
};

interface DatabaseTypeIconProps {
  type: string;
  size?: number;
}

// 数据库类型图标：有官方 logo 的用官方 logo，wordmark 类型用文字徽标，其余用通用图标兜底
const DatabaseTypeIcon: React.FC<DatabaseTypeIconProps> = ({ type, size = 16 }) => {
  const BrandIcon = BRAND_ICONS[type];
  if (BrandIcon) {
    return (
      <span style={{ marginRight: 6, display: 'inline-flex', alignItems: 'center' }}>
        <BrandIcon size={size} color="default" />
      </span>
    );
  }
  const badge = TEXT_BADGES[type];
  if (badge) {
    return (
      <span
        style={{
          marginRight: 6,
          display: 'inline-flex',
          alignItems: 'center',
          justifyContent: 'center',
          height: size,
          minWidth: size,
          padding: '0 3px',
          borderRadius: 3,
          border: `1px solid ${badge.color}`,
          color: badge.color,
          fontSize: 10,
          fontWeight: 600,
          lineHeight: 1,
          boxSizing: 'border-box',
          whiteSpace: 'nowrap',
        }}
      >
        {badge.label}
      </span>
    );
  }
  return <DatabaseOutlined style={{ marginRight: 6, color: '#1890ff' }} />;
};

export default DatabaseTypeIcon;
// @AI-End Xy7zW 20260813 Claude
