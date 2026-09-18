package com.database.config;

import org.hibernate.dialect.DmOracleDialect;

// @AI-Begin Dd7Lm 20260918 Claude
/**
 * 本项目专用的达梦方言：跳过启动期的序列元数据枚举。
 *
 * <p>厂商 {@code DmDialect#getQuerySequencesString()} 写死了一段
 * {@code ... from all_sequences left join SYS.SYSOBJECTS ...} 的 SQL，
 * {@code ddl-auto=update/validate} 建 SessionFactory 时必跑。生产账号只有自身 schema 权限、
 * 查不了 {@code SYS.SYSOBJECTS}，会报 {@code No select privilege on object [SYS.SYSOBJECTS]}
 * 导致应用启动失败。
 *
 * <p>本项目 19 个实体主键全部为 {@code GenerationType.IDENTITY}，不使用数据库序列。
 * 返回 null 后，Hibernate 5.6 的 {@code SequenceInformationExtractorLegacyImpl} 会改走
 * NoOp 提取器（已核对字节码：SQL 为 null 时不发任何语句），对建表与增删改查零影响。
 */
public class DatabaseDmDialect extends DmOracleDialect {

    @Override
    public String getQuerySequencesString() {
        return null;
    }
}
// @AI-End Dd7Lm 20260918 Claude
