package com.database.service.ai.agent;

// @AI-Begin Tt1zZ 20261015 Claude Code

import com.database.common.PageResult;
import com.database.dto.GuardResult;
import com.database.dto.QueryDTO;
import com.database.service.AuthorizationService;
import com.database.service.QueryService;
import com.database.service.ai.SchemaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Agent 工具安全闸门：只读自动执行、写操作逐条审批、越权与多语句拒绝。
 */
class AgentToolsTest {

    private QueryService queryService;
    private AuthorizationService authorizationService;
    private SchemaService schemaService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private AgentExecutionContext ctx(String role) {
        AgentIdentity identity = new AgentIdentity("tester", role,
                new UsernamePasswordAuthenticationToken("tester", "n/a",
                        Collections.singletonList(() -> "ROLE_" + role)));
        AgentTaskState task = new AgentTaskState("task-1", "tester", 1L);
        return new AgentExecutionContext(task, identity, 1L);
    }

    @BeforeEach
    void setUp() {
        queryService = mock(QueryService.class);
        authorizationService = mock(AuthorizationService.class);
        schemaService = mock(SchemaService.class);
        when(authorizationService.canAccess(any(), eq(1L), any())).thenReturn(true);
    }

    @Test
    @DisplayName("只读 SELECT 自动执行并返回预览")
    void selectRunsWithoutApproval() throws Exception {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 1);
        row.put("name", "alice");
        PageResult<Map<String, Object>> page =
                new PageResult<>(Collections.singletonList(row), 1L, 1, 50);
        when(queryService.executeQuery(any(QueryDTO.class))).thenReturn(page);

        RunSelectSqlTool tool = new RunSelectSqlTool(queryService, authorizationService, objectMapper);
        AgentToolResult result = tool.execute(
                objectMapper.readTree("{\"sql\":\"select id, name from t\"}"), ctx("QUERY"));

        assertTrue(result.isSuccess());
        assertTrue(result.getModelText().contains("alice"));
        verify(queryService).executeQuery(any(QueryDTO.class));
    }

    @Test
    @DisplayName("非 SELECT 语句不能走只读工具")
    void writeRejectedFromSelectTool() throws Exception {
        RunSelectSqlTool tool = new RunSelectSqlTool(queryService, authorizationService, objectMapper);
        AgentToolResult result = tool.execute(
                objectMapper.readTree("{\"sql\":\"delete from t\"}"), ctx("ADMIN"));
        assertFalse(result.isSuccess());
        verify(queryService, never()).executeQuery(any());
    }

    @Test
    @DisplayName("多语句在应用层直接拒绝，不触达执行服务")
    void multiStatementRejected() throws Exception {
        RunSelectSqlTool tool = new RunSelectSqlTool(queryService, authorizationService, objectMapper);
        AgentToolResult result = tool.execute(
                objectMapper.readTree("{\"sql\":\"select 1; select 2\"}"), ctx("ADMIN"));
        assertFalse(result.isSuccess());
        verify(queryService, never()).executeQuery(any());
    }

    @Test
    @DisplayName("无连接访问权时拒绝执行")
    void unauthorizedRejected() throws Exception {
        when(authorizationService.canAccess(any(), eq(1L), any())).thenReturn(false);
        RunSelectSqlTool tool = new RunSelectSqlTool(queryService, authorizationService, objectMapper);
        AgentToolResult result = tool.execute(
                objectMapper.readTree("{\"sql\":\"select 1\"}"), ctx("QUERY"));
        assertFalse(result.isSuccess());
        verify(queryService, never()).executeQuery(any());
    }

    @Test
    @DisplayName("QUERY 角色调用写工具直接拒绝，不产生审批")
    void queryRoleCannotWrite() throws Exception {
        WriteSqlTool tool = new WriteSqlTool(queryService, authorizationService);
        AgentToolResult result = tool.execute(
                objectMapper.readTree("{\"sql\":\"update t set a=1\"}"), ctx("QUERY"));
        assertFalse(result.isSuccess());
        verify(queryService, never()).executeUpdate(any());
    }

    @Test
    @DisplayName("写操作经人工批准后才以 confirmed=true 执行")
    void writeExecutesAfterApproval() throws Exception {
        when(queryService.inspect(any(QueryDTO.class)))
                .thenReturn(new GuardResult(false, true, Arrays.asList("NO_WHERE"), 10L));
        when(queryService.executeUpdate(any(QueryDTO.class))).thenReturn(10);

        AgentExecutionContext ctx = ctx("EXECUTE");
        WriteSqlTool tool = new WriteSqlTool(queryService, authorizationService);

        Thread approver = new Thread(() -> {
            try {
                AgentStep approval = waitForApproval(ctx.getTask());
                ctx.getTask().completeApproval(approval.getStepId(),
                        new AgentApprovalDecision(true, null));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        approver.start();

        AgentToolResult result = tool.execute(
                objectMapper.readTree("{\"sql\":\"update t set a=1\"}"), ctx);
        approver.join(2000);

        assertTrue(result.isSuccess());
        assertEquals(10, result.getAffectedRows());
        verify(queryService).executeUpdate(org.mockito.ArgumentMatchers.argThat(
                (QueryDTO dto) -> Boolean.TRUE.equals(dto.getConfirmed())));
    }

    @Test
    @DisplayName("用户拒绝写操作时不执行任何变更")
    void writeSkippedAfterReject() throws Exception {
        when(queryService.inspect(any(QueryDTO.class)))
                .thenReturn(new GuardResult(false, true, Collections.singletonList("NO_WHERE"), 1L));

        AgentExecutionContext ctx = ctx("EXECUTE");
        WriteSqlTool tool = new WriteSqlTool(queryService, authorizationService);

        Thread rejector = new Thread(() -> {
            try {
                AgentStep approval = waitForApproval(ctx.getTask());
                ctx.getTask().completeApproval(approval.getStepId(), AgentApprovalDecision.reject());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        rejector.start();

        AgentToolResult result = tool.execute(
                objectMapper.readTree("{\"sql\":\"delete from t\"}"), ctx);
        rejector.join(2000);

        assertTrue(result.isSuccess());
        verify(queryService, never()).executeUpdate(any());
    }

    private AgentStep waitForApproval(AgentTaskState task) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            AgentStep found = task.getEvents().stream()
                    .filter(e -> AgentStep.APPROVAL_REQUIRED.equals(e.getType()))
                    .findFirst().orElse(null);
            if (found != null) {
                return found;
            }
            Thread.sleep(20);
        }
        throw new IllegalStateException("未等到审批事件");
    }

    @Test
    @DisplayName("list_tables 返回表名 JSON")
    void listTablesReturnsNames() {
        ListTablesTool tool = new ListTablesTool(schemaService, authorizationService);
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("tableName", "users");
        when(schemaService.getTables(1L)).thenReturn(Collections.singletonList(t));

        AgentToolResult result = tool.execute(null, ctx("QUERY"));
        assertTrue(result.isSuccess());
        assertTrue(result.getModelText().contains("users"));
    }
}
// @AI-End Tt1zZ 20261015 Claude Code
