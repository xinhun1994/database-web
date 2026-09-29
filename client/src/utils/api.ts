import axios from 'axios';
import {
  fetchCryptoState,
  getCryptoState,
  encryptPayload,
  isSensitivePath,
} from './transmitCrypto';

// 定义 API baseURL 常量，确保一致性
// @AI-Begin c2Nv8 20260918 Claude Code
// 子路径部署：统一从 CRA PUBLIC_URL 派生（生产构建为 /database-web，npm start 开发态为 ''）
export const BASE_PATH = (process.env.PUBLIC_URL || '').replace(/\/$/, '');
export const API_BASE_URL = `${BASE_PATH}/api`;
// @AI-End c2Nv8 20260918 Claude Code

const api = axios.create({
  baseURL: API_BASE_URL,
  // 大部分接口使用 120 秒超时；对于长时间运行的 SQL 查询/执行，会在具体请求里单独覆盖 timeout
  timeout: 120000,
  headers: {
    'Content-Type': 'application/json',
  },
});

// 请求拦截器：敏感接口自动加密 body（SQL、密码等）
api.interceptors.request.use(
  async (config) => {
    // 确保 baseURL 始终为 /api（防止在某些情况下丢失，特别是在刷新页面时）
    config.baseURL = config.baseURL || API_BASE_URL;
    
    // 设置 Authorization header（曾误存过字符串 "undefined"，需排除）
    const token = localStorage.getItem('token');
    if (token && token !== 'undefined') {
      (config.headers as Record<string, string>)['Authorization'] = `Bearer ${token}`;
    }

    const method = (config.method || '').toLowerCase();
    const hasBody = config.data !== undefined && config.data !== null && method !== 'get';
    const path = (config.baseURL || '') + (config.url || '');
    const isPlainObject = typeof config.data === 'object' && config.data !== null && !(config.data instanceof FormData);
    if (hasBody && isPlainObject && isSensitivePath(path)) {
      try {
        let state = getCryptoState();
        if (!state.publicKeyPem) await fetchCryptoState(API_BASE_URL);
        state = getCryptoState();
        if (state.enabled && state.publicKeyPem) {
          config.data = await encryptPayload(config.data, state.publicKeyPem);
        }
      } catch (e) {
        console.warn('传输加密失败，将发送明文:', e);
      }
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

// 响应拦截器：直接返回 response.data，让调用方直接拿到数据
api.interceptors.response.use(
  (response) => {
    return response.data;
  },
  (error) => {
    if (error.response?.status === 401) {
      // 未授权，清除 token 并跳转到登录页
      localStorage.removeItem('token');
      // @AI-Begin x6Yk3 20260918 Claude Code
      // 整页跳转不经过 react-router，需手动带上子路径前缀
      window.location.href = `${BASE_PATH}/login`;
      // @AI-End x6Yk3 20260918 Claude Code
    }
    const message = error.response?.data?.message || error.message || '请求失败';
    return Promise.reject(new Error(message));
  }
);

export default api;

// Redis管理相关API
import type {
  RedisKeyListRequest,
  RedisKeyListResponse,
  RedisValueRequest,
  RedisValue,
  RedisValueUpdateRequest,
  RedisDeleteRequest,
  RedisFlushRequest,
  Result,
} from '../types';

export const getRedisKeys = (params: RedisKeyListRequest): Promise<Result<RedisKeyListResponse>> => {
  return api.get('/redis/keys', { params });
};

export const getRedisValue = (params: RedisValueRequest): Promise<Result<RedisValue>> => {
  return api.get('/redis/value', { params });
};

export const updateRedisValue = (data: RedisValueUpdateRequest): Promise<Result<void>> => {
  return api.put('/redis/value', data);
};

export const deleteRedisKeys = (data: RedisDeleteRequest): Promise<Result<void>> => {
  return api.delete('/redis/keys', { data });
};

export const flushRedisDatabase = (data: RedisFlushRequest): Promise<Result<void>> => {
  return api.post('/redis/flush', data);
};

export const getRedisDatabaseKeyCount = (connectionId: number, database: number): Promise<Result<number>> => {
  return api.get('/redis/database/count', { params: { connectionId, database } });
};

export const updateRedisHashField = (data: {
  connectionId: number;
  database: number;
  key: string;
  field: string;
  value: string;
}): Promise<Result<void>> => {
  return api.put('/redis/hash/field', data);
};

export const deleteRedisHashField = (data: {
  connectionId: number;
  database: number;
  key: string;
  field: string;
}): Promise<Result<void>> => {
  return api.delete('/redis/hash/field', { data });
};

export const deserializeRedisValue = (data: {
  connectionId: number;
  database: number;
  key: string;
  field?: string;
  format: string;
}): Promise<Result<any>> => {
  return api.post('/redis/deserialize', data);
};

