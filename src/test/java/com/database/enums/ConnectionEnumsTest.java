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
}
// @AI-End En4Tt 20260625 Claude
