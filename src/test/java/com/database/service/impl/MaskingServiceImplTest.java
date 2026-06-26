package com.database.service.impl;

import com.database.model.MaskingRule;
import com.database.repository.MaskingRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// @AI-Begin Mk9Tt 20260625 Claude
/**
 * {@link MaskingServiceImpl} 单测：各掩码类型 + 角色可见性。
 */
class MaskingServiceImplTest {

    private MaskingRuleRepository repository;
    private MaskingServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(MaskingRuleRepository.class);
        service = new MaskingServiceImpl(repository);
    }

    private MaskingRule rule(String pattern, String maskType, String minRole) {
        MaskingRule r = new MaskingRule();
        r.setColumnPattern(pattern);
        r.setMaskType(maskType);
        r.setMinRoleToView(minRole);
        r.setEnabled(true);
        return r;
    }

    private List<Map<String, Object>> rows(String col, Object value) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(col, value);
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(row);
        return list;
    }

    @Test
    void phoneMaskedForLowerRole() {
        when(repository.findByEnabledTrue()).thenReturn(List.of(rule("MOBILE", "PHONE", "ADMIN")));
        List<Map<String, Object>> result = service.mask(rows("MOBILE", "13812341234"), "QUERY");
        assertEquals("138****1234", result.get(0).get("MOBILE"));
    }

    @Test
    void emailMaskedForLowerRole() {
        when(repository.findByEnabledTrue()).thenReturn(List.of(rule(".*EMAIL.*", "EMAIL", "ADMIN")));
        List<Map<String, Object>> result = service.mask(rows("USER_EMAIL", "alice@example.com"), "QUERY");
        assertEquals("a****@example.com", result.get(0).get("USER_EMAIL"));
    }

    @Test
    void idcardMaskedKeepsHeadAndTail() {
        when(repository.findByEnabledTrue()).thenReturn(List.of(rule("IDCARD", "IDCARD", "ADMIN")));
        List<Map<String, Object>> result = service.mask(rows("IDCARD", "110101199001011234"), "QUERY");
        assertEquals("110101********1234", result.get(0).get("IDCARD"));
    }

    @Test
    void bankcardKeepsLastFour() {
        when(repository.findByEnabledTrue()).thenReturn(List.of(rule("CARD_NO", "BANKCARD", "ADMIN")));
        List<Map<String, Object>> result = service.mask(rows("CARD_NO", "6222021234567890"), "QUERY");
        assertEquals("************7890", result.get(0).get("CARD_NO"));
    }

    @Test
    void customMasksEverything() {
        when(repository.findByEnabledTrue()).thenReturn(List.of(rule("SECRET", "CUSTOM", "ADMIN")));
        List<Map<String, Object>> result = service.mask(rows("SECRET", "abc"), "QUERY");
        assertEquals("***", result.get(0).get("SECRET"));
    }

    @Test
    void plaintextVisibleWhenRoleMeetsMinimum() {
        when(repository.findByEnabledTrue()).thenReturn(List.of(rule("MOBILE", "PHONE", "EXECUTE")));
        List<Map<String, Object>> result = service.mask(rows("MOBILE", "13812341234"), "ADMIN");
        assertEquals("13812341234", result.get(0).get("MOBILE"));
    }

    @Test
    void noRulesLeavesRowsUntouched() {
        when(repository.findByEnabledTrue()).thenReturn(Collections.emptyList());
        List<Map<String, Object>> result = service.mask(rows("MOBILE", "13812341234"), "QUERY");
        assertEquals("13812341234", result.get(0).get("MOBILE"));
    }

    @Test
    void nonMatchingColumnUntouched() {
        when(repository.findByEnabledTrue()).thenReturn(List.of(rule("MOBILE", "PHONE", "ADMIN")));
        List<Map<String, Object>> result = service.mask(rows("NAME", "13812341234"), "QUERY");
        assertEquals("13812341234", result.get(0).get("NAME"));
    }
}
// @AI-End Mk9Tt 20260625 Claude
