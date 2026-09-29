// @AI-Begin S9pX4 20260921 Claude Code
// CRA 开发服务器代理配置（react-scripts 启动时自动加载本文件）
// 注意：package.json 的 proxy 字段只接受字符串，对象式代理必须写在本文件中，
// 否则 npm start 会直接报错退出
const { createProxyMiddleware } = require('http-proxy-middleware');

module.exports = function (app) {
  // 开发态 /api 请求转发到本地后端，并补上后端上下文路径 /database-web
  app.use(
    '/api',
    createProxyMiddleware({
      target: 'http://localhost:8083',
      changeOrigin: true,
      pathRewrite: { '^/api': '/database-web/api' },
    })
  );
};
// @AI-End S9pX4 20260921 Claude Code
