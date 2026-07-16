package com.database.util;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.X509Certificate;

/**
 * OkHttp SSL 工具类 — 提供信任所有证书的 SSL 配置，用于解决内网/自签名 API 的 PKIX 证书路径问题
 */
// @AI-Begin R5tYw 20260707 Claude
public final class OkHttpSslUtils {

    private OkHttpSslUtils() {}

    /** 信任所有证书的 TrustManager */
    private static final X509TrustManager TRUST_ALL_MANAGER = new X509TrustManager() {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) {}

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) {}

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    };

    /** 信任所有证书的 SSLContext（懒加载） */
    private static volatile SSLContext trustAllSslContext;

    public static SSLContext getTrustAllSslContext() {
        if (trustAllSslContext == null) {
            synchronized (OkHttpSslUtils.class) {
                if (trustAllSslContext == null) {
                    try {
                        SSLContext ctx = SSLContext.getInstance("TLS");
                        ctx.init(null, new TrustManager[] { TRUST_ALL_MANAGER }, new java.security.SecureRandom());
                        trustAllSslContext = ctx;
                    } catch (NoSuchAlgorithmException | KeyManagementException e) {
                        throw new RuntimeException("初始化SSL上下文失败", e);
                    }
                }
            }
        }
        return trustAllSslContext;
    }

    public static X509TrustManager getTrustAllManager() {
        return TRUST_ALL_MANAGER;
    }
}
// @AI-End R5tYw 20260707 Claude
