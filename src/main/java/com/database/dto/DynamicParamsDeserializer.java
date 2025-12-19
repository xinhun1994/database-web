package com.database.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;

/**
 * 兼容 dynamicParams 的两种传参形式：
 * 1) JSON 对象：{"tenant":"1"}
 * 2) JSON 字符串："{"tenant":"1"}"
 *
 * 旧数据/前端表格记录里 dynamicParams 可能是字符串，测试连接时会直接 POST，导致后端反序列化失败。
 */
public class DynamicParamsDeserializer extends JsonDeserializer<Map<String, String>> {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public Map<String, String> deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        JsonToken token = p.currentToken();
        if (token == null) {
            token = p.nextToken();
        }

        if (token == JsonToken.VALUE_NULL) {
            return null;
        }

        // 正常对象：{"a":"b"}
        if (token == JsonToken.START_OBJECT) {
            return MAPPER.readValue(p, MAPPER.getTypeFactory().constructMapType(Map.class, String.class, String.class));
        }

        // 字符串： "{\"a\":\"b\"}"
        if (token == JsonToken.VALUE_STRING) {
            String raw = p.getValueAsString();
            if (raw == null || raw.trim().isEmpty()) {
                return null;
            }
            String trimmed = raw.trim();
            // 若不是 JSON 对象字符串，直接返回空 map（避免再次抛错影响主流程）
            if (!trimmed.startsWith("{")) {
                return Collections.emptyMap();
            }
            return MAPPER.readValue(trimmed, MAPPER.getTypeFactory().constructMapType(Map.class, String.class, String.class));
        }

        // 其他不支持类型：尽量返回空，避免整个请求失败
        return Collections.emptyMap();
    }
}


