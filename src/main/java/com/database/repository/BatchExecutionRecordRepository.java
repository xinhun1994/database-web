package com.database.repository;

import com.database.model.BatchExecutionRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface BatchExecutionRecordRepository extends JpaRepository<BatchExecutionRecord, Long> {
    /**
     * 根据任务ID查找
     */
    Optional<BatchExecutionRecord> findByTaskId(String taskId);
    
    /**
     * 根据状态查找
     */
    List<BatchExecutionRecord> findByStatusOrderByCreateTimeDesc(String status);
    
    /**
     * 分页查询，按创建时间倒序
     */
    Page<BatchExecutionRecord> findAllByOrderByCreateTimeDesc(Pageable pageable);
    
    /**
     * 搜索：根据任务ID或错误信息搜索
     */
    @Query("SELECT r FROM BatchExecutionRecord r WHERE " +
           "r.taskId LIKE %:keyword% OR " +
           // @AI-Begin K8mN2 20260706 Claude
           "r.fileName LIKE %:keyword% OR " +
           // @AI-End K8mN2 20260706 Claude
           "r.errorMessage LIKE %:keyword% " +
           "ORDER BY r.createTime DESC")
    Page<BatchExecutionRecord> search(@Param("keyword") String keyword, Pageable pageable);
    
    /**
     * 根据状态搜索
     */
    @Query("SELECT r FROM BatchExecutionRecord r WHERE " +
           "(:status IS NULL OR r.status = :status) AND " +
           // @AI-Begin M3pT5 20260706 Claude
           "(:keyword IS NULL OR r.taskId LIKE %:keyword% OR r.fileName LIKE %:keyword% OR r.errorMessage LIKE %:keyword%) " +
           // @AI-End M3pT5 20260706 Claude
           "ORDER BY r.createTime DESC")
    Page<BatchExecutionRecord> searchByStatus(@Param("status") String status,
                                               @Param("keyword") String keyword,
                                               Pageable pageable);

    // @AI-Begin R5tYw 20260707 Claude
    /**
     * 综合搜索：状态 + 关键字 + 日期范围
     * 所有参数均可为 null，为 null 时不参与过滤
     */
    @Query("SELECT r FROM BatchExecutionRecord r WHERE " +
           "(:status IS NULL OR r.status = :status) AND " +
           "(:keyword IS NULL OR r.taskId LIKE %:keyword% OR r.fileName LIKE %:keyword% OR r.errorMessage LIKE %:keyword%) AND " +
           "(:startDate IS NULL OR r.createTime >= :startDate) AND " +
           "(:endDate IS NULL OR r.createTime <= :endDate) " +
           "ORDER BY r.createTime DESC")
    Page<BatchExecutionRecord> searchWithFilters(@Param("status") String status,
                                                  @Param("keyword") String keyword,
                                                  @Param("startDate") LocalDateTime startDate,
                                                  @Param("endDate") LocalDateTime endDate,
                                                  Pageable pageable);
    // @AI-End R5tYw 20260707 Claude
}

