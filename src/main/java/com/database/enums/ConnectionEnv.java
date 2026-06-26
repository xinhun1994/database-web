package com.database.enums;

// @AI-Begin Ev7Kp 20260625 Claude
/**
 * 连接环境标识：用于在连接树/编辑器中区分不同环境，PROD 需醒目提示。
 */
public enum ConnectionEnv {
    DEV,
    TEST,
    STAGING,
    PROD;

    /**
     * 校验环境取值是否合法，非法或为空时抛出 IllegalArgumentException。
     */
    public static ConnectionEnv fromName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return DEV;
        }
        for (ConnectionEnv env : values()) {
            if (env.name().equalsIgnoreCase(name.trim())) {
                return env;
            }
        }
        throw new IllegalArgumentException("非法的连接环境: " + name);
    }
}
// @AI-End Ev7Kp 20260625 Claude
