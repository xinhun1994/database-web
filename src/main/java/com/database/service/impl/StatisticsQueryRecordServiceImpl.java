package com.database.service.impl;

import com.database.common.PageResult;
import com.database.dto.StatisticsQueryRequest;
import com.database.dto.StatisticsQueryResult;
import com.database.model.StatisticsQueryRecord;
import com.database.repository.StatisticsQueryRecordRepository;
import com.database.service.StatisticsQueryRecordService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class StatisticsQueryRecordServiceImpl implements StatisticsQueryRecordService {
    
    private final StatisticsQueryRecordRepository repository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    @Override
    @Transactional
    public void saveRecord(StatisticsQueryRequest request,
                          List<StatisticsQueryResult> allResults,
                          Long executionTimeMs,
                          String status,
                          String errorMessage) {
        try {
            StatisticsQueryRecord record = new StatisticsQueryRecord();
            record.setSql(request.getSql());
            record.setExecutionStatus(status);
            record.setErrorMessage(errorMessage);
            record.setExecutionTimeMs(executionTimeMs);
            record.setPageSize(request.getPageSize());
            record.setMaxRows(request.getMaxRows());
            record.setUsername(getCurrentUsername());
            
            // 保存连接ID列表
            try {
                record.setConnectionIds(objectMapper.writeValueAsString(request.getConnectionIds()));
            } catch (Exception e) {
                log.error("序列化连接ID列表失败", e);
                record.setConnectionIds("[]");
            }
            
            // 收集连接名称和结果摘要
            List<String> connectionNames = new ArrayList<>();
            long totalRecords = 0;
            Map<String, Object> resultSummary = new HashMap<>();
            Map<String, Object> connectionStats = new HashMap<>();
            
            for (StatisticsQueryResult result : allResults) {
                connectionNames.add(result.getConnectionName());
                if (result.getRecords() != null) {
                    totalRecords += result.getRecords().size();
                }
                
                Map<String, Object> connStat = new HashMap<>();
                connStat.put("connectionId", result.getConnectionId());
                connStat.put("connectionName", result.getConnectionName());
                connStat.put("status", result.getStatus());
                connStat.put("total", result.getTotal() != null ? result.getTotal() : 0);
                connStat.put("recordsCount", result.getRecords() != null ? result.getRecords().size() : 0);
                connectionStats.put(String.valueOf(result.getConnectionId()), connStat);
            }
            
            record.setTotalRecords(totalRecords);
            
            // 保存连接名称列表
            try {
                record.setConnectionNames(objectMapper.writeValueAsString(connectionNames));
            } catch (Exception e) {
                log.error("序列化连接名称列表失败", e);
                record.setConnectionNames("[]");
            }
            
            // 保存结果摘要
            resultSummary.put("totalConnections", allResults.size());
            resultSummary.put("totalRecords", totalRecords);
            resultSummary.put("connections", connectionStats);
            
            try {
                record.setResultSummary(objectMapper.writeValueAsString(resultSummary));
            } catch (Exception e) {
                log.error("序列化结果摘要失败", e);
                record.setResultSummary("{}");
            }
            
            repository.save(record);
            log.info("保存统计查询执行记录成功: id={}, sql长度={}, 连接数={}", 
                record.getId(), request.getSql().length(), request.getConnectionIds().size());
        } catch (Exception e) {
            log.error("保存统计查询执行记录失败", e);
            // 不抛出异常，避免影响主流程
        }
    }
    
    @Override
    public PageResult<StatisticsQueryRecordDTO> findAll(Integer current, Integer size) {
        Pageable pageable = PageRequest.of(current - 1, size);
        Page<StatisticsQueryRecord> page = repository.findAllByOrderByCreateTimeDesc(pageable);
        
        List<StatisticsQueryRecordDTO> dtos = page.getContent().stream()
            .map(this::convertToDTO)
            .collect(Collectors.toList());
        
        return new PageResult<>(dtos, page.getTotalElements(), current, size);
    }
    
    @Override
    public PageResult<StatisticsQueryRecordDTO> search(String keyword, Integer current, Integer size) {
        Pageable pageable = PageRequest.of(current - 1, size);
        Page<StatisticsQueryRecord> page = repository.search(keyword, pageable);
        
        List<StatisticsQueryRecordDTO> dtos = page.getContent().stream()
            .map(this::convertToDTO)
            .collect(Collectors.toList());
        
        return new PageResult<>(dtos, page.getTotalElements(), current, size);
    }
    
    @Override
    public PageResult<StatisticsQueryRecordDTO> searchByStatus(String status, String keyword, Integer current, Integer size) {
        Pageable pageable = PageRequest.of(current - 1, size);
        Page<StatisticsQueryRecord> page = repository.searchByStatus(status, keyword, pageable);
        
        List<StatisticsQueryRecordDTO> dtos = page.getContent().stream()
            .map(this::convertToDTO)
            .collect(Collectors.toList());
        
        return new PageResult<>(dtos, page.getTotalElements(), current, size);
    }
    
    @Override
    public StatisticsQueryRecordDTO findById(Long id) {
        StatisticsQueryRecord record = repository.findById(id)
            .orElseThrow(() -> new RuntimeException("执行记录不存在: " + id));
        return convertToDTO(record);
    }
    
    @Override
    @Transactional
    public void deleteById(Long id) {
        repository.deleteById(id);
    }
    
    private StatisticsQueryRecordDTO convertToDTO(StatisticsQueryRecord record) {
        StatisticsQueryRecordDTO dto = new StatisticsQueryRecordDTO();
        dto.setId(record.getId());
        dto.setSql(record.getSql());
        dto.setExecutionStatus(record.getExecutionStatus());
        dto.setErrorMessage(record.getErrorMessage());
        dto.setTotalRecords(record.getTotalRecords());
        dto.setExecutionTimeMs(record.getExecutionTimeMs());
        dto.setPageSize(record.getPageSize());
        dto.setMaxRows(record.getMaxRows());
        dto.setUsername(record.getUsername());
        dto.setCreateTime(record.getCreateTime());
        
        // 解析连接ID列表
        try {
            List<Long> connectionIds = objectMapper.readValue(
                record.getConnectionIds(),
                new TypeReference<List<Long>>() {}
            );
            dto.setConnectionIds(connectionIds);
        } catch (Exception e) {
            log.warn("解析连接ID列表失败", e);
            dto.setConnectionIds(Collections.emptyList());
        }
        
        // 解析连接名称列表
        try {
            List<String> connectionNames = objectMapper.readValue(
                record.getConnectionNames(),
                new TypeReference<List<String>>() {}
            );
            dto.setConnectionNames(connectionNames);
        } catch (Exception e) {
            log.warn("解析连接名称列表失败", e);
            dto.setConnectionNames(Collections.emptyList());
        }
        
        // 解析结果摘要
        try {
            Map<String, Object> resultSummary = objectMapper.readValue(
                record.getResultSummary(),
                new TypeReference<Map<String, Object>>() {}
            );
            dto.setResultSummary(resultSummary);
        } catch (Exception e) {
            log.warn("解析结果摘要失败", e);
            dto.setResultSummary(Collections.emptyMap());
        }
        
        return dto;
    }
    
    private String getCurrentUsername() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.isAuthenticated()) {
                return authentication.getName();
            }
        } catch (Exception e) {
            log.warn("获取当前用户名失败", e);
        }
        return "system";
    }
}

