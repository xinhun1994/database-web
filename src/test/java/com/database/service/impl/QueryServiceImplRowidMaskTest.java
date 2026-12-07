package com.database.service.impl;

import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SlowQueryLogRepository;
import com.database.service.MaskingService;
import com.database.service.QueryHistoryService;
import com.database.service.SqlGuardService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

// @AI-Begin Z2pL7 20261204 Claude Code
/**
 * maskPreservingRowid 单测：脱敏无论配置多宽松，都不能改写 ROWID 定位列的原始值；
 * 无 ROWID 的行保持原有掩码行为，空/null 输入不抛异常。
 */
class QueryServiceImplRowidMaskTest {

    private static QueryServiceImpl newService(MaskingService maskingService) {
        return new QueryServiceImpl(mock(ConnectionConfigRepository.class), mock(ConnectionManager.class),
                mock(QueryHistoryService.class), mock(SqlGuardService.class), maskingService,
                mock(SlowQueryLogRepository.class), mock(SystemSettingsService.class));
    }

    /** 模拟“把所有列值都改成 ***”的宽松脱敏规则 */
    private static MaskingService maskAllColumns() {
        MaskingService maskingService = mock(MaskingService.class);
        doAnswer(invocation -> {
            List<Map<String, Object>> rows = invocation.getArgument(0);
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    if (row != null) {
                        row.replaceAll((key, value) -> "***");
                    }
                }
            }
            return rows;
        }).when(maskingService).mask(any(), any());
        return maskingService;
    }

    private static void invokeMaskPreservingRowid(QueryServiceImpl service,
                                                  List<Map<String, Object>> records) throws Exception {
        Method method = QueryServiceImpl.class.getDeclaredMethod("maskPreservingRowid", List.class, String.class);
        method.setAccessible(true);
        method.invoke(service, records, "QUERY");
    }

    @Test
    void maskPreservingRowid_keepsRowidAndMasksOtherColumns() throws Exception {
        QueryServiceImpl service = newService(maskAllColumns());
        List<Map<String, Object>> records = new ArrayList<>();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ROWID", "AAA");
        row.put("NAME", "x");
        records.add(row);

        invokeMaskPreservingRowid(service, records);

        assertEquals("AAA", row.get("ROWID"));
        assertEquals("***", row.get("NAME"));
    }

    @Test
    void maskPreservingRowid_withoutRowid_keepsMaskingAndAddsNoRowidKey() throws Exception {
        QueryServiceImpl service = newService(maskAllColumns());
        List<Map<String, Object>> records = new ArrayList<>();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("NAME", "x");
        records.add(row);

        invokeMaskPreservingRowid(service, records);

        assertEquals("***", row.get("NAME"));
        assertFalse(row.containsKey("ROWID"));
        assertEquals(1, row.size());
    }

    @Test
    void maskPreservingRowid_protectsLowercaseAndMixedCaseRowidKeys() throws Exception {
        QueryServiceImpl service = newService(maskAllColumns());
        List<Map<String, Object>> records = new ArrayList<>();
        Map<String, Object> lowercase = new LinkedHashMap<>();
        lowercase.put("rowid", "L1");
        Map<String, Object> mixedCase = new LinkedHashMap<>();
        mixedCase.put("Rowid", "M1");
        records.add(lowercase);
        records.add(mixedCase);

        invokeMaskPreservingRowid(service, records);

        assertEquals("L1", lowercase.get("rowid"));
        assertEquals("M1", mixedCase.get("Rowid"));
    }

    @Test
    void maskPreservingRowid_handlesEmptyAndNullRecords() {
        QueryServiceImpl service = newService(maskAllColumns());

        assertDoesNotThrow(() -> invokeMaskPreservingRowid(service, new ArrayList<>()));
        assertDoesNotThrow(() -> invokeMaskPreservingRowid(service, null));
    }
}
// @AI-End Z2pL7 20261204 Claude Code
