package com.database.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

// @AI-Begin Ep1Dt 20260625 Claude
/**
 * 执行计划树节点。
 */
@Data
public class ExplainNode {
    /** 操作/算子（如 table scan、index lookup、NESTED LOOPS） */
    private String operation;
    /** 涉及对象（表/索引名） */
    private String objectName;
    /** 访问方式（如 ALL/ref/range；Oracle 的 FULL/BY INDEX ROWID） */
    private String accessType;
    /** 预估行数 */
    private Long estimatedRows;
    /** 节点代价 */
    private Double cost;
    /** 该节点代价占总代价百分比 */
    private Double costPercent;
    /** 附加信息（如 Using where/Using filesort、过滤条件） */
    private String extra;

    private List<ExplainNode> children = new ArrayList<>();

    public void addChild(ExplainNode child) {
        this.children.add(child);
    }
}
// @AI-End Ep1Dt 20260625 Claude
