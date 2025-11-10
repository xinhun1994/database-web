package com.database.enums;

public enum UserRole {
    ADMIN("管理员", "所有权限"),
    EXECUTE("执行角色", "对象管理、SQL查询、执行记录权限（包括执行查询和执行更新）"),
    QUERY("查询角色", "对象管理、SQL查询（仅执行查询，无执行更新）、执行记录权限");
    
    private final String name;
    private final String description;
    
    UserRole(String name, String description) {
        this.name = name;
        this.description = description;
    }
    
    public String getName() {
        return name;
    }
    
    public String getDescription() {
        return description;
    }
    
    public static UserRole fromString(String role) {
        if (role == null) {
            return null;
        }
        for (UserRole r : UserRole.values()) {
            if (r.name().equalsIgnoreCase(role)) {
                return r;
            }
        }
        return null;
    }
}

