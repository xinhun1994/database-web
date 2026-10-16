package com.database.service.ai.agent;

// @AI-Begin At3nN 20261015 Claude Code

import com.database.common.PageResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把查询分页结果裁剪为回传模型/前端的小尺寸预览，避免超大结果撑爆上下文。
 */
final class AgentPreviews {

    /** 回传模型与前端的最大行数 */
    static final int MAX_PREVIEW_ROWS = 50;

    private AgentPreviews() {
    }

    static AgentResultPreview from(PageResult<Map<String, Object>> page) {
        AgentResultPreview preview = new AgentResultPreview();
        List<Map<String, Object>> source = page.getRecords() == null
                ? new ArrayList<>() : page.getRecords();
        List<String> columns = new ArrayList<>();
        if (!source.isEmpty()) {
            columns.addAll(source.get(0).keySet());
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        int count = Math.min(source.size(), MAX_PREVIEW_ROWS);
        for (int i = 0; i < count; i++) {
            Map<String, Object> safe = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : source.get(i).entrySet()) {
                safe.put(entry.getKey(), sanitize(entry.getValue()));
            }
            rows.add(safe);
        }
        preview.setColumns(columns);
        preview.setRows(rows);
        preview.setTotal(page.getTotal());
        preview.setTruncated(source.size() > MAX_PREVIEW_ROWS
                || (page.getTotal() != null && page.getTotal() > MAX_PREVIEW_ROWS));
        return preview;
    }

    /** Clob/数组等非常规 JSON 值统一转为字符串，防止序列化失败 */
    private static Object sanitize(Object value) {
        if (value == null || value instanceof Number || value instanceof Boolean
                || value instanceof String) {
            return value;
        }
        return String.valueOf(value);
    }
}
// @AI-End At3nN 20261015 Claude Code
