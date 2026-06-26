package com.database.service.impl;

import com.database.model.ExportTask;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.ExportTaskRepository;
import com.database.service.ConnectionService;
import com.database.service.MaskingService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// @AI-Begin Et8Tt 20260625 Claude
/**
 * {@link ExportTaskExecutor} 状态机单测：超阈值转 NEED_APPROVAL、正常流转 SUCCESS、审批放行、异常 FAILED。
 * 通过 spy 桩掉真实库 IO（countRows / streamExportToFile）。
 */
class ExportTaskExecutorTest {

    private ExportTaskRepository repository;
    private SystemSettingsService systemSettingsService;
    private ExportTaskExecutor executor;

    @BeforeEach
    void setUp() {
        repository = mock(ExportTaskRepository.class);
        ConnectionConfigRepository connRepo = mock(ConnectionConfigRepository.class);
        ConnectionService connectionService = mock(ConnectionService.class);
        ConnectionManager connectionManager = mock(ConnectionManager.class);
        systemSettingsService = mock(SystemSettingsService.class);
        MaskingService maskingService = mock(MaskingService.class);
        ObjectMapper objectMapper = new ObjectMapper();
        lenient().when(systemSettingsService.getLong(eq("export_max_rows"), anyLong())).thenReturn(100000L);
        when(repository.save(any(ExportTask.class))).thenAnswer(inv -> inv.getArgument(0));
        executor = spy(new ExportTaskExecutor(repository, connRepo, connectionService,
                connectionManager, systemSettingsService, maskingService, objectMapper));
    }

    private ExportTask task() {
        ExportTask t = new ExportTask();
        t.setId(1L);
        t.setConnectionId(9L);
        t.setSql("SELECT * FROM t");
        t.setStatus("PENDING");
        t.setApproved(false);
        when(repository.findById(1L)).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void overThresholdGoesNeedApproval() throws Exception {
        ExportTask t = task();
        doReturn(200000L).when(executor).countRows(any());

        executor.execute(1L);

        assertEquals("NEED_APPROVAL", t.getStatus());
        assertEquals(200000L, t.getRowCount());
        verify(executor, never()).streamExportToFile(any());
    }

    @Test
    void underThresholdSucceeds() throws Exception {
        ExportTask t = task();
        doReturn(5L).when(executor).countRows(any());
        doReturn("./data/exports/export_1.json").when(executor).streamExportToFile(any());

        executor.execute(1L);

        assertEquals("SUCCESS", t.getStatus());
        assertEquals("./data/exports/export_1.json", t.getFilePath());
        assertNotNull(t.getFinishTime());
    }

    @Test
    void approvedBypassesThreshold() throws Exception {
        ExportTask t = task();
        t.setApproved(true);
        doReturn(200000L).when(executor).countRows(any());
        doReturn("./data/exports/export_1.json").when(executor).streamExportToFile(any());

        executor.execute(1L);

        assertEquals("SUCCESS", t.getStatus());
        verify(executor).streamExportToFile(any());
    }

    @Test
    void exceptionMarksFailed() throws Exception {
        ExportTask t = task();
        doThrow(new RuntimeException("db down")).when(executor).countRows(any());

        executor.execute(1L);

        assertEquals("FAILED", t.getStatus());
        assertEquals("db down", t.getErrorMsg());
        assertNotNull(t.getFinishTime());
    }
}
// @AI-End Et8Tt 20260625 Claude
