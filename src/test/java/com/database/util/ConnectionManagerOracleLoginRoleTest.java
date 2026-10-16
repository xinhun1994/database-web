package com.database.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// @AI-Begin Cy5Wf 20261009 Claude Code
/**
 * Oracle 登录身份（DEFAULT/SYSDBA/SYSOPER）到 JDBC 属性 internal_logon 的映射。
 *
 * 以 sys as sysdba 连接时，身份必须由连接属性 internal_logon 表达：用户名里写
 * "sys as sysdba" 会被驱动当成整串用户名（ORA-01017），而普通连接误设该属性又会
 * 改变登录语义。因此只允许 SYSDBA/SYSOPER 显式映射，其余一律不设置。
 */
class ConnectionManagerOracleLoginRoleTest {

    @Test
    @DisplayName("SYSDBA 映射为 internal_logon=sysdba")
    void sysdbaMapsToInternalLogon() {
        Properties props = new Properties();
        ConnectionManager.applyOracleLoginRole(props, "SYSDBA");
        assertEquals("sysdba", props.getProperty("internal_logon"));
    }

    @Test
    @DisplayName("SYSOPER 映射为 internal_logon=sysoper")
    void sysoperMapsToInternalLogon() {
        Properties props = new Properties();
        ConnectionManager.applyOracleLoginRole(props, "SYSOPER");
        assertEquals("sysoper", props.getProperty("internal_logon"));
    }

    @Test
    @DisplayName("大小写与首尾空格不敏感")
    void ignoresCaseAndWhitespace() {
        Properties props = new Properties();
        ConnectionManager.applyOracleLoginRole(props, " sysdba ");
        assertEquals("sysdba", props.getProperty("internal_logon"));
    }

    @Test
    @DisplayName("DEFAULT 不设置 internal_logon（普通登录）")
    void defaultDoesNotSetInternalLogon() {
        Properties props = new Properties();
        ConnectionManager.applyOracleLoginRole(props, "DEFAULT");
        assertNull(props.getProperty("internal_logon"));
    }

    @Test
    @DisplayName("null 与非法值都不设置 internal_logon")
    void nullAndUnknownDoNotSetInternalLogon() {
        Properties props = new Properties();
        ConnectionManager.applyOracleLoginRole(props, null);
        ConnectionManager.applyOracleLoginRole(props, "NORMAL");
        assertNull(props.getProperty("internal_logon"));
    }
}
// @AI-End Cy5Wf 20261009 Claude Code
