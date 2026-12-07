package com.database.filter;

import com.database.service.TransmitCryptoService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 对配置的敏感接口：若请求体为 JSON 且包含 encryptedKey/encryptedData/iv，则解密后替换 body，再放行。
 * 不影响未加密请求（无 encryptedKey 时原样放行）。
 */
@Slf4j
@Component
@Order(-100)
@RequiredArgsConstructor
public class EncryptedPayloadFilter extends org.springframework.web.filter.OncePerRequestFilter {

    private static final String APPLICATION_JSON = "application/json";
    private static final String ENCRYPTED_KEY = "encryptedKey";
    private static final String ENCRYPTED_DATA = "encryptedData";
    private static final String IV = "iv";

    /** 登录/修改密码不在此列表，走明文，避免解密失败导致无法登录 */
    private static final List<Pattern> SENSITIVE_PATH_PATTERNS = Arrays.asList(
            Pattern.compile("^/api/connection(/test)?$"),
            Pattern.compile("^/api/connection/\\d+$"),
            // @AI-Begin U5yH1 20261204 Claude Code
            Pattern.compile("^/api/query/(execute|update|export|update-record|delete-records)$"),
            // @AI-End U5yH1 20261204 Claude Code
            Pattern.compile("^/api/ai/sql/(audit|optimize|generate|autocomplete|error-fix)$"),
            Pattern.compile("^/api/ai/query/analyze$"),
            // @AI-Begin Ef1pH 20261015 Claude Code
            // 覆盖 /api/ai/chat 及其全部子路径（stream、poll、agent），matches() 要求全串匹配
            Pattern.compile("^/api/ai/chat(/.*)?$"),
            // @AI-End Ef1pH 20261015 Claude Code
            Pattern.compile("^/api/ai/database/insights"),
            Pattern.compile("^/api/batch-execution/start$"),
            // @AI-Begin h3Kv8 20260929 Claude Code
            // AI 模型配置携带 API Key，读写与连通性测试均需加密
            Pattern.compile("^/api/settings/ai-model(/test|/models)?$")
            // @AI-End h3Kv8 20260929 Claude Code
    );

    private final TransmitCryptoService transmitCryptoService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String method = request.getMethod();
        if (!("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method))) {
            filterChain.doFilter(request, response);
            return;
        }

        String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith(APPLICATION_JSON)) {
            filterChain.doFilter(request, response);
            return;
        }

        // @AI-Begin h7Wp2 20260918 Claude Code
        // getRequestURI() 含 context-path（子路径部署时为 /database-web/api/...），
        // 敏感路径正则按 context 内路径（/api/...）锚定，匹配前必须剥掉 context-path
        String path = request.getRequestURI().substring(request.getContextPath().length());
        // @AI-End h7Wp2 20260918 Claude Code
        if (!isSensitivePath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        byte[] rawBody = StreamUtils.copyToByteArray(request.getInputStream());
        if (rawBody.length == 0) {
            filterChain.doFilter(new CachedBodyRequestWrapper(request, rawBody), response);
            return;
        }

        try {
            String bodyStr = new String(rawBody, StandardCharsets.UTF_8);
            JsonNode root = objectMapper.readTree(bodyStr);
            if (root == null || !root.has(ENCRYPTED_KEY) || !root.has(ENCRYPTED_DATA) || !root.has(IV)) {
                filterChain.doFilter(new CachedBodyRequestWrapper(request, rawBody), response);
                return;
            }

            if (!transmitCryptoService.isEncryptionEnabled()) {
                filterChain.doFilter(new CachedBodyRequestWrapper(request, rawBody), response);
                return;
            }

            String encryptedKey = root.get(ENCRYPTED_KEY).asText();
            String encryptedData = root.get(ENCRYPTED_DATA).asText();
            String iv = root.get(IV).asText();
            String decrypted = transmitCryptoService.decrypt(encryptedKey, iv, encryptedData);
            byte[] decryptedBytes = decrypted.getBytes(StandardCharsets.UTF_8);
            filterChain.doFilter(new CachedBodyRequestWrapper(request, decryptedBytes), response);
        } catch (Exception e) {
            log.warn("解密请求体失败，按原文继续: {}", e.getMessage());
            // 若请求体是加密包但解密失败（如服务重启后前端仍用旧公钥），返回明确提示，避免 Controller 收到加密包导致“用户名/密码为空”
            try {
                String bodyStr = new String(rawBody, StandardCharsets.UTF_8);
                JsonNode root = objectMapper.readTree(bodyStr);
                if (root != null && root.has(ENCRYPTED_KEY)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"code\":400,\"message\":\"传输解密失败，请刷新页面后重新登录\"}");
                    return;
                }
            } catch (Exception ignored) { }
            filterChain.doFilter(new CachedBodyRequestWrapper(request, rawBody), response);
        }
    }

    private static boolean isSensitivePath(String path) {
        for (Pattern p : SENSITIVE_PATH_PATTERNS) {
            if (p.matcher(path).matches()) return true;
        }
        return false;
    }
}
