package com.database.service.impl;

import com.database.common.PageResult;
import com.database.model.QueryHistory;
import com.database.repository.QueryHistoryRepository;
import com.database.service.QueryHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class QueryHistoryServiceImpl implements QueryHistoryService {
    
    private final QueryHistoryRepository repository;
    
    @Override
    public QueryHistory save(QueryHistory history) {
        return repository.save(history);
    }
    
    @Override
    public PageResult<QueryHistory> findByConnectionId(Long connectionId, Integer current, Integer size) {
        Pageable pageable = PageRequest.of(current - 1, size);
        Page<QueryHistory> page = repository.findByConnectionIdOrderByCreateTimeDesc(connectionId, pageable);
        return new PageResult<>(page.getContent(), page.getTotalElements(), current, size);
    }
    
    @Override
    public PageResult<QueryHistory> findAll(Integer current, Integer size) {
        Pageable pageable = PageRequest.of(current - 1, size);
        Page<QueryHistory> page = repository.findAllByOrderByCreateTimeDesc(pageable);
        return new PageResult<>(page.getContent(), page.getTotalElements(), current, size);
    }
    
    @Override
    public PageResult<QueryHistory> search(String keyword, Long connectionId, Integer current, Integer size) {
        Pageable pageable = PageRequest.of(current - 1, size);
        Page<QueryHistory> page;
        
        if (connectionId != null) {
            // 在指定连接中搜索
            page = repository.searchByConnectionIdAndKeyword(connectionId, keyword, pageable);
        } else {
            // 在所有记录中搜索
            page = repository.searchByKeyword(keyword, pageable);
        }
        
        return new PageResult<>(page.getContent(), page.getTotalElements(), current, size);
    }
    
    @Override
    public QueryHistory findById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("查询记录不存在"));
    }
    
    @Override
    public void deleteById(Long id) {
        repository.deleteById(id);
    }
    
    @Override
    public void deleteOldRecords(int daysToKeep) {
        LocalDateTime cutoffTime = LocalDateTime.now().minusDays(daysToKeep);
        repository.deleteByCreateTimeBefore(cutoffTime);
    }
    
    @Override
    @Transactional
    public int clearHistory(LocalDateTime startTime, LocalDateTime endTime, Boolean deleteAll) {
        if (Boolean.TRUE.equals(deleteAll)) {
            long total = repository.count();
            if (total == 0) {
                return 0;
            }
            repository.deleteAllInBatch();
            return Math.toIntExact(total);
        }
        
        if (startTime == null && endTime == null) {
            throw new IllegalArgumentException("请提供执行时间范围或选择全部清除");
        }
        
        if (startTime != null && endTime != null && endTime.isBefore(startTime)) {
            throw new IllegalArgumentException("结束时间不能早于开始时间");
        }
        
        long deleted;
        if (startTime != null && endTime != null) {
            deleted = repository.deleteByCreateTimeBetween(startTime, endTime);
        } else if (startTime != null) {
            deleted = repository.deleteByCreateTimeGreaterThanEqual(startTime);
        } else {
            deleted = repository.deleteByCreateTimeLessThanEqual(endTime);
        }
        
        return Math.toIntExact(deleted);
    }
}

