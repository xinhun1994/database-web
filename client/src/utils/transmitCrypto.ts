/**
 * 前后端敏感信息传输加密（RSA + AES-GCM）。
 * 使用浏览器 Web Crypto API，无额外依赖。
 */

const AES_GCM_IV_LENGTH = 12;
const AES_KEY_LENGTH = 256;

function base64Encode(bytes: ArrayBuffer): string {
  const u8 = new Uint8Array(bytes);
  let binary = '';
  for (let i = 0; i < u8.length; i++) binary += String.fromCharCode(u8[i]);
  return btoa(binary);
}

function base64Decode(str: string): ArrayBuffer {
  const binary = atob(str);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes.buffer;
}

/**
 * 从 PEM 公钥字符串解析并导入为 CryptoKey（RSA-OAEP SHA-256）。
 */
async function importPublicKeyFromPem(pem: string): Promise<CryptoKey> {
  const pemContents = pem
    .replace(/-----BEGIN PUBLIC KEY-----/g, '')
    .replace(/-----END PUBLIC KEY-----/g, '')
    .replace(/\s/g, '');
  const binary = base64Decode(pemContents);
  return await crypto.subtle.importKey(
    'spki',
    binary,
    { name: 'RSA-OAEP', hash: 'SHA-256' },
    false,
    ['encrypt']
  );
}

/**
 * 使用 AES-256-GCM 加密明文。
 */
async function aesGcmEncrypt(
  plaintext: string,
  key: CryptoKey,
  iv: Uint8Array
): Promise<ArrayBuffer> {
  const encoded = new TextEncoder().encode(plaintext);
  return await crypto.subtle.encrypt(
    {
      name: 'AES-GCM',
      iv,
      tagLength: 128,
    },
    key,
    encoded
  );
}

/**
 * 使用 RSA-OAEP 加密一段短数据（如 AES 密钥）。
 */
async function rsaEncrypt(publicKey: CryptoKey, data: ArrayBuffer): Promise<ArrayBuffer> {
  return await crypto.subtle.encrypt(
    {
      name: 'RSA-OAEP',
    },
    publicKey,
    data
  );
}

let cachedPublicKey: CryptoKey | null = null;
let cachedPem: string | null = null;

/**
 * 获取服务端公钥并导入为 CryptoKey（带简单缓存，PEM 不变则复用）。
 */
export async function getPublicCryptoKey(publicKeyPem: string): Promise<CryptoKey> {
  if (cachedPublicKey && cachedPem === publicKeyPem) return cachedPublicKey;
  cachedPem = publicKeyPem;
  cachedPublicKey = await importPublicKeyFromPem(publicKeyPem);
  return cachedPublicKey;
}

/**
 * 加密请求体：先 AES-GCM 加密 JSON，再用 RSA 加密 AES 密钥，返回 { encryptedKey, encryptedData, iv }（均为 base64）。
 */
export async function encryptPayload(
  payload: object,
  publicKeyPem: string
): Promise<{ encryptedKey: string; encryptedData: string; iv: string }> {
  const publicKey = await getPublicCryptoKey(publicKeyPem);
  const json = JSON.stringify(payload);

  const iv = crypto.getRandomValues(new Uint8Array(AES_GCM_IV_LENGTH));
  const aesKey = await crypto.subtle.generateKey(
    { name: 'AES-GCM', length: AES_KEY_LENGTH },
    true,
    ['encrypt']
  );

  const ciphertext = await aesGcmEncrypt(json, aesKey, iv);
  const rawKey = await crypto.subtle.exportKey('raw', aesKey);
  const encryptedAesKey = await rsaEncrypt(publicKey, rawKey);

  return {
    encryptedKey: base64Encode(encryptedAesKey),
    encryptedData: base64Encode(ciphertext),
    iv: base64Encode(iv),
  };
}

/**
 * 判断当前接口是否为“敏感接口”（需要加密 body）。
 * 登录/修改密码不加密，避免 RSA 与浏览器差异导致解密失败，确保登录可用。
 */
// @AI-Begin z8Pw5 20260918 Claude Code
// 子路径部署前缀（生产构建为 /database-web，开发态为 ''）
const PUBLIC_PREFIX = (process.env.PUBLIC_URL || '').replace(/\/$/, '');
// @AI-End z8Pw5 20260918 Claude Code
const SENSITIVE_PATH_PATTERNS = [
  /^\/api\/connection(\/test)?$/,
  /^\/api\/connection\/\d+$/,
  // @AI-Begin B6qZ4 20261204 Claude Code
  /^\/api\/query\/(execute|update|export|update-record|delete-records)$/,
  // @AI-End B6qZ4 20261204 Claude Code
  /^\/api\/ai\/sql\/(audit|optimize|generate|autocomplete|error-fix)$/,
  /^\/api\/ai\/query\/analyze$/,
  // @AI-Begin Ef2pH 20261015 Claude Code
  // 与后端 EncryptedPayloadFilter 对齐：覆盖 /api/ai/chat 及全部子路径（stream、poll、agent）
  /^\/api\/ai\/chat(\/.*)?$/,
  // @AI-End Ef2pH 20261015 Claude Code
  /^\/api\/ai\/database\/insights/,
  /^\/api\/batch-execution\/start$/,
  // @AI-Begin r5Zb8 20260929 Claude Code
  // AI 模型配置携带 API Key，读写与连通性测试均需加密
  /^\/api\/settings\/ai-model(\/test|\/models)?$/,
  // @AI-End r5Zb8 20260929 Claude Code
];

export function isSensitivePath(url: string): boolean {
  try {
    // @AI-Begin m4Vq9 20260918 Claude Code
    // 先剥掉 /database-web 等子路径前缀，保证 ^/api/... 锚定正则在子路径部署下仍能命中
    let path = new URL(url, window.location.origin).pathname;
    if (PUBLIC_PREFIX && path.startsWith(PUBLIC_PREFIX + '/')) {
      path = path.substring(PUBLIC_PREFIX.length);
    }
    // @AI-End m4Vq9 20260918 Claude Code
    return SENSITIVE_PATH_PATTERNS.some((p) => p.test(path));
  } catch {
    return false;
  }
}

export type CryptoState = {
  enabled: boolean;
  publicKeyPem: string | null;
};

let cryptoState: CryptoState = { enabled: false, publicKeyPem: null };

/**
 * 从服务端拉取公钥并更新本地加密开关状态。
 */
export async function fetchCryptoState(apiBaseUrl: string): Promise<CryptoState> {
  try {
    const res = await fetch(`${apiBaseUrl}/crypto/public-key`);
    if (!res.ok) {
      cryptoState = { enabled: false, publicKeyPem: null };
      return cryptoState;
    }
    const json = await res.json();
    const data = json?.data ?? json;
    const enabled = !!data?.enabled && !!data?.publicKeyPem;
    cryptoState = {
      enabled,
      publicKeyPem: data?.publicKeyPem ?? null,
    };
    return cryptoState;
  } catch {
    cryptoState = { enabled: false, publicKeyPem: null };
    return cryptoState;
  }
}

export function getCryptoState(): CryptoState {
  return cryptoState;
}
