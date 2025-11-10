package com.database.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConnectionTestResult {
    private boolean success;
    private String message;
    
    public static ConnectionTestResult success() {
        return new ConnectionTestResult(true, "连接测试成功");
    }
    
    public static ConnectionTestResult error(String message) {
        return new ConnectionTestResult(false, message);
    }
}

