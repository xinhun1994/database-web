package com.database.service.ai.impl;

import com.database.exception.AiServiceException;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.DatabaseObjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SchemaServiceImplTest {
    
    @Mock
    private ConnectionConfigRepository connectionRepository;
    
    @Mock
    private DatabaseObjectService databaseObjectService;
    
    private SchemaServiceImpl schemaService;
    
    @BeforeEach
    void setUp() {
        schemaService = new SchemaServiceImpl(connectionRepository, databaseObjectService);
        ReflectionTestUtils.setField(schemaService, "schemaCacheEnabled", true);
        ReflectionTestUtils.setField(schemaService, "schemaCacheMaxSize", 50L);
        ReflectionTestUtils.setField(schemaService, "schemaCacheTtlSeconds", 300L);
        // @AI-Begin c5H2n 20260512 @@Qoder
        // 与 application 默认值一致；未注入时 int 默认为 0 会导致 buildSchemaPrompt 不遍历任何表
        ReflectionTestUtils.setField(schemaService, "maxTables", 20);
        ReflectionTestUtils.setField(schemaService, "maxColumnsPerTable", 30);
        ReflectionTestUtils.setField(schemaService, "maxPromptLength", 8000);
        // @AI-End c5H2n 20260512 @@Qoder
        schemaService.initCaches();
    }
    
    @Test
    void shouldCacheTablesLookup() {
        mockConnection(1L);
        List<Map<String, Object>> tables = Collections.singletonList(Collections.singletonMap("tableName", "users"));
        when(databaseObjectService.getTables(1L, "public")).thenReturn(tables);
        
        List<Map<String, Object>> firstCall = schemaService.getTables(1L);
        List<Map<String, Object>> secondCall = schemaService.getTables(1L);
        
        assertEquals(firstCall, secondCall);
        verify(databaseObjectService, times(1)).getTables(1L, "public");
    }
    
    @Test
    void shouldCacheTableStructureLookup() {
        mockConnection(2L);
        Map<String, Object> structure = new HashMap<>();
        structure.put("columns", Collections.emptyList());
        when(databaseObjectService.getTableStructure(2L, "public", "orders")).thenReturn(structure);
        
        Map<String, Object> first = schemaService.getTableStructure(2L, "orders");
        Map<String, Object> second = schemaService.getTableStructure(2L, "orders");
        
        assertEquals(first, second);
        verify(databaseObjectService, times(1)).getTableStructure(2L, "public", "orders");
    }
    
    @Test
    void shouldReuseSchemaPromptFromCache() {
        mockConnection(3L);
        List<Map<String, Object>> tables = Collections.singletonList(Collections.singletonMap("tableName", "customers"));
        when(databaseObjectService.getTables(3L, "public")).thenReturn(tables);
        when(databaseObjectService.getTableStructure(3L, "public", "customers"))
                .thenReturn(Collections.singletonMap("columns", Collections.emptyList()));
        
        schemaService.getSchemaPrompt(3L);
        schemaService.getSchemaPrompt(3L);
        
        verify(databaseObjectService, times(1)).getTables(3L, "public");
        verify(databaseObjectService, times(1)).getTableStructure(3L, "public", "customers");
    }
    
    @Test
    void shouldThrowWhenConnectionMissing() {
        when(connectionRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(AiServiceException.class, () -> schemaService.getTables(99L));
    }
    
    private void mockConnection(Long connectionId) {
        ConnectionConfig config = new ConnectionConfig();
        config.setId(connectionId);
        config.setName("test");
        config.setDatabaseType("mysql");
        config.setDatabase("demo");
        config.setSchema("public");
        when(connectionRepository.findById(connectionId)).thenReturn(Optional.of(config));
    }
}

