package com.database.dto;

import lombok.Data;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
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

    // @AI-Begin Dt6Ev 20260625 Claude
    /** 环境：DEV/TEST/STAGING/PROD，默认 DEV */
    private String env = "DEV";

    /** 写保护模式：NONE/CONFIRM/READ_ONLY，默认 NONE */
    private String writeProtection = "NONE";
    // @AI-End Dt6Ev 20260625 Claude

    // @AI-Begin V7xPq 20260708 Claude
    /** Oracle连接方式：SID 或 SERVICE_NAME，默认 SID */
    private String connectType = "SID";
    // @AI-End V7xPq 20260708 Claude

    // @AI-Begin Ro3Lg 20261009 Claude Code
    /** Oracle 登录身份：DEFAULT(普通用户) / SYSDBA / SYSOPER，默认 DEFAULT，仅 Oracle 生效 */
    private String oracleLoginRole = "DEFAULT";
    // @AI-End Ro3Lg 20261009 Claude Code

    /**
     * 动态参数配置（Map格式）
     * 格式：{"param1": "value1", "param2": "value2"}
     */
    @JsonDeserialize(using = DynamicParamsDeserializer.class)
    private java.util.Map<String, String> dynamicParams;
}

