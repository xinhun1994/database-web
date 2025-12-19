package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.service.StatisticsQueryRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/statistics-query/records")
@RequiredArgsConstructor
@Slf4j
public class StatisticsQueryRecordController {
    
    private final StatisticsQueryRecordService recordService;
    
    /**
     * 分页查询执行记录
     */
    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<PageResult<StatisticsQueryRecordService.StatisticsQueryRecordDTO>> findAll(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") Integer current,
            @RequestParam(defaultValue = "20") Integer size) {
        try {
            PageResult<StatisticsQueryRecordService.StatisticsQueryRecordDTO> result;
            if (status != null && !status.isEmpty()) {
                result = recordService.searchByStatus(status, keyword, current, size);
            } else if (keyword != null && !keyword.trim().isEmpty()) {
                result = recordService.search(keyword.trim(), current, size);
            } else {
                result = recordService.findAll(current, size);
            }
            return Result.success(result);
        } catch (Exception e) {
            log.error("查询执行记录失败", e);
            return Result.error("查询执行记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 根据ID查询执行记录详情
     */
    @GetMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<StatisticsQueryRecordService.StatisticsQueryRecordDTO> findById(@PathVariable Long id) {
        try {
            StatisticsQueryRecordService.StatisticsQueryRecordDTO record = recordService.findById(id);
            return Result.success(record);
        } catch (Exception e) {
            log.error("获取执行记录失败", e);
            return Result.error("获取执行记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 删除执行记录
     */
    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> deleteById(@PathVariable Long id) {
        try {
            recordService.deleteById(id);
            return Result.success(null);
        } catch (Exception e) {
            log.error("删除执行记录失败", e);
            return Result.error("删除执行记录失败: " + e.getMessage());
        }
    }
}

