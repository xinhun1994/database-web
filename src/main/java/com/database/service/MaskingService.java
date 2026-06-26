package com.database.service;

import java.util.List;
import java.util.Map;

// @AI-Begin Ms5Ev 20260625 Claude
/**
 * 结果集脱敏服务：在查询/导出的单一出口处按规则与当前角色掩码敏感列。
 */
public interface MaskingService {

    /**
     * 对结果行集合按脱敏规则与当前角色掩码（原地或返回新集合均可，调用方以返回值为准）。
     *
     * @param rows        结果行（列名 → 值）
     * @param currentRole 当前用户角色（ADMIN/EXECUTE/QUERY，可空）
     * @return 脱敏后的结果行
     */
    List<Map<String, Object>> mask(List<Map<String, Object>> rows, String currentRole);
}
// @AI-End Ms5Ev 20260625 Claude
