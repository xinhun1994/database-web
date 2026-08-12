package com.database.enums;

public enum DatabaseType {
    ORACLE("oracle", "oracle.jdbc.driver.OracleDriver"),
    MYSQL("mysql", "com.mysql.cj.jdbc.Driver"),
    DM("dm", "dm.jdbc.driver.DmDriver"),
    GAUSSDB("gaussdb", "com.huawei.gaussdb.jdbc.Driver"),
    // @AI-Begin Pg2Dm 20260717 Claude
    POSTGRESQL("postgresql", "org.postgresql.Driver"),
    // @AI-End Pg2Dm 20260717 Claude
    REDIS("redis", null),
    KAFKA("kafka", null);

    private final String code;
    private final String driverClass;

    DatabaseType(String code, String driverClass) {
        this.code = code;
        this.driverClass = driverClass;
    }

    public String getCode() {
        return code;
    }

    public String getDriverClass() {
        return driverClass;
    }

    public static DatabaseType fromCode(String code) {
        if (code == null) {
            throw new IllegalArgumentException("Database type code cannot be null");
        }
        for (DatabaseType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown database type: " + code);
    }
}

