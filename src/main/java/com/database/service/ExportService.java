package com.database.service;

import com.database.dto.QueryDTO;

import javax.servlet.http.HttpServletResponse;
import java.util.List;

public interface ExportService {
    /**
     * 导出查询结果为SQL格式（INSERT语句）
     * @param dto 查询DTO
     * @param tableName 表名
     * @param primaryKeys 主键列表
     * @param response HTTP响应
     * @param exportScope 导出范围：CURRENT_PAGE（当前页）或 ALL（所有数据）
     * @param current 当前页（用于导出当前页）
     * @param size 每页大小（用于导出当前页）
     * @param batchSize 分片大小（用于导出所有数据时的分批处理）
     */
    void exportAsInsertSql(QueryDTO dto, String tableName, List<String> primaryKeys, 
                          HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize);
    
    /**
     * 导出查询结果为SQL格式（UPDATE语句）
     * @param dto 查询DTO
     * @param tableName 表名
     * @param primaryKeys 主键列表
     * @param response HTTP响应
     * @param exportScope 导出范围：CURRENT_PAGE（当前页）或 ALL（所有数据）
     * @param current 当前页（用于导出当前页）
     * @param size 每页大小（用于导出当前页）
     * @param batchSize 分片大小（用于导出所有数据时的分批处理）
     */
    void exportAsUpdateSql(QueryDTO dto, String tableName, List<String> primaryKeys, 
                           HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize);
    
    /**
     * 导出查询结果为Excel格式
     * @param dto 查询DTO
     * @param response HTTP响应
     * @param exportScope 导出范围：CURRENT_PAGE（当前页）或 ALL（所有数据）
     * @param current 当前页（用于导出当前页）
     * @param size 每页大小（用于导出当前页）
     * @param batchSize 分片大小（用于导出所有数据时的分批处理）
     */
    void exportAsExcel(QueryDTO dto, HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize);
    
    /**
     * 导出查询结果为JSON格式
     * @param dto 查询DTO
     * @param response HTTP响应
     * @param exportScope 导出范围：CURRENT_PAGE（当前页）或 ALL（所有数据）
     * @param current 当前页（用于导出当前页）
     * @param size 每页大小（用于导出当前页）
     * @param batchSize 分片大小（用于导出所有数据时的分批处理）
     */
    void exportAsJson(QueryDTO dto, HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize);
    
    /**
     * 导出统计查询结果为Excel格式（多数据源）
     * @param connectionIds 连接ID列表
     * @param sql SQL查询语句
     * @param response HTTP响应
     * @param pageSize 分页大小
     * @param maxRows 最大行数限制（可选）
     */
    void exportStatisticsQueryAsExcel(java.util.List<Long> connectionIds, String sql, 
                                     HttpServletResponse response, Integer pageSize, Integer maxRows);
    
    /**
     * 导出统计查询结果为INSERT SQL格式（多数据源）
     * @param connectionIds 连接ID列表
     * @param sql SQL查询语句
     * @param tableName 表名
     * @param response HTTP响应
     * @param pageSize 分页大小
     * @param maxRows 最大行数限制（可选）
     */
    void exportStatisticsQueryAsInsertSql(java.util.List<Long> connectionIds, String sql, String tableName,
                                         HttpServletResponse response, Integer pageSize, Integer maxRows);
}

