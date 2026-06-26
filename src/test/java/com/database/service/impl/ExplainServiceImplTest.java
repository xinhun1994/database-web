package com.database.service.impl;

import com.database.dto.ExplainTree;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ConnectionService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// @AI-Begin Ep9Tt 20260625 Claude
/**
 * {@link ExplainServiceImpl} 单测：MySQL JSON 解析、Oracle PLAN_TABLE 解析、不支持库型报错。
 */
class ExplainServiceImplTest {

    private ConnectionConfigRepository connectionRepository;
    private ExplainServiceImpl service;

    @BeforeEach
    void setUp() {
        connectionRepository = mock(ConnectionConfigRepository.class);
        ConnectionService connectionService = mock(ConnectionService.class);
        ConnectionManager connectionManager = mock(ConnectionManager.class);
        // @AI-Begin Ea6Tt 20260626 Claude
        com.database.service.ai.LLMProviderResolver llmProviderResolver =
                mock(com.database.service.ai.LLMProviderResolver.class);
        com.database.service.ai.SchemaService schemaService = mock(com.database.service.ai.SchemaService.class);
        service = new ExplainServiceImpl(connectionRepository, connectionService, connectionManager,
                llmProviderResolver, schemaService);
        // @AI-End Ea6Tt 20260626 Claude
    }

    @Test
    void parsesMySqlJson() throws Exception {
        String json = "{\"query_block\":{\"select_id\":1,"
                + "\"cost_info\":{\"query_cost\":\"10.50\"},"
                + "\"table\":{\"table_name\":\"users\",\"access_type\":\"ALL\","
                + "\"rows_examined_per_scan\":1000,"
                + "\"cost_info\":{\"read_cost\":\"8.00\",\"eval_cost\":\"2.50\"},"
                + "\"attached_condition\":\"(`db`.`users`.`age` > 18)\"}}}";
        ExplainTree tree = service.parseMySqlJson(json);

        assertEquals(10.5, tree.getTotalCost());
        assertEquals("query_block", tree.getRoot().getOperation());
        assertEquals(1, tree.getRoot().getChildren().size());
        assertEquals("users", tree.getRoot().getChildren().get(0).getObjectName());
        assertEquals("ALL", tree.getRoot().getChildren().get(0).getAccessType());
        assertEquals(1000L, tree.getRoot().getChildren().get(0).getEstimatedRows());
        assertEquals(100.0, tree.getRoot().getChildren().get(0).getCostPercent());
    }

    @Test
    void parsesOraclePlan() {
        Map<String, Object> r0 = row(0, null, "SELECT STATEMENT", null, null, null, 10);
        Map<String, Object> r1 = row(1, 0, "TABLE ACCESS", "FULL", "USERS", 100, 10);
        ExplainTree tree = service.parseOraclePlan(List.of(r0, r1));

        assertEquals("ORACLE", tree.getDatabaseType());
        assertEquals(10.0, tree.getTotalCost());
        assertNotNull(tree.getRoot());
        assertEquals(1, tree.getRoot().getChildren().size());
        assertEquals("TABLE ACCESS (FULL)", tree.getRoot().getChildren().get(0).getOperation());
        assertEquals(100.0, tree.getRoot().getChildren().get(0).getCostPercent());
    }

    @Test
    void parsesDmPlan() {
        List<String> lines = List.of(
                "1   #NSET2: [1, 96, 0]",
                "2     #PRJT2: [1, 96, 0]; exp_num(2)",
                "3       #CSCN2: [1, 96, 0]; INDEX33555334(T1)");
        ExplainTree tree = service.parseDmPlan(lines);

        assertEquals("DM", tree.getDatabaseType());
        assertNotNull(tree.getRoot());
        assertEquals("NSET2", tree.getRoot().getOperation());
        assertEquals(1, tree.getRoot().getChildren().size());
        com.database.dto.ExplainNode prjt = tree.getRoot().getChildren().get(0);
        assertEquals("PRJT2", prjt.getOperation());
        assertEquals(1, prjt.getChildren().size());
        com.database.dto.ExplainNode cscn = prjt.getChildren().get(0);
        assertEquals("CSCN2", cscn.getOperation());
        assertEquals(96L, cscn.getEstimatedRows());
        assertTrue(cscn.getExtra() != null && cscn.getExtra().contains("INDEX33555334"));
    }

    @Test
    void parsesGaussJson() throws Exception {
        String json = "[{\"Plan\":{\"Node Type\":\"Aggregate\",\"Total Cost\":20.00,\"Plan Rows\":1,"
                + "\"Plans\":[{\"Node Type\":\"Seq Scan\",\"Relation Name\":\"users\",\"Total Cost\":10.50,"
                + "\"Plan Rows\":1000,\"Filter\":\"(age > 18)\"}]}}]";
        ExplainTree tree = service.parseGaussJson(json);

        assertEquals("GAUSSDB", tree.getDatabaseType());
        assertEquals(20.0, tree.getTotalCost());
        assertEquals("Aggregate", tree.getRoot().getOperation());
        assertEquals(1, tree.getRoot().getChildren().size());
        com.database.dto.ExplainNode scan = tree.getRoot().getChildren().get(0);
        assertEquals("Seq Scan", scan.getOperation());
        assertEquals("users", scan.getObjectName());
        assertEquals(1000L, scan.getEstimatedRows());
        assertEquals(52.5, scan.getCostPercent());
        assertEquals("(age > 18)", scan.getExtra());
    }

    @Test
    void unsupportedDatabaseTypeThrows() {
        ConnectionConfig config = new ConnectionConfig();
        config.setId(1L);
        config.setDatabaseType("redis");
        when(connectionRepository.findById(1L)).thenReturn(Optional.of(config));
        assertThrows(UnsupportedOperationException.class, () -> service.explain(1L, "SELECT 1"));
    }

    private Map<String, Object> row(Integer id, Integer parentId, String op, String options,
                                    String objectName, Integer cardinality, Integer cost) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ID", id);
        m.put("PARENT_ID", parentId);
        m.put("OPERATION", op);
        m.put("OPTIONS", options);
        m.put("OBJECT_NAME", objectName);
        m.put("CARDINALITY", cardinality);
        m.put("COST", cost);
        return m;
    }
}
// @AI-End Ep9Tt 20260625 Claude
