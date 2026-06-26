package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Db2Md 20260625 Claude
/**
 * 看板卡片：将一条查询保存为可定时刷新的图表。
 */
@Entity
@Table(name = "dashboard_card", indexes = {
        @Index(name = "idx_card_dashboard", columnList = "dashboard_id")
})
@Data
public class DashboardCard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dashboard_id", nullable = false)
    private Long dashboardId;

    @Column(nullable = false, length = 128)
    private String title;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(columnDefinition = "TEXT")
    private String sql;

    /** 图表类型：bar/line/pie/area */
    @Column(name = "chart_type", length = 16)
    private String chartType;

    /** 字段映射（JSON，如 {"x":"month","y":"amount"}） */
    @Column(name = "field_mapping", columnDefinition = "TEXT")
    private String fieldMapping;

    /** 刷新间隔（秒），供前端轮询；<=0 表示不自动刷新 */
    @Column(name = "refresh_interval_sec")
    private Integer refreshIntervalSec;

    /** 排序序号 */
    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @Column(name = "update_time")
    private LocalDateTime updateTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
        updateTime = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updateTime = LocalDateTime.now();
    }
}
// @AI-End Db2Md 20260625 Claude
