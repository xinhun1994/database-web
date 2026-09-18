package com.database.repository;

import com.database.model.ConnectionConfig;
import com.database.model.KafkaConsumeHistory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

// @AI-Begin Ib4Td 20260918 Claude
/**
 * 内部库双模式（内嵌 H2 / 外部达梦 DM8）可移植性测试。
 *
 * 守护本轮为支持达梦而做的两处改造，防止被回退：
 * <ol>
 *   <li>{@link KafkaConsumeHistoryRepository} 的 4 条聚合查询已由 H2 专有的
 *       FORMATDATETIME 原生 SQL 改为跨库 JPQL（to_char 分桶）；达梦上原写法
 *       会直接抛 could not prepare statement。</li>
 *   <li>connection_config 的 database/username/password 允许为空：Kafka/Redis
 *       连接不使用这三列，而达梦把空串视为 NULL，维持 NOT NULL 会撞非空约束。</li>
 * </ol>
 *
 * 这里用 @DataJpaTest 的嵌入式内存 H2，不会碰到 data/database.mv.db 开发库。
 * 本测试只覆盖 H2 一侧；达梦一侧需真实实例运行期验证。
 */
@DataJpaTest
class InternalStoragePortabilityTest {

    private static final long CONNECTION_ID = 7L;
    private static final String GROUP = "group-a";
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 9, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 9, 30, 0, 0);

    @Autowired
    private KafkaConsumeHistoryRepository consumeHistoryRepository;

    @Autowired
    private ConnectionConfigRepository connectionConfigRepository;

    @Test
    @DisplayName("小时桶聚合按一小时归并，并给出正确的平均 lag / 消费总量 / 采样条数")
    void summarizeByHourBucketsWithinOneHour() {
        saveHistory(GROUP, LocalDateTime.of(2026, 9, 15, 10, 5), 10L, 100);
        saveHistory(GROUP, LocalDateTime.of(2026, 9, 15, 10, 35), 30L, 200);
        saveHistory(GROUP, LocalDateTime.of(2026, 9, 16, 11, 10), 20L, 300);

        List<Object[]> rows = consumeHistoryRepository.summarizeByHour(CONNECTION_ID, FROM, TO);

        assertEquals(2, rows.size());
        assertEquals("2026-09-15 10:00:00", String.valueOf(rows.get(0)[0]));
        assertEquals(20d, ((Number) rows.get(0)[1]).doubleValue());
        assertEquals(300L, ((Number) rows.get(0)[2]).longValue());
        assertEquals(2L, ((Number) rows.get(0)[3]).longValue());
        assertEquals("2026-09-16 11:00:00", String.valueOf(rows.get(1)[0]));
        assertEquals(20d, ((Number) rows.get(1)[1]).doubleValue());
    }

    @Test
    @DisplayName("天桶聚合按自然日归并")
    void summarizeByDayBucketsWithinOneDay() {
        saveHistory(GROUP, LocalDateTime.of(2026, 9, 15, 10, 5), 10L, 100);
        saveHistory(GROUP, LocalDateTime.of(2026, 9, 15, 23, 55), 30L, 200);
        saveHistory(GROUP, LocalDateTime.of(2026, 9, 16, 11, 10), 20L, 300);

        List<Object[]> rows = consumeHistoryRepository.summarizeByDay(CONNECTION_ID, FROM, TO);

        assertEquals(2, rows.size());
        assertEquals("2026-09-15", String.valueOf(rows.get(0)[0]));
        assertEquals(20d, ((Number) rows.get(0)[1]).doubleValue());
        assertEquals(300L, ((Number) rows.get(0)[2]).longValue());
        assertEquals(2L, ((Number) rows.get(0)[3]).longValue());
        assertEquals("2026-09-16", String.valueOf(rows.get(1)[0]));
    }

    @Test
    @DisplayName("按消费组过滤的小时桶/天桶聚合只统计该组")
    void summarizeForGroupFiltersByConsumerGroup() {
        saveHistory(GROUP, LocalDateTime.of(2026, 9, 15, 10, 5), 10L, 100);
        saveHistory("group-b", LocalDateTime.of(2026, 9, 15, 10, 6), 999L, 999);

        List<Object[]> hourRows = consumeHistoryRepository.summarizeByHourForGroup(CONNECTION_ID, GROUP, FROM, TO);
        assertEquals(1, hourRows.size());
        assertEquals("2026-09-15 10:00:00", String.valueOf(hourRows.get(0)[0]));
        assertEquals(10d, ((Number) hourRows.get(0)[1]).doubleValue());

        List<Object[]> dayRows = consumeHistoryRepository.summarizeByDayForGroup(CONNECTION_ID, GROUP, FROM, TO);
        assertEquals(1, dayRows.size());
        assertEquals("2026-09-15", String.valueOf(dayRows.get(0)[0]));
        assertEquals(100L, ((Number) dayRows.get(0)[2]).longValue());
    }

    @Test
    @DisplayName("聚合查询落在时间区间外的历史不参与统计")
    void summarizeExcludesRowsOutsideRange() {
        saveHistory(GROUP, LocalDateTime.of(2026, 8, 15, 10, 5), 10L, 100);
        saveHistory(GROUP, LocalDateTime.of(2026, 10, 15, 10, 5), 10L, 100);

        List<Object[]> rows = consumeHistoryRepository.summarizeByHour(CONNECTION_ID, FROM, TO);

        assertEquals(0, rows.size());
    }

    @Test
    @DisplayName("Kafka/Redis 连接的 database/username/password 为空时仍能落库")
    void connectionWithoutDatabaseAndCredentialsPersists() {
        ConnectionConfig kafka = new ConnectionConfig();
        kafka.setName("kafka-without-credentials");
        kafka.setDatabaseType("kafka");
        kafka.setHost("127.0.0.1");
        kafka.setPort(9092);
        kafka.setDatabase(null);
        kafka.setUsername(null);
        kafka.setPassword(null);

        ConnectionConfig saved = connectionConfigRepository.saveAndFlush(kafka);

        assertNotNull(saved.getId());
        ConnectionConfig reloaded = connectionConfigRepository.findById(saved.getId()).orElseThrow();
        assertNull(reloaded.getDatabase());
        assertNull(reloaded.getUsername());
        assertNull(reloaded.getPassword());
    }

    @Test
    @DisplayName("JDBC 连接的 database/username/password 仍按原样保存")
    void connectionWithDatabaseAndCredentialsPersistsAsIs() {
        ConnectionConfig mysql = new ConnectionConfig();
        mysql.setName("mysql-with-credentials");
        mysql.setDatabaseType("mysql");
        mysql.setHost("127.0.0.1");
        mysql.setPort(3306);
        mysql.setDatabase("demo");
        mysql.setUsername("root");
        mysql.setPassword("secret");

        ConnectionConfig reloaded = connectionConfigRepository.findById(
            connectionConfigRepository.saveAndFlush(mysql).getId()).orElseThrow();

        assertEquals("demo", reloaded.getDatabase());
        assertEquals("root", reloaded.getUsername());
        assertEquals("secret", reloaded.getPassword());
    }

    private void saveHistory(String groupId, LocalDateTime recordedAt, Long lag, Integer consumedMessages) {
        KafkaConsumeHistory history = new KafkaConsumeHistory();
        history.setConnectionId(CONNECTION_ID);
        history.setConsumerGroupId(groupId);
        history.setTopic("topic-x");
        history.setPartitionNum(0);
        history.setLag(lag);
        history.setConsumedMessages(consumedMessages);
        history.setRecordedAt(recordedAt);
        consumeHistoryRepository.save(history);
    }
}
// @AI-End Ib4Td 20260918 Claude
