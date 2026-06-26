package com.database.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// @AI-Begin Ug3An 20260625 Claude
/**
 * 资源级授权：要求当前用户对入参中的连接具有指定权限（READ/WRITE）。
 * 与全局 {@link RequireRole} 叠加做交集。可标注在方法或类上。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireResourceAccess {
    /** READ / WRITE，默认 READ */
    String permission() default "READ";
}
// @AI-End Ug3An 20260625 Claude
