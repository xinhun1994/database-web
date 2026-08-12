package com.database.enums;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// @AI-Begin En4Tt 20260625 Claude
/**
 * {@link ConnectionEnv} / {@link WriteProtection} 取值校验单测。
 */
class ConnectionEnumsTest {

    @Test
    void connectionEnvDefaultsToDevOnBlank() {
        assertEquals(ConnectionEnv.DEV, ConnectionEnv.fromName(null));
        assertEquals(ConnectionEnv.DEV, ConnectionEnv.fromName("  "));
    }

    @Test
    void connectionEnvParsesIgnoreCase() {
        assertEquals(ConnectionEnv.PROD, ConnectionEnv.fromName("prod"));
        assertEquals(ConnectionEnv.STAGING, ConnectionEnv.fromName("STAGING"));
    }

    @Test
    void connectionEnvRejectsIllegal() {
        assertThrows(IllegalArgumentException.class, () -> ConnectionEnv.fromName("PRODUCTION"));
    }

    @Test
    void writeProtectionDefaultsToNoneOnBlank() {
        assertEquals(WriteProtection.NONE, WriteProtection.fromName(null));
    }

    @Test
    void writeProtectionParsesIgnoreCase() {
        assertEquals(WriteProtection.READ_ONLY, WriteProtection.fromName("read_only"));
        assertEquals(WriteProtection.CONFIRM, WriteProtection.fromName("Confirm"));
    }

    @Test
    void writeProtectionRejectsIllegal() {
        assertThrows(IllegalArgumentException.class, () -> WriteProtection.fromName("LOCKED"));
    }

    // @AI-Begin Pg1Ty 20260717 Claude
    /**
     * PostgreSQL 数据库类型取值校验：fromCode 应正确解析，且驱动类为 PostgreSQL 官方驱动。
     */
    @Test
    void databaseTypeParsesPostgreSql() {
        assertEquals(DatabaseType.POSTGRESQL, DatabaseType.fromCode("postgresql"));
        assertEquals("postgresql", DatabaseType.POSTGRESQL.getCode());
        assertEquals("org.postgresql.Driver", DatabaseType.POSTGRESQL.getDriverClass());
    }

    @Test
    void databaseTypeRejectsUnknownCode() {
        assertThrows(IllegalArgumentException.class, () -> DatabaseType.fromCode("postgres"));
    }
    // @AI-End Pg1Ty 20260717 Claude
}
// @AI-End En4Tt 20260625 Claude
