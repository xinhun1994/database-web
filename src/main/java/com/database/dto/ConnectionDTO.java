package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

@Data
public class ConnectionDTO {
    private Long id;
    
    @NotBlank(message = "连接名称不能为空")
    private String name;
    
    @NotBlank(message = "数据库类型不能为空")
    private String databaseType;
    
    @NotBlank(message = "主机地址不能为空")
    private String host;
    
    @NotNull(message = "端口不能为空")
    private Integer port;
    
    private String database;
    
    private String username;
    
    private String password;
    
    private String schema;
    
    private Boolean autoCommit = true;
}

