package com.database.config;

import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.DmOracleDialect;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin Dt8Kq 20260918 Claude
/**
 * 达梦方言子类的回归测试。
 *
 * <p>背景：厂商 {@code DmDialect.getQuerySequencesString()} 写死了一段 join {@code SYS.SYSOBJECTS}
 * 的序列枚举 SQL，{@code ddl-auto=update} 启动时必跑；生产账号仅有自身 schema 权限、查不了
 * {@code SYS.SYSOBJECTS}，于是直接启动失败。本项目 19 个实体主键全部是 IDENTITY，从不用序列，
 * 故用子类让该 SQL 返回 null。
 *
 * <p>已用 Hibernate 5.6.15 字节码确认：序列提取器在 SQL 为 null 时改走
 * {@code SequenceInformationExtractorNoOpImpl}，一条 SQL 都不发，因此不做连接级验证，仅固定契约。
 */
class DatabaseDmDialectTest {

    @Test
    @DisplayName("构造不依赖数据库连接，且仍是达梦 Oracle 兼容方言")
    void instantiableOfflineAndExtendsVendorDialect() {
        DatabaseDmDialect dialect = assertDoesNotThrow(DatabaseDmDialect::new);
        assertTrue(dialect instanceof DmOracleDialect);
        assertTrue(dialect instanceof Dialect);
    }

    @Test
    @DisplayName("序列枚举 SQL 返回 null：Hibernate 启动期不再查 SYS.SYSOBJECTS")
    void skipsSequenceMetadataQuery() {
        DatabaseDmDialect dialect = new DatabaseDmDialect();
        assertNull(dialect.getQuerySequencesString(),
                "必须返回 null，否则 update/validate 启动时会查 SYS.SYSOBJECTS，最小权限账号起不来");
    }
}
// @AI-End Dt8Kq 20260918 Claude
