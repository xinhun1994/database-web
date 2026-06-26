package com.database.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记 AI 接口，用于治理切面（速率限制、请求日志）。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface AIEndpoint {
    /**
     * 请求类型，写入 AI 请求日志。
     */
    String value();
}
