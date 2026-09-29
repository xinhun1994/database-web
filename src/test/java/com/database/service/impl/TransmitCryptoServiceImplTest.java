package com.database.service.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin y6Bc3 20260929 Claude Code
/**
 * 传输加密的信封解密契约测试。
 *
 * <p>背景：前端用 WebCrypto 以 {@code hash: 'SHA-256'} 导入 RSA 公钥，OAEP 的摘要与 MGF1 都是 SHA-256；
 * 而 JDK 对 {@code RSA/ECB/OAEPWithSHA-256AndMGF1Padding} 的默认 MGF1 摘要是 SHA-1。两侧不一致会抛
 * {@code BadPaddingException}，使所有敏感端点开启传输加密后一律解密失败。本测试按前端的加密方式构造
 * 信封，钉住「解密侧必须用 MGF1-SHA256」这一契约。
 */
class TransmitCryptoServiceImplTest {

    /** 与前端 transmitCrypto.ts 一致：OAEP 摘要与 MGF1 均为 SHA-256 */
    private static final OAEPParameterSpec WEB_CRYPTO_OAEP_SPEC = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);

    private TransmitCryptoServiceImpl newService(Path keyFile) {
        TransmitCryptoServiceImpl service = new TransmitCryptoServiceImpl();
        ReflectionTestUtils.setField(service, "encryptionEnabled", true);
        ReflectionTestUtils.setField(service, "keyFilePath", keyFile.toString());
        service.init();
        return service;
    }

    private PublicKey parsePublicKey(String pem) throws Exception {
        String base64 = pem.replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
        return KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    /** 按前端的方式构造信封：RSA-OAEP(MGF1=SHA-256) 包 AES 密钥，AES-256-GCM 包正文 */
    private String[] encryptEnvelope(PublicKey publicKey, String plainBody, OAEPParameterSpec oaepSpec)
            throws Exception {
        byte[] aesKey = new byte[32];
        new SecureRandom().nextBytes(aesKey);

        Cipher rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        rsaCipher.init(Cipher.ENCRYPT_MODE, publicKey, oaepSpec);
        byte[] encryptedKey = rsaCipher.doFinal(aesKey);

        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher aesCipher = Cipher.getInstance("AES/GCM/NoPadding");
        aesCipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, iv));
        byte[] encryptedData = aesCipher.doFinal(plainBody.getBytes(StandardCharsets.UTF_8));

        return new String[] {
                Base64.getEncoder().encodeToString(encryptedKey),
                Base64.getEncoder().encodeToString(iv),
                Base64.getEncoder().encodeToString(encryptedData),
        };
    }

    @Test
    @DisplayName("解密按 WebCrypto 方式加密的信封（MGF1=SHA-256）")
    void decryptsEnvelopeEncryptedWithWebCryptoCompatibleOaep(@TempDir Path tempDir) throws Exception {
        TransmitCryptoServiceImpl service = newService(tempDir.resolve("transmit.key"));
        String plainBody = "{\"apiKey\":\"sk-test\",\"baseUrl\":\"http://localhost:11434/v1\"}";

        String[] envelope = encryptEnvelope(parsePublicKey(service.getPublicKeyPem()), plainBody,
                WEB_CRYPTO_OAEP_SPEC);

        assertEquals(plainBody, service.decrypt(envelope[0], envelope[1], envelope[2]));
    }

    @Test
    @DisplayName("拒绝 MGF1=SHA-1 的密文，避免两侧摘要悄然漂移")
    void rejectsSha1Mgf1Ciphertext(@TempDir Path tempDir) throws Exception {
        TransmitCryptoServiceImpl service = newService(tempDir.resolve("transmit.key"));

        String[] envelope = encryptEnvelope(parsePublicKey(service.getPublicKeyPem()), "{}",
                new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT));

        assertThrows(IllegalArgumentException.class,
                () -> service.decrypt(envelope[0], envelope[1], envelope[2]));
    }

    @Test
    @DisplayName("密钥对持久化：重启后公钥不变且仍可解密")
    void reusesPersistedKeyPairAcrossRestart(@TempDir Path tempDir) throws Exception {
        Path keyFile = tempDir.resolve("transmit.key");
        String pemBefore = newService(keyFile).getPublicKeyPem();
        TransmitCryptoServiceImpl restarted = newService(keyFile);

        assertEquals(pemBefore, restarted.getPublicKeyPem());
        assertTrue(restarted.isEncryptionEnabled());

        String[] envelope = encryptEnvelope(parsePublicKey(pemBefore), "{\"k\":1}", WEB_CRYPTO_OAEP_SPEC);
        assertEquals("{\"k\":1}", restarted.decrypt(envelope[0], envelope[1], envelope[2]));
    }

    @Test
    @DisplayName("关闭开关时不加载密钥、公钥为空")
    void disabledEncryptionServesNoPublicKey(@TempDir Path tempDir) {
        TransmitCryptoServiceImpl service = new TransmitCryptoServiceImpl();
        ReflectionTestUtils.setField(service, "encryptionEnabled", false);
        ReflectionTestUtils.setField(service, "keyFilePath", tempDir.resolve("transmit.key").toString());
        service.init();

        assertFalse(service.isEncryptionEnabled());
        assertEquals("", service.getPublicKeyPem());
    }
}
// @AI-End y6Bc3 20260929 Claude Code
