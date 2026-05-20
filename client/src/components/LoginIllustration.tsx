import React from 'react';

/** 登录页左侧数据库主题插画（纯 SVG，无外部依赖） */
const LoginIllustration: React.FC = () => (
  <svg
    className="login-illustration"
    viewBox="0 0 480 320"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden
  >
    <defs>
      <linearGradient id="cylTop" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0%" stopColor="#69b1ff" />
        <stop offset="100%" stopColor="#1677ff" />
      </linearGradient>
      <linearGradient id="cylSide" x1="0" y1="0" x2="1" y2="0">
        <stop offset="0%" stopColor="#0958d9" />
        <stop offset="100%" stopColor="#1677ff" />
      </linearGradient>
      <filter id="softGlow" x="-20%" y="-20%" width="140%" height="140%">
        <feGaussianBlur stdDeviation="4" result="blur" />
        <feMerge>
          <feMergeNode in="blur" />
          <feMergeNode in="SourceGraphic" />
        </feMerge>
      </filter>
    </defs>

    {/* 连接线 */}
    <g stroke="#69b1ff" strokeOpacity="0.45" strokeWidth="1.5" strokeDasharray="6 4">
      <path d="M120 160 L200 120 L280 160 L360 100" />
      <path d="M200 120 L200 200" />
      <path d="M280 160 L280 220" />
    </g>

    {/* 中心主库 */}
    <g filter="url(#softGlow)" transform="translate(168, 88)">
      <ellipse cx="72" cy="12" rx="52" ry="14" fill="url(#cylTop)" />
      <path
        d="M20 12v88c0 7.7 23.3 14 52 14s52-6.3 52-14V12"
        fill="url(#cylSide)"
        opacity="0.95"
      />
      <ellipse cx="72" cy="100" rx="52" ry="14" fill="#4096ff" opacity="0.9" />
      <ellipse cx="72" cy="44" rx="52" ry="12" fill="#ffffff" fillOpacity="0.08" />
      <ellipse cx="72" cy="72" rx="52" ry="12" fill="#ffffff" fillOpacity="0.06" />
    </g>

    {/* 左侧从库 */}
    <g transform="translate(24, 128)" opacity="0.85">
      <ellipse cx="40" cy="8" rx="36" ry="10" fill="#36cfc9" />
      <path d="M4 8v56c0 5.5 16.1 10 36 10s36-4.5 36-10V8" fill="#13a8a8" />
      <ellipse cx="40" cy="64" rx="36" ry="10" fill="#5cdbd3" />
    </g>

    {/* 右侧从库 */}
    <g transform="translate(352, 108)" opacity="0.85">
      <ellipse cx="40" cy="8" rx="36" ry="10" fill="#69b1ff" />
      <path d="M4 8v56c0 5.5 16.1 10 36 10s36-4.5 36-10V8" fill="#0958d9" />
      <ellipse cx="40" cy="64" rx="36" ry="10" fill="#4096ff" />
    </g>

    {/* SQL 窗口 */}
    <g transform="translate(56, 28)">
      <rect width="168" height="72" rx="8" fill="#0a1628" fillOpacity="0.65" stroke="#69b1ff" strokeOpacity="0.35" />
      <circle cx="16" cy="16" r="4" fill="#ff4d4f" fillOpacity="0.8" />
      <circle cx="30" cy="16" r="4" fill="#faad14" fillOpacity="0.8" />
      <circle cx="44" cy="16" r="4" fill="#52c41a" fillOpacity="0.8" />
      <text x="14" y="38" fill="#91caff" fontSize="11" fontFamily="Consolas, monospace">SELECT *</text>
      <text x="14" y="54" fill="#69b1ff" fontSize="11" fontFamily="Consolas, monospace">FROM users;</text>
    </g>

    {/* 数据流粒子 */}
    <circle className="login-particle login-particle-1" cx="200" cy="120" r="4" fill="#36cfc9" />
    <circle className="login-particle login-particle-2" cx="280" cy="160" r="4" fill="#69b1ff" />
    <circle className="login-particle login-particle-3" cx="360" cy="100" r="4" fill="#91caff" />
  </svg>
);

export default LoginIllustration;
