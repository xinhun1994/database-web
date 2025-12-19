package com.database.repository;

import com.database.model.QueryHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public interface QueryHistoryRepository extends JpaRepository<QueryHistory, Long> {
    
    Page<QueryHistory> findByConnectionIdOrderByCreateTimeDesc(Long connectionId, Pageable pageable);
    
    Page<QueryHistory> findByConnectionIdAndSqlTypeOrderByCreateTimeDesc(Long connectionId, String sqlType, Pageable pageable);
    
    Page<QueryHistory> findByConnectionIdAndExecutionStatusOrderByCreateTimeDesc(Long connectionId, String executionStatus, Pageable pageable);
    
    Page<QueryHistory> findByConnectionIdAndCreateTimeBetweenOrderByCreateTimeDesc(
        Long connectionId, LocalDateTime startTime, LocalDateTime endTime, Pageable pageable);
    
    Page<QueryHistory> findAllByOrderByCreateTimeDesc(Pageable pageable);
    
    void deleteByCreateTimeBefore(LocalDateTime time);
    
    long deleteByCreateTimeBetween(LocalDateTime startTime, LocalDateTime endTime);
    
    long deleteByCreateTimeGreaterThanEqual(LocalDateTime startTime);
    
    long deleteByCreateTimeLessThanEqual(LocalDateTime endTime);
    
    // 模糊搜索：在所有字段中搜索
    @Query("SELECT h FROM QueryHistory h WHERE " +
           "(:keyword IS NULL OR :keyword = '' OR " +
           "h.sql LIKE CONCAT('%', :keyword, '%') OR " +
           "h.connectionName LIKE CONCAT('%', :keyword, '%') OR " +
           "h.username LIKE CONCAT('%', :keyword, '%') OR " +
           "h.sqlType LIKE CONCAT('%', :keyword, '%') OR " +
           "h.executionStatus LIKE CONCAT('%', :keyword, '%') OR " +
           "h.errorMessage LIKE CONCAT('%', :keyword, '%')) " +
           "ORDER BY h.createTime DESC")
    Page<QueryHistory> searchByKeyword(@Param("keyword") String keyword, Pageable pageable);
    
    // 模糊搜索：在指定连接中搜索
    @Query("SELECT h FROM QueryHistory h WHERE " +
           "h.connectionId = :connectionId AND " +
           "(:keyword IS NULL OR :keyword = '' OR " +
           "h.sql LIKE CONCAT('%', :keyword, '%') OR " +
           "h.connectionName LIKE CONCAT('%', :keyword, '%') OR " +
           "h.username LIKE CONCAT('%', :keyword, '%') OR " +
           "h.sqlType LIKE CONCAT('%', :keyword, '%') OR " +
           "h.executionStatus LIKE CONCAT('%', :keyword, '%') OR " +
           "h.errorMessage LIKE CONCAT('%', :keyword, '%')) " +
           "ORDER BY h.createTime DESC")
    Page<QueryHistory> searchByConnectionIdAndKeyword(@Param("connectionId") Long connectionId, 
                                                       @Param("keyword") String keyword, 
                                                       Pageable pageable);
}

