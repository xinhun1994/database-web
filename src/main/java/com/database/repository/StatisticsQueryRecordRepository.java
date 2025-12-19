package com.database.repository;

import com.database.model.StatisticsQueryRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StatisticsQueryRecordRepository extends JpaRepository<StatisticsQueryRecord, Long> {
    
    /**
     * 分页查询，按创建时间倒序
     */
    Page<StatisticsQueryRecord> findAllByOrderByCreateTimeDesc(Pageable pageable);
    
    /**
     * 根据用户名查询
     */
    Page<StatisticsQueryRecord> findByUsernameOrderByCreateTimeDesc(String username, Pageable pageable);
    
    /**
     * 搜索：根据SQL或错误信息搜索
     */
    @Query("SELECT r FROM StatisticsQueryRecord r WHERE " +
           "r.sql LIKE %:keyword% OR " +
           "r.errorMessage LIKE %:keyword% OR " +
           "r.connectionNames LIKE %:keyword% " +
           "ORDER BY r.createTime DESC")
    Page<StatisticsQueryRecord> search(@Param("keyword") String keyword, Pageable pageable);
    
    /**
     * 根据状态搜索
     */
    @Query("SELECT r FROM StatisticsQueryRecord r WHERE " +
           "(:status IS NULL OR r.executionStatus = :status) AND " +
           "(:keyword IS NULL OR r.sql LIKE %:keyword% OR r.errorMessage LIKE %:keyword% OR r.connectionNames LIKE %:keyword%) " +
           "ORDER BY r.createTime DESC")
    Page<StatisticsQueryRecord> searchByStatus(@Param("status") String status, 
                                               @Param("keyword") String keyword, 
                                               Pageable pageable);
}

