import axios from 'axios';

// 定义 API baseURL 常量，确保一致性
const API_BASE_URL = '/api';

const api = axios.create({
  baseURL: API_BASE_URL,
  // AI相关接口（如SQL审计）需要长时间等待模型输出，将超时时间提升到120秒以避免前端过早中断。
  timeout: 120000,
  headers: {
    'Content-Type': 'application/json',
  },
});

// 请求拦截器
api.interceptors.request.use(
  (config) => {
    // 确保 baseURL 始终为 /api（防止在某些情况下丢失，特别是在刷新页面时）
    config.baseURL = config.baseURL || API_BASE_URL;
    const token = localStorage.getItem('token');
    if (token) {
      config.headers = config.headers || {};
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

// 响应拦截器
api.interceptors.response.use(
  (response) => {
    return response.data;
  },
  (error) => {
    if (error.response?.status === 401) {
      // 未授权，清除 token 并跳转到登录页
      localStorage.removeItem('token');
      window.location.href = '/login';
    }
    const message = error.response?.data?.message || error.message || '请求失败';
    return Promise.reject(new Error(message));
  }
);

export default api;

