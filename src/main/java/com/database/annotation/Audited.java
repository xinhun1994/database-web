package com.database.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// @AI-Begin Au2An 20260625 Claude
/**
 * 标记需要审计的方法，由 AuditAspect 无侵入采集。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {
    /** 操作类型：LOGIN/CONN_CHANGE/WRITE_SQL/EXPORT/AI_CALL/... */
    String action();
}
// @AI-End Au2An 20260625 Claude
