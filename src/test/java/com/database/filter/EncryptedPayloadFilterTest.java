package com.database.filter;

import com.database.service.TransmitCryptoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.FilterChain;
import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin tQ9x4 20260918 Claude Code
/**
 * 传输加密过滤器的子路径部署回归测试。
 *
 * <p>背景：应用通过 {@code server.servlet.context-path=/database-web} 部署后，
 * {@code request.getRequestURI()} 会带上 /database-web 前缀，而敏感路径白名单正则
 * 全部以 {@code ^/api/...} 锚定。若过滤器直接拿 requestURI 匹配，敏感接口的加密
 * 请求体会被静默放行、Controller 收到加密信封导致参数为空。本测试固定“先剥
 * context-path 再匹配”的契约，同时覆盖根路径部署（contextPath 为空串）场景。
 */
class EncryptedPayloadFilterTest {

    private static final String ENCRYPTED_BODY =
            "{\"encryptedKey\":\"k\",\"encryptedData\":\"d\",\"iv\":\"i\"}";

    private EncryptedPayloadFilter newFilter(TransmitCryptoService cryptoService) {
        when(cryptoService.isEncryptionEnabled()).thenReturn(true);
        when(cryptoService.decrypt(anyString(), anyString(), anyString()))
                .thenReturn("{\"name\":\"x\"}");
        return new EncryptedPayloadFilter(cryptoService);
    }

    private MockHttpServletRequest newPost(String requestUri, String contextPath, String servletPath) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", requestUri);
        request.setContextPath(contextPath);
        request.setServletPath(servletPath);
        request.setContentType("application/json");
        request.setContent(ENCRYPTED_BODY.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    @DisplayName("context-path=/database-web 时敏感路径仍能触发解密")
    void sensitivePathUnderContextPathGetsDecrypted() throws Exception {
        TransmitCryptoService cryptoService = mock(TransmitCryptoService.class);
        EncryptedPayloadFilter filter = newFilter(cryptoService);

        MockHttpServletRequest request = newPost(
                "/database-web/api/connection/test", "/database-web", "/api/connection/test");
        filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

        verify(cryptoService).decrypt("k", "i", "d");
    }

    @Test
    @DisplayName("根路径部署（contextPath 为空）时敏感路径行为不变")
    void sensitivePathAtRootGetsDecrypted() throws Exception {
        TransmitCryptoService cryptoService = mock(TransmitCryptoService.class);
        EncryptedPayloadFilter filter = newFilter(cryptoService);

        MockHttpServletRequest request = newPost(
                "/api/connection/test", "", "/api/connection/test");
        filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

        verify(cryptoService).decrypt("k", "i", "d");
    }

    @Test
    @DisplayName("带 context-path 的非敏感路径（登录）不解密")
    void nonSensitivePathUnderContextPathSkipsDecryption() throws Exception {
        TransmitCryptoService cryptoService = mock(TransmitCryptoService.class);
        EncryptedPayloadFilter filter = newFilter(cryptoService);

        MockHttpServletRequest request = newPost(
                "/database-web/api/auth/login", "/database-web", "/api/auth/login");
        filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

        verify(cryptoService, never()).decrypt(anyString(), anyString(), anyString());
    }

    // @AI-Begin v6Bw3 20260929 Claude Code
    @Test
    @DisplayName("AI 模型配置的 PUT / test / models 均触发解密")
    void aiModelSettingsPathsGetDecrypted() throws Exception {
        for (String path : new String[]{
                "/api/settings/ai-model",
                "/api/settings/ai-model/test",
                "/api/settings/ai-model/models"}) {
            TransmitCryptoService cryptoService = mock(TransmitCryptoService.class);
            EncryptedPayloadFilter filter = newFilter(cryptoService);

            MockHttpServletRequest request = newPost(
                    "/database-web" + path, "/database-web", path);
            filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

            verify(cryptoService).decrypt("k", "i", "d");
        }
    }

    @Test
    @DisplayName("AI 模型配置的相似路径不被误命中")
    void aiModelLookalikePathsStayUnencrypted() throws Exception {
        TransmitCryptoService cryptoService = mock(TransmitCryptoService.class);
        EncryptedPayloadFilter filter = newFilter(cryptoService);

        MockHttpServletRequest request = newPost(
                "/database-web/api/settings/ai-model/other", "/database-web",
                "/api/settings/ai-model/other");
        filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

        verify(cryptoService, never()).decrypt(anyString(), anyString(), anyString());
    }
    // @AI-End v6Bw3 20260929 Claude Code
}
// @AI-End tQ9x4 20260918 Claude Code
