package com.database.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// @AI-Begin Rt7Kp 20260721 Claude
/**
 * SQL错误修复多轮自动对话中，每一轮的思考摘要。
 * 用于向前端展示大模型连续对话直至得出最终结论的完整思考链路。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RoundThought {
    /** 轮次（从1开始计数） */
    private int round;

    /** 本轮动作标签，如"初步分析"、"深入验证"、"最终结论" */
    private String action;

    /** 本轮思考摘要内容 */
    private String thought;
}
// @AI-End Rt7Kp 20260721 Claude
