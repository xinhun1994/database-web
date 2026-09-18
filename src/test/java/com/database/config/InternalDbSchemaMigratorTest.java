package com.database.config;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;

// @AI-Begin Mi8Rt 20260918 Claude
/**
 * {@link InternalDbSchemaMigrator} 单测。
 *
 * 用内存 H2 造出改造前那种"三列 NOT NULL"的 connection_config，验证迁移器能把它放宽为可空，
 * 并且重复执行不出错。达梦分支的 DDL 走真实实例验证，这里只覆盖 H2 分支与幂等性。
 */
class InternalDbSchemaMigratorTest {

    private DataSource dataSource;

    @BeforeEach
    void setUp() throws SQLException {
        JdbcDataSource h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:migrator-" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        h2.setUser("sa");
        h2.setPassword("");
        dataSource = h2;

        // 复刻改造前的表结构：三列均 NOT NULL，另有无关列做隔离参照
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE connection_config ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                    + "name VARCHAR(255) NOT NULL, "
                    + "database VARCHAR(255) NOT NULL, "
                    + "username VARCHAR(255) NOT NULL, "
                    + "password VARCHAR(255) NOT NULL)");
        }
    }

    @Test
    @DisplayName("把 connection_config 三列的 NOT NULL 放宽为可空，且不碰其他列")
    void relaxesNotNullOnTheThreeColumns() throws SQLException {
        new InternalDbSchemaMigrator(dataSource).run(null);

        assertEquals("YES", nullableOf("DATABASE"));
        assertEquals("YES", nullableOf("USERNAME"));
        assertEquals("YES", nullableOf("PASSWORD"));
        assertEquals("NO", nullableOf("NAME"));
    }

    @Test
    @DisplayName("已是可空时重复执行不报错，结果保持可空")
    void isIdempotent() throws SQLException {
        InternalDbSchemaMigrator migrator = new InternalDbSchemaMigrator(dataSource);

        migrator.run(null);
        migrator.run(null);

        assertEquals("YES", nullableOf("DATABASE"));
        assertEquals("YES", nullableOf("USERNAME"));
        assertEquals("YES", nullableOf("PASSWORD"));
    }

    @Test
    @DisplayName("放宽后可写入 NULL，Kafka/Redis 连接不再撞非空约束")
    void allowsNullAfterMigration() throws SQLException {
        new InternalDbSchemaMigrator(dataSource).run(null);

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO connection_config (name, database, username, password) "
                    + "VALUES ('kafka-null-creds', NULL, NULL, NULL)");
        }

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT COUNT(*) FROM connection_config WHERE database IS NULL AND username IS NULL")) {
            rs.next();
            assertEquals(1, rs.getInt(1));
        }
    }

    private String nullableOf(String column) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT is_nullable FROM information_schema.columns "
                             + "WHERE table_name = 'CONNECTION_CONFIG' AND column_name = '" + column + "'")) {
            rs.next();
            return rs.getString(1);
        }
    }
}
// @AI-End Mi8Rt 20260918 Claude
