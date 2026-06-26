package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Et2Md 20260625 Claude
/**
 * 异步导出任务：提交后入队异步执行，超限走审批，流式写文件避免 OOM。
 */
@Entity
@Table(name = "export_task", indexes = {
        @Index(name = "idx_export_username", columnList = "username"),
        @Index(name = "idx_export_status", columnList = "status")
})
@Data
public class ExportTask {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 64)
    private String username;

    @Column(name = "connection_id")
    private Long connectionId;

    @Column(columnDefinition = "TEXT")
    private String sql;

    /** 导出格式（当前异步导出统一产出 JSON） */
    @Column(length = 16)
    private String format;

    /** PENDING/RUNNING/SUCCESS/FAILED/NEED_APPROVAL */
    @Column(nullable = false, length = 16)
    private String status = "PENDING";

    // @AI-Begin ET015 20260626 Claude
    /** 目标表名（INSERT/UPDATE 格式使用） */
    @Column(name = "table_name", length = 256)
    private String tableName;

    /** 主键列（UPDATE 格式使用，逗号分隔存储） */
    @Column(name = "primary_keys", length = 512)
    private String primaryKeys;
    // @AI-End ET015 20260626 Claude

    /** 行数上限（快照自系统设置，便于追溯） */
    @Column(name = "row_limit")
    private Long rowLimit;

    /** 文件大小上限（字节） */
    @Column(name = "file_size_limit")
    private Long fileSizeLimit;

    @Column(name = "file_path", length = 512)
    private String filePath;

    @Column(name = "row_count")
    private Long rowCount;

    @Column(name = "error_msg", columnDefinition = "TEXT")
    private String errorMsg;

    /** 是否已审批通过（超限后由管理员审批） */
    @Column(nullable = false)
    private Boolean approved = false;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @Column(name = "finish_time")
    private LocalDateTime finishTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}
// @AI-End Et2Md 20260625 Claude
