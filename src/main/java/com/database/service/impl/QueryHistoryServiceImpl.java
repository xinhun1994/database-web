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
}

