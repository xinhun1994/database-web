package com.database.exception;

import com.database.dto.GuardResult;
import lombok.Getter;

// @AI-Begin Cr2Ex 20260625 Claude
/**
 * 危险 SQL 命中拦截规则、但未携带二次确认标记时抛出。
 * 由全局异常处理转换为 409，并回带 {@link GuardResult} 供前端弹确认框。
 */
@Getter
public class ConfirmRequiredException extends RuntimeException {

    private final transient GuardResult guardResult;

    public ConfirmRequiredException(GuardResult guardResult) {
        super("该操作命中危险规则，需二次确认");
        this.guardResult = guardResult;
    }
}
// @AI-End Cr2Ex 20260625 Claude
