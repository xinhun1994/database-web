package com.database.repository;

import com.database.model.KafkaConsumeHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface KafkaConsumeHistoryRepository extends JpaRepository<KafkaConsumeHistory, Long> {

    // @AI-Begin m2Q7r 20260512 @@Qoder
    Page<KafkaConsumeHistory> findByConnectionIdAndRecordedAtBetweenOrderByRecordedAtDesc(
        Long connectionId, LocalDateTime from, LocalDateTime to, Pageable pageable);

    Page<KafkaConsumeHistory> findByConnectionIdAndConsumerGroupIdAndRecordedAtBetweenOrderByRecordedAtDesc(
        Long connectionId, String consumerGroupId, LocalDateTime from, LocalDateTime to, Pageable pageable);

    @Query(value = "SELECT FORMATDATETIME(recorded_at, 'yyyy-MM-dd HH:00:00') AS bucket, AVG(lag), SUM(consumed_messages), COUNT(*) "
        + "FROM kafka_consume_history WHERE connection_id = :cid AND recorded_at >= :from AND recorded_at <= :to "
        + "GROUP BY FORMATDATETIME(recorded_at, 'yyyy-MM-dd HH:00:00') ORDER BY bucket",
        nativeQuery = true)
    List<Object[]> summarizeByHour(@Param("cid") Long connectionId,
                                    @Param("from") Timestamp from,
                                    @Param("to") Timestamp to);

    @Query(value = "SELECT FORMATDATETIME(recorded_at, 'yyyy-MM-dd') AS bucket, AVG(lag), SUM(consumed_messages), COUNT(*) "
        + "FROM kafka_consume_history WHERE connection_id = :cid AND recorded_at >= :from AND recorded_at <= :to "
        + "GROUP BY FORMATDATETIME(recorded_at, 'yyyy-MM-dd') ORDER BY bucket",
        nativeQuery = true)
    List<Object[]> summarizeByDay(@Param("cid") Long connectionId,
                                   @Param("from") Timestamp from,
                                   @Param("to") Timestamp to);

    @Query(value = "SELECT FORMATDATETIME(recorded_at, 'yyyy-MM-dd HH:00:00') AS bucket, AVG(lag), SUM(consumed_messages), COUNT(*) "
        + "FROM kafka_consume_history WHERE connection_id = :cid AND consumer_group_id = :gid AND recorded_at >= :from AND recorded_at <= :to "
        + "GROUP BY FORMATDATETIME(recorded_at, 'yyyy-MM-dd HH:00:00') ORDER BY bucket",
        nativeQuery = true)
    List<Object[]> summarizeByHourForGroup(@Param("cid") Long connectionId,
                                           @Param("gid") String groupId,
                                           @Param("from") Timestamp from,
                                           @Param("to") Timestamp to);

    @Query(value = "SELECT FORMATDATETIME(recorded_at, 'yyyy-MM-dd') AS bucket, AVG(lag), SUM(consumed_messages), COUNT(*) "
        + "FROM kafka_consume_history WHERE connection_id = :cid AND consumer_group_id = :gid AND recorded_at >= :from AND recorded_at <= :to "
        + "GROUP BY FORMATDATETIME(recorded_at, 'yyyy-MM-dd') ORDER BY bucket",
        nativeQuery = true)
    List<Object[]> summarizeByDayForGroup(@Param("cid") Long connectionId,
                                          @Param("gid") String groupId,
                                          @Param("from") Timestamp from,
                                          @Param("to") Timestamp to);
    // @AI-End m2Q7r 20260512 @@Qoder
}
