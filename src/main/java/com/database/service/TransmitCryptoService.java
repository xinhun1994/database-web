package com.database.service;

/**
 * 前后端传输加密：提供公钥给前端、用私钥解密请求体。
 * 前端使用 RSA 公钥加密 AES 密钥，用 AES 加密 JSON 请求体；本服务用私钥解密 AES 密钥再解密请求体。
 */
public interface TransmitCryptoService {

    /**
     * 获取 RSA 公钥（PEM 格式），供前端加密使用。
     */
    String getPublicKeyPem();

    /**
     * 混合解密：先 RSA 解密得到 AES 密钥，再用 AES 解密数据。
     *
     * @param encryptedKeyBase64  RSA 加密的 AES 密钥（Base64）
     * @param ivBase64            AES 的 IV（Base64，16 字节）
     * @param encryptedDataBase64 AES 加密的 JSON（Base64）
     * @return 解密后的 JSON 字符串
     */
    String decrypt(String encryptedKeyBase64, String ivBase64, String encryptedDataBase64);

    /**
     * 是否启用传输加密（若未配置或为 false，则不解密，兼容未加密请求）。
     */
    boolean isEncryptionEnabled();
}
