package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.enums.DatabaseType;
import com.database.exception.AiServiceException;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.SQLGenerationService;
import com.database.service.ai.SchemaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * SQL生成服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SQLGenerationServiceImpl implements SQLGenerationService {

    private final List<LLMProvider> llmProviders;
    private final SchemaService schemaService;
    private final ConnectionConfigRepository connectionConfigRepository;

    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;

    @Override
    public SQLGenerationResponse generateSQL(SQLGenerationRequest request) {
        if (request.getConnectionId() == null) {
            throw AiServiceException.badRequest("连接ID不能为空");
        }
        if (StringUtils.isBlank(request.getRequirement())) {
            throw AiServiceException.badRequest("需求描述不能为空");
        }

        long connectionId = request.getConnectionId();
        ConnectionConfig config = connectionConfigRepository.findById(connectionId)
                .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());

        LLMProvider provider = getLLMProvider();
        if (provider == null) {
            throw AiServiceException.providerUnavailable("未找到可用的LLM Provider");
        }

        String schemaPrompt = "";
        try {
            schemaPrompt = schemaService.getSchemaPrompt(connectionId);
        } catch (Exception e) {
            log.warn("获取Schema信息失败，将继续生成SQL: {}", e.getMessage());
        }

        String prompt = buildPrompt(request, dbType, schemaPrompt, config.getSchema());

        LLMRequest llmRequest = new LLMRequest();
        llmRequest.setMessages(Arrays.asList(
                new Message("system", "你是一名资深数据库工程师，擅长根据业务描述编写安全、可执行的SQL。"),
                new Message("user", prompt)
        ));

        LLMResponse response = provider.chat(llmRequest);
        return parseResponse(response != null ? response.getContent() : null);
    }

    private String buildPrompt(SQLGenerationRequest request, DatabaseType dbType, String schemaPrompt, String defaultSchema) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("请根据以下信息生成SQL语句：\n");
        prompt.append("数据库类型: ").append(dbType != null ? dbType.getCode() : "UNKNOWN").append("\n");
        if (StringUtils.isNotBlank(defaultSchema)) {
            prompt.append("默认Schema: ").append(defaultSchema).append("\n");
        }
        prompt.append("业务需求: ").append(request.getRequirement()).append("\n");

        if (StringUtils.isNotBlank(request.getBusinessContext())) {
            prompt.append("业务背景: ").append(request.getBusinessContext()).append("\n");
        }
        if (request.getPreferredTables() != null && !request.getPreferredTables().isEmpty()) {
            prompt.append("优先使用的表: ").append(String.join(", ", request.getPreferredTables())).append("\n");
        }
        if (StringUtils.isNotBlank(request.getResultType())) {
            prompt.append("期望SQL类型: ").append(request.getResultType().toUpperCase(Locale.ROOT)).append("\n");
        }
        if (request.getLimit() != null && request.getLimit() > 0) {
            prompt.append("结果限制: 请限制返回记录数不超过 ").append(request.getLimit()).append("\n");
        }
        if (Boolean.TRUE.equals(request.getFormatSql())) {
            prompt.append("请输出格式化的SQL。\n");
        }
        if (StringUtils.isNotBlank(schemaPrompt)) {
            prompt.append("\n数据库Schema信息（可用于理解表结构）:\n").append(schemaPrompt).append("\n");
        }

        prompt.append("\n请严格按照以下JSON格式返回结果，并确保是有效的JSON：\n");
        prompt.append("{\n");
        prompt.append("  \"sql\": \"生成的SQL语句\",\n");
        prompt.append("  \"explanation\": \"一句话说明SQL用途\",\n");
        prompt.append("  \"reasoningSteps\": [\"推理步骤1\", \"推理步骤2\"],\n");
        prompt.append("  \"tables\": [\"涉及的表\"],\n");
        prompt.append("  \"parameters\": [\"需要的参数列表\"],\n");
        prompt.append("  \"validationTips\": [\"执行前的检查建议\"],\n");
        prompt.append("  \"confidence\": 0.9\n");
        prompt.append("}\n");
        prompt.append("仅返回JSON，不要添加额外文本。");
        return prompt.toString();
    }

    @SuppressWarnings("unchecked")
    private SQLGenerationResponse parseResponse(String content) {
        SQLGenerationResponse response = new SQLGenerationResponse();
        if (StringUtils.isBlank(content)) {
            response.setGeneratedSql("");
            return response;
        }
        try {
            String json = cleanJson(content);
            ObjectMapper mapper = new ObjectMapper();
            Map<String, Object> data = mapper.readValue(json, Map.class);
            response.setGeneratedSql(stringValue(data, "sql", "generatedSql"));
            response.setExplanation(stringValue(data, "explanation", "summary", "description"));
            response.setReasoningSteps(stringList(data.get("reasoningSteps")));
            response.setTables(stringList(data.get("tables")));
            response.setParameters(stringList(data.get("parameters")));
            response.setValidationTips(stringList(data.get("validationTips"), stringList(data.get("recommendations"))));
            Object confidence = data.get("confidence");
            if (confidence instanceof Number) {
                response.setConfidence(((Number) confidence).doubleValue());
            } else if (confidence instanceof String) {
                try {
                    response.setConfidence(Double.parseDouble((String) confidence));
                } catch (NumberFormatException ignored) {
                    // ignore
                }
            }
            if (response.getValidationTips() == null || response.getValidationTips().isEmpty()) {
                response.setValidationTips(stringList(data.get("checks")));
            }
        } catch (Exception e) {
            log.warn("解析AI SQL生成结果失败，返回原始文本: {}", e.getMessage());
            response.setGeneratedSql(content.trim());
        }
        if (StringUtils.isBlank(response.getGeneratedSql())) {
            response.setGeneratedSql(content.trim());
        }
        return response;
    }

    private String cleanJson(String raw) {
        String json = raw.trim();
        if (json.startsWith("```json")) {
            json = json.substring(7);
        }
        if (json.startsWith("```")) {
            json = json.substring(3);
        }
        if (json.endsWith("```")) {
            json = json.substring(0, json.length() - 3);
        }
        return json.trim();
    }

    private String stringValue(Map<String, Object> map, String... keys) {
        if (map == null || keys == null) {
            return null;
        }
        for (String key : keys) {
            Object value = map.get(key);
            if (value instanceof String && StringUtils.isNotBlank((String) value)) {
                return (String) value;
            }
        }
        return null;
    }

    private List<String> stringList(Object value) {
        if (value == null) {
            return Collections.emptyList();
        }
        if (value instanceof List) {
            List<?> list = (List<?>) value;
            List<String> result = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
            return result;
        }
        if (value instanceof String) {
            return Collections.singletonList((String) value);
        }
        return Collections.emptyList();
    }

    private List<String> stringList(Object primary, List<String> fallback) {
        List<String> primaryList = stringList(primary);
        if (!primaryList.isEmpty()) {
            return primaryList;
        }
        return fallback != null ? fallback : Collections.emptyList();
    }

    private LLMProvider getLLMProvider() {
        return llmProviders.stream()
                .filter(provider -> provider.getName().equalsIgnoreCase(defaultProvider))
                .filter(LLMProvider::isAvailable)
                .findFirst()
                .orElseGet(() -> llmProviders.stream()
                        .filter(LLMProvider::isAvailable)
                        .findFirst()
                        .orElse(null));
    }
}

