package com.database.repository;

import com.database.model.KafkaConsumeHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// @AI-Begin Kc1Xm 20260918 Claude
// 移除 java.sql.Timestamp 导入：4 条聚合查询改为 JPQL 后，时间参数与派生查询统一用 LocalDateTime
// @AI-End Kc1Xm 20260918 Claude
import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface KafkaConsumeHistoryRepository extends JpaRepository<KafkaConsumeHistory, Long> {

    // @AI-Begin m2Q7r 20260512 @@Qoder
    Page<KafkaConsumeHistory> findByConnectionIdAndRecordedAtBetweenOrderByRecordedAtDesc(
        Long connectionId, LocalDateTime from, LocalDateTime to, Pageable pageable);

    Page<KafkaConsumeHistory> findByConnectionIdAndConsumerGroupIdAndRecordedAtBetweenOrderByRecordedAtDesc(
        Long connectionId, String consumerGroupId, LocalDateTime from, LocalDateTime to, Pageable pageable);

    // @AI-Begin Kc5Hs 20260918 Claude
    // 由 H2 专有的 FORMATDATETIME 原生查询改为可跨库的 JPQL：
    // 时间桶用 to_char 生成（H2 与达梦都支持）。SELECT、GROUP BY、ORDER BY 三处必须写成
    // 完全相同的 cast(...) 表达式：H2 会逐字比对 SELECT 与 GROUP BY，表达式不一致会报
    // "must be in the GROUP BY list"；而两库都不接受用 SELECT 别名排序。
    // cast(... as string) 是 Hibernate 5.6 对 function() 出现在 SELECT 子句时的类型推断要求，
    // 缺省会报 MethodNode 无类型；GROUP BY 处不能省，否则与 SELECT 表达式就不一致了。
    @Query("SELECT cast(function('to_char', h.recordedAt, 'YYYY-MM-DD HH24\":00:00\"') as string) AS bucket, "
        + "AVG(h.lag), SUM(h.consumedMessages), COUNT(h) "
        + "FROM KafkaConsumeHistory h "
        + "WHERE h.connectionId = :cid AND h.recordedAt >= :from AND h.recordedAt <= :to "
        + "GROUP BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD HH24\":00:00\"') as string) "
        + "ORDER BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD HH24\":00:00\"') as string)")
    List<Object[]> summarizeByHour(@Param("cid") Long connectionId,
                                    @Param("from") LocalDateTime from,
                                    @Param("to") LocalDateTime to);
    // @AI-End Kc5Hs 20260918 Claude

    // @AI-Begin Kc7Dt 20260918 Claude
    @Query("SELECT cast(function('to_char', h.recordedAt, 'YYYY-MM-DD') as string) AS bucket, "
        + "AVG(h.lag), SUM(h.consumedMessages), COUNT(h) "
        + "FROM KafkaConsumeHistory h "
        + "WHERE h.connectionId = :cid AND h.recordedAt >= :from AND h.recordedAt <= :to "
        + "GROUP BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD') as string) "
        + "ORDER BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD') as string)")
    List<Object[]> summarizeByDay(@Param("cid") Long connectionId,
                                   @Param("from") LocalDateTime from,
                                   @Param("to") LocalDateTime to);
    // @AI-End Kc7Dt 20260918 Claude

    // @AI-Begin Kc9Gp 20260918 Claude
    @Query("SELECT cast(function('to_char', h.recordedAt, 'YYYY-MM-DD HH24\":00:00\"') as string) AS bucket, "
        + "AVG(h.lag), SUM(h.consumedMessages), COUNT(h) "
        + "FROM KafkaConsumeHistory h "
        + "WHERE h.connectionId = :cid AND h.consumerGroupId = :gid AND h.recordedAt >= :from AND h.recordedAt <= :to "
        + "GROUP BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD HH24\":00:00\"') as string) "
        + "ORDER BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD HH24\":00:00\"') as string)")
    List<Object[]> summarizeByHourForGroup(@Param("cid") Long connectionId,
                                           @Param("gid") String groupId,
                                           @Param("from") LocalDateTime from,
                                           @Param("to") LocalDateTime to);
    // @AI-End Kc9Gp 20260918 Claude

    // @AI-Begin Kc2Bw 20260918 Claude
    @Query("SELECT cast(function('to_char', h.recordedAt, 'YYYY-MM-DD') as string) AS bucket, "
        + "AVG(h.lag), SUM(h.consumedMessages), COUNT(h) "
        + "FROM KafkaConsumeHistory h "
        + "WHERE h.connectionId = :cid AND h.consumerGroupId = :gid AND h.recordedAt >= :from AND h.recordedAt <= :to "
        + "GROUP BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD') as string) "
        + "ORDER BY cast(function('to_char', h.recordedAt, 'YYYY-MM-DD') as string)")
    List<Object[]> summarizeByDayForGroup(@Param("cid") Long connectionId,
                                          @Param("gid") String groupId,
                                          @Param("from") LocalDateTime from,
                                          @Param("to") LocalDateTime to);
    // @AI-End Kc2Bw 20260918 Claude
    // @AI-End m2Q7r 20260512 @@Qoder
}
