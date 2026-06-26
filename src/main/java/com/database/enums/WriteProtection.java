package com.database.enums;

// @AI-Begin Wp3Qn 20260625 Claude
/**
 * 写保护模式：
 * NONE      - 不限制；
 * CONFIRM   - 写操作需二次确认；
 * READ_ONLY - 禁止任何写操作。
 */
public enum WriteProtection {
    NONE,
    CONFIRM,
    READ_ONLY;

    /**
     * 校验写保护取值是否合法，非法时抛出 IllegalArgumentException，空值默认 NONE。
     */
    public static WriteProtection fromName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return NONE;
        }
        for (WriteProtection wp : values()) {
            if (wp.name().equalsIgnoreCase(name.trim())) {
                return wp;
            }
        }
        throw new IllegalArgumentException("非法的写保护模式: " + name);
    }
}
// @AI-End Wp3Qn 20260625 Claude
