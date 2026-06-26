package com.database.service;

import com.database.dto.ExplainTree;

// @AI-Begin Ep3Sv 20260625 Claude
/**
 * 原生执行计划服务：按 DatabaseType 分发到各库方言的 EXPLAIN。
 */
public interface ExplainService {

    /**
     * 获取 SQL 的原生执行计划树（含各节点代价占比）。
     *
     * @param connectionId 连接 ID
     * @param sql          待分析 SQL
     */
    ExplainTree explain(Long connectionId, String sql);

    // @AI-Begin Ea1Sv 20260626 Claude
    /**
     * 对 SQL 的原生执行计划做 AI 解读（叠加辅助），返回 Markdown 文本。
     */
    String analyze(Long connectionId, String sql);
    // @AI-End Ea1Sv 20260626 Claude
}
// @AI-End Ep3Sv 20260625 Claude
