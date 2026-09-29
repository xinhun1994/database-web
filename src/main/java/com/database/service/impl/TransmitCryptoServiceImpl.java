package com.database.service.impl;

import com.database.service.TransmitCryptoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
// @AI-Begin m8Wq4 20260929 Claude Code
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
// @AI-End m8Wq4 20260929 Claude Code
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.*;
// @AI-Begin p2Hf6 20260929 Claude Code
import java.security.spec.MGF1ParameterSpec;
// @AI-End p2Hf6 20260929 Claude Code
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * 使用 RSA(2048) + AES-256-GCM 混合解密。
 * 前端用 RSA 公钥加密 AES 密钥，用 AES-256-GCM 加密 JSON；此处用私钥解密密钥再解密数据。
 * 密钥对持久化到文件，重启后不变，避免前端缓存旧公钥导致解密失败。
 */
@Slf4j
@Service
public class TransmitCryptoServiceImpl implements TransmitCryptoService {

    private static final String RSA_ALGORITHM = "RSA";
    private static final String RSA_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    // @AI-Begin r5Tn7 20260929 Claude Code
    /**
     * OAEP 参数必须显式指定，不能依赖 JDK 默认值。
     *
     * <p>JDK 对 {@code ...AndMGF1Padding} 的默认 MGF1 摘要是 SHA-1，而前端 WebCrypto 以
     * {@code hash: 'SHA-256'} 导入公钥时，OAEP 的摘要与 MGF1 都用 SHA-256。两侧 MGF1 不一致会
     * 直接抛 {@code BadPaddingException}，导致所有敏感端点开启传输加密后一律解密失败。
     */
    private static final OAEPParameterSpec RSA_OAEP_SPEC = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
    // @AI-End r5Tn7 20260929 Claude Code
    private static final String AES_ALGORITHM = "AES";
    private static final String AES_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH = 128;
    private static final int RSA_KEY_SIZE = 2048;

    @Value("${app.transmit.encrypt-sensitive:true}")
    private boolean encryptionEnabled;

    @Value("${app.transmit.key-file:data/transmit-crypto.key}")
    private String keyFilePath;

    private PrivateKey privateKey;
    private String publicKeyPem;

    @PostConstruct
    public void init() {
        if (!encryptionEnabled) {
            log.info("传输加密已关闭，敏感请求将以明文传输");
            return;
        }
        try {
            Path path = Paths.get(keyFilePath).toAbsolutePath().normalize();
            if (Files.exists(path)) {
                loadKeyPair(path);
                log.info("传输加密已启用，已从文件加载 RSA 密钥对: {}", path);
            } else {
                generateAndSaveKeyPair(path);
                log.info("传输加密已启用，RSA 密钥对已生成并保存: {}", path);
            }
        } catch (Exception e) {
            log.error("初始化传输加密失败，将关闭加密", e);
            encryptionEnabled = false;
        }
    }

    private void loadKeyPair(Path path) throws Exception {
        java.util.List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        if (lines.size() < 2) {
            throw new IllegalStateException("密钥文件格式无效，行数不足");
        }
        byte[] privateBytes = Base64.getDecoder().decode(lines.get(0).trim());
        byte[] publicBytes = Base64.getDecoder().decode(lines.get(1).trim());
        KeyFactory kf = KeyFactory.getInstance(RSA_ALGORITHM);
        this.privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(privateBytes));
        PublicKey publicKey = kf.generatePublic(new X509EncodedKeySpec(publicBytes));
        this.publicKeyPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(publicKey.getEncoded())
                + "\n-----END PUBLIC KEY-----";
    }

    private void generateAndSaveKeyPair(Path path) throws Exception {
        KeyPairGenerator keyGen = KeyPairGenerator.getInstance(RSA_ALGORITHM);
        keyGen.initialize(RSA_KEY_SIZE);
        KeyPair keyPair = keyGen.generateKeyPair();
        this.privateKey = keyPair.getPrivate();
        PublicKey publicKey = keyPair.getPublic();
        this.publicKeyPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(publicKey.getEncoded())
                + "\n-----END PUBLIC KEY-----";
        try {
            Path parent = path.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            String content = Base64.getEncoder().encodeToString(privateKey.getEncoded()) + "\n"
                    + Base64.getEncoder().encodeToString(publicKey.getEncoded()) + "\n";
            Files.write(path, content.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("保存密钥文件失败，下次启动将重新生成密钥: {}", e.getMessage());
        }
    }

    @Override
    public String getPublicKeyPem() {
        return publicKeyPem != null ? publicKeyPem : "";
    }

    @Override
    public String decrypt(String encryptedKeyBase64, String ivBase64, String encryptedDataBase64) {
        if (privateKey == null || encryptedKeyBase64 == null || ivBase64 == null || encryptedDataBase64 == null) {
            throw new IllegalArgumentException("解密参数不完整");
        }
        try {
            byte[] encryptedKey = Base64.getDecoder().decode(encryptedKeyBase64);
            byte[] iv = Base64.getDecoder().decode(ivBase64);
            byte[] encryptedData = Base64.getDecoder().decode(encryptedDataBase64);

            Cipher rsaCipher = Cipher.getInstance(RSA_TRANSFORMATION);
            // @AI-Begin k3Zx9 20260929 Claude Code
            rsaCipher.init(Cipher.DECRYPT_MODE, privateKey, RSA_OAEP_SPEC);
            // @AI-End k3Zx9 20260929 Claude Code
            byte[] aesKeyBytes = rsaCipher.doFinal(encryptedKey);
            SecretKeySpec aesKey = new SecretKeySpec(aesKeyBytes, AES_ALGORITHM);

            Cipher aesCipher = Cipher.getInstance(AES_TRANSFORMATION);
            GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
            aesCipher.init(Cipher.DECRYPT_MODE, aesKey, gcmSpec);
            byte[] decrypted = aesCipher.doFinal(encryptedData);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("传输解密失败", e);
            throw new IllegalArgumentException("解密失败: " + e.getMessage());
        }
    }

    @Override
    public boolean isEncryptionEnabled() {
        return encryptionEnabled && privateKey != null;
    }
}
