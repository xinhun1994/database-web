package com.database.service.impl;

import com.database.dto.ExportDTO;
import com.database.model.ExportTask;
import com.database.repository.ExportTaskRepository;
import com.database.service.ExportTaskService;
import com.database.service.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

// @AI-Begin Et6Im 20260625 Claude
/**
 * {@link ExportTaskService} 实现：落库 PENDING 任务并交由 {@link ExportTaskExecutor} 异步执行。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ExportTaskServiceImpl implements ExportTaskService {

    private static final long DEFAULT_MAX_FILE_SIZE = 104857600L; // 100MB

    private final ExportTaskRepository repository;
    private final ExportTaskExecutor executor;
    private final SystemSettingsService systemSettingsService;

    @Override
    @Transactional
    public ExportTask submit(ExportDTO dto) {
        ExportTask task = new ExportTask();
        task.setUsername(currentUsername());
        task.setConnectionId(dto.getConnectionId());
        task.setSql(dto.getSql());
        task.setFormat(dto.getFormat() != null ? dto.getFormat() : "JSON");
        // @AI-Begin ET016 20260626 Claude
        task.setTableName(dto.getTableName());
        if (dto.getPrimaryKeys() != null && !dto.getPrimaryKeys().isEmpty()) {
            task.setPrimaryKeys(String.join(",", dto.getPrimaryKeys()));
        }
        // @AI-End ET016 20260626 Claude
        task.setStatus("PENDING");
        task.setApproved(false);
        task.setFileSizeLimit(systemSettingsService.getLong("export_max_file_size", DEFAULT_MAX_FILE_SIZE));
        ExportTask saved = repository.save(task);
        // @AI-Begin ET009 20260626 Claude
        // @Transactional 提交前异步线程 findById 看不到未提交记录（H2 READ_COMMITTED），
        // 导致 execute() 拿到 null 直接返回，任务永远停在 PENDING。
        // 改为在事务提交后再触发异步执行，保证异步线程能读到已落库的任务。
        long taskId = saved.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                executor.run(taskId);
            }
        });
        // @AI-End ET009 20260626 Claude
        return saved;
    }

    @Override
    public ExportTask getTask(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("导出任务不存在"));
    }

    @Override
    public List<ExportTask> listMine() {
        return repository.findByUsernameOrderByCreateTimeDesc(currentUsername());
    }

    @Override
    @Transactional
    public ExportTask approve(Long id) {
        ExportTask task = getTask(id);
        task.setApproved(true);
        task.setStatus("PENDING");
        task.setErrorMsg(null);
        ExportTask saved = repository.save(task);
        // @AI-Begin ET010 20260626 Claude
        long taskId = saved.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                executor.run(taskId);
            }
        });
        // @AI-End ET010 20260626 Claude
        return saved;
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}
// @AI-End Et6Im 20260625 Claude
