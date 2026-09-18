package com.database.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

// @AI-Begin Ig2Km 20260918 Claude
/**
 * 内部库（H2 / 达梦 DM8）启动期"可空性"迁移。
 *
 * <p>connection_config 的 database/username/password 原先声明为 NOT NULL，但 Kafka / Redis
 * 连接并不使用这三列；而达梦把空串 '' 视作 NULL，于是这两类连接在达梦上一保存就撞非空约束。
 * 实体已改为可空，但 Hibernate 的 ddl-auto=update 只会新增表/列/索引，不会放宽既有列的
 * NOT NULL（已在既有 H2 开发库上实测确认），因此既有部署需要这里补一次迁移。
 *
 * <p>两条 DDL 互不兼容，均已实测：
 * <ul>
 *   <li>达梦 DM DBMS：{@code ALTER TABLE t MODIFY col NULL}。标准写法
 *       {@code ALTER COLUMN col DROP NOT NULL} 在达梦报语法错。</li>
 *   <li>H2：{@code ALTER TABLE t ALTER COLUMN col SET NULL}，达梦那种 MODIFY 写法 H2 不认。</li>
 * </ul>
 *
 * <p>按列先查 is_nullable，已可空则跳过，因此可反复执行；迁移失败只告警不阻断启动，
 * 以免因为权限不足之类的问题让整个应用起不来。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
@Slf4j
public class InternalDbSchemaMigrator implements ApplicationRunner {

    private static final String TABLE_NAME = "connection_config";
    private static final List<String> NULLABLE_COLUMNS = List.of("database", "username", "password");
    private static final String DM_DDL = "ALTER TABLE connection_config MODIFY %s NULL";
    private static final String H2_DDL = "ALTER TABLE connection_config ALTER COLUMN %s SET NULL";

    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) {
        try (Connection connection = dataSource.getConnection()) {
            String ddlTemplate = resolveDdlTemplate(connection);
            if (ddlTemplate == null) {
                return;
            }
            for (String column : NULLABLE_COLUMNS) {
                relaxNotNull(connection, column, ddlTemplate);
            }
        } catch (SQLException e) {
            log.warn("内部库可空性迁移检查失败，Kafka/Redis 连接可能无法保存：{}", e.getMessage());
        }
    }

    /** 按数据库产品选择 DDL 模板；未预置的数据库返回 null，表示不处理。 */
    private String resolveDdlTemplate(Connection connection) throws SQLException {
        String product = connection.getMetaData().getDatabaseProductName();
        if (product == null) {
            return null;
        }
        if (product.startsWith("DM") || product.contains("达梦")) {
            return DM_DDL;
        }
        if (product.startsWith("H2")) {
            return H2_DDL;
        }
        log.debug("内部库 {} 未预置可空性迁移语句，跳过", product);
        return null;
    }

    private void relaxNotNull(Connection connection, String column, String ddlTemplate) {
        try {
            if (isNullable(connection, column)) {
                return;
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute(String.format(ddlTemplate, column));
            }
            log.info("内部库迁移：connection_config.{} 已放宽为可空", column);
        } catch (SQLException e) {
            log.warn("内部库迁移：放宽 connection_config.{} 可空性失败：{}", column, e.getMessage());
        }
    }

    /** 查不到该列（例如表尚未建出）时返回 true，交给建表逻辑处理。 */
    private boolean isNullable(Connection connection, String column) throws SQLException {
        try (ResultSet columnInfo = connection.getMetaData().getColumns(
                connection.getCatalog(), connection.getSchema(), TABLE_NAME.toUpperCase(), column.toUpperCase())) {
            if (columnInfo.next()) {
                return "YES".equalsIgnoreCase(columnInfo.getString("IS_NULLABLE"));
            }
        }
        return true;
    }
}
// @AI-End Ig2Km 20260918 Claude
