package com.database.dto;

import lombok.Data;
import java.util.List;

/**
 * 连接分组详情DTO（包含连接信息）
 */
@Data
public class ConnectionGroupDetailDTO {
    private Long id;
    private String name;
    private String description;
    private List<ConnectionInfo> connections;
    
    @Data
    public static class ConnectionInfo {
        private Long id;
        private String name;
        private String databaseType;
        private String host;
        private Integer port;
        private String database;
    }
}

