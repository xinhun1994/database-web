package com.database.service.ai;

import com.database.dto.AIModelOptionDTO;
import com.database.exception.AiServiceException;
import com.database.util.OkHttpSslUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.apache.commons.lang3.StringUtils;

import javax.net.ssl.SSLContext;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class OpenAICompatibleModelsApi {

    private OpenAICompatibleModelsApi() {
    }

    // @AI-Begin R5tYw 20260707 Claude
    /** 获取共享的信任所有证书的 SSLContext，解决内网/自签名 API 的 PKIX 路径问题 */
    private static final SSLContext TRUST_ALL_SSL_CONTEXT = OkHttpSslUtils.getTrustAllSslContext();
    private static final X509TrustManager TRUST_ALL_MANAGER = OkHttpSslUtils.getTrustAllManager();
    // @AI-End R5tYw 20260707 Claude

    public static List<AIModelOptionDTO> fetchModels(String baseUrl, String apiKey, ObjectMapper objectMapper) {
        if (StringUtils.isBlank(apiKey)) {
            throw AiServiceException.badRequest("请先配置 API Key 后再获取模型列表");
        }
        if (StringUtils.isBlank(baseUrl)) {
            throw AiServiceException.badRequest("请先配置 Base URL");
        }

        String url = normalizeBaseUrl(baseUrl) + "/models";
        // @AI-Begin R5tYw 20260707 Claude
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .sslSocketFactory(TRUST_ALL_SSL_CONTEXT.getSocketFactory(), TRUST_ALL_MANAGER)
                .hostnameVerifier((hostname, session) -> true)
                .build();
        // @AI-End R5tYw 20260707 Claude

        Request request = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + apiKey)
                .header("Accept", "application/json")
                .get()
                .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw AiServiceException.providerUnavailable(
                        "获取模型列表失败: " + response.code() + " " + response.message());
            }
            return parseModels(response.body().string(), objectMapper);
        } catch (AiServiceException e) {
            throw e;
        } catch (IOException e) {
            throw AiServiceException.providerUnavailable("获取模型列表失败: " + e.getMessage(), e);
        }
    }

    private static List<AIModelOptionDTO> parseModels(String body, ObjectMapper objectMapper) throws IOException {
        JsonNode root = objectMapper.readTree(body);
        JsonNode data = root.get("data");
        if (data == null || !data.isArray()) {
            throw AiServiceException.providerUnavailable("模型列表响应格式错误");
        }

        List<AIModelOptionDTO> models = new ArrayList<>();
        for (JsonNode item : data) {
            String id = item.path("id").asText(null);
            if (StringUtils.isBlank(id)) {
                continue;
            }
            String name = item.path("name").asText(null);
            if (StringUtils.isBlank(name)) {
                name = id;
            }
            models.add(new AIModelOptionDTO(id, name));
        }

        if (models.isEmpty()) {
            throw AiServiceException.providerUnavailable("未获取到可用模型");
        }

        models.sort(Comparator.comparing(AIModelOptionDTO::getId));
        return models;
    }

    private static String normalizeBaseUrl(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
