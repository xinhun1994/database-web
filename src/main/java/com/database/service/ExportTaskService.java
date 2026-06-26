package com.database.service;

import com.database.dto.ExportDTO;
import com.database.model.ExportTask;

import java.util.List;

// @AI-Begin Et5Sv 20260625 Claude
/**
 * 异步导出任务管理：提交、查询、审批。
 */
public interface ExportTaskService {

    /**
     * 提交导出任务（立即返回 taskId，后台异步执行）。
     */
    ExportTask submit(ExportDTO dto);

    ExportTask getTask(Long id);

    List<ExportTask> listMine();

    /**
     * 审批超限任务并重新触发执行（仅 ADMIN）。
     */
    ExportTask approve(Long id);
}
// @AI-End Et5Sv 20260625 Claude
