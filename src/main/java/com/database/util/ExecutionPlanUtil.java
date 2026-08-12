package com.database.util;

import com.database.enums.DatabaseType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * 执行计划工具类
 */
@Component
@Slf4j
public class ExecutionPlanUtil {
    
    /**
     * 获取SQL执行计划
     */
    public String getExecutionPlan(Connection conn, DatabaseType dbType, String sql) {
        try {
            switch (dbType) {
                case MYSQL:
                    return getMySQLExecutionPlan(conn, sql);
                case ORACLE:
                    return getOracleExecutionPlan(conn, sql);
                case DM:
                    return getDMExecutionPlan(conn, sql);
                // @AI-Begin PgEp2 20260721 Claude
                case GAUSSDB:
                case POSTGRESQL:
                    return getPostgresExecutionPlan(conn, sql);
                // @AI-End PgEp2 20260721 Claude
                default:
                    return "不支持的数据库类型: " + dbType.getCode();
            }
        } catch (Exception e) {
            log.error("获取执行计划失败", e);
            return "获取执行计划失败: " + e.getMessage();
        }
    }
    
    /**
     * 获取MySQL执行计划
     */
    private String getMySQLExecutionPlan(Connection conn, String sql) throws Exception {
        StringBuilder plan = new StringBuilder();
        String explainSql = "EXPLAIN " + sql;
        
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(explainSql)) {
            
            // 获取列名
            int columnCount = rs.getMetaData().getColumnCount();
            List<String> columns = new ArrayList<>();
            for (int i = 1; i <= columnCount; i++) {
                columns.add(rs.getMetaData().getColumnName(i));
            }
            
            // 构建表头
            plan.append(String.join(" | ", columns)).append("\n");
            plan.append(repeat("-", 80)).append("\n");
            
            // 读取数据
            while (rs.next()) {
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= columnCount; i++) {
                    Object value = rs.getObject(i);
                    row.add(value != null ? value.toString() : "NULL");
                }
                plan.append(String.join(" | ", row)).append("\n");
            }
        }
        
        return plan.toString();
    }
    
    /**
     * 获取Oracle执行计划
     */
    private String getOracleExecutionPlan(Connection conn, String sql) throws Exception {
        StringBuilder plan = new StringBuilder();
        
        // Oracle需要先执行EXPLAIN PLAN
        try (Statement stmt = conn.createStatement()) {
            // 清理之前的执行计划
            stmt.execute("DELETE FROM PLAN_TABLE");
            
            // 生成执行计划
            String explainSql = "EXPLAIN PLAN FOR " + sql;
            stmt.execute(explainSql);
            
            // 查询执行计划
            String queryPlan = "SELECT LPAD(' ', 2*(LEVEL-1)) || OPERATION || ' ' || OPTIONS || ' ' || OBJECT_NAME AS \"Execution Plan\" " +
                              "FROM PLAN_TABLE " +
                              "START WITH ID = 0 " +
                              "CONNECT BY PRIOR ID = PARENT_ID " +
                              "ORDER BY ID";
            
            try (ResultSet rs = stmt.executeQuery(queryPlan)) {
                plan.append("Execution Plan\n");
                plan.append(repeat("-", 80)).append("\n");
                while (rs.next()) {
                    plan.append(rs.getString(1)).append("\n");
                }
            }
        }
        
        return plan.toString();
    }
    
    /**
     * 获取达梦数据库执行计划
     */
    private String getDMExecutionPlan(Connection conn, String sql) throws Exception {
        StringBuilder plan = new StringBuilder();
        String explainSql = "EXPLAIN " + sql;
        
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(explainSql)) {
            
            // 获取列名
            int columnCount = rs.getMetaData().getColumnCount();
            List<String> columns = new ArrayList<>();
            for (int i = 1; i <= columnCount; i++) {
                columns.add(rs.getMetaData().getColumnName(i));
            }
            
            // 构建表头
            plan.append(String.join(" | ", columns)).append("\n");
            plan.append(repeat("-", 80)).append("\n");
            
            // 读取数据
            while (rs.next()) {
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= columnCount; i++) {
                    Object value = rs.getObject(i);
                    row.add(value != null ? value.toString() : "NULL");
                }
                plan.append(String.join(" | ", row)).append("\n");
            }
        }
        
        return plan.toString();
    }

    // @AI-Begin PgEp1 20260721 Claude
    /**
     * 获取 PostgreSQL/GaussDB 执行计划。
     * EXPLAIN <sql> 返回单列 "QUERY PLAN"，每行一条计划文本，逐行拼接为纯文本计划。
     */
    private String getPostgresExecutionPlan(Connection conn, String sql) throws Exception {
        StringBuilder plan = new StringBuilder();
        String explainSql = "EXPLAIN " + sql;
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(explainSql)) {
            while (rs.next()) {
                String line = rs.getString(1);
                if (line != null) {
                    plan.append(line).append("\n");
                }
            }
        }
        return plan.toString();
    }
    // @AI-End PgEp1 20260721 Claude

    /**
     * 重复字符串（兼容Java 8）
     */
    private String repeat(String str, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append(str);
        }
        return sb.toString();
    }
}

