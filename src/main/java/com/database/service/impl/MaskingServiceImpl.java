package com.database.service.impl;

import com.database.enums.MaskType;
import com.database.enums.UserRole;
import com.database.model.MaskingRule;
import com.database.repository.MaskingRuleRepository;
import com.database.service.MaskingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

// @AI-Begin Mi6Ev 20260625 Claude
/**
 * {@link MaskingService} 实现：加载启用的脱敏规则，对命中列在角色不足时掩码。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MaskingServiceImpl implements MaskingService {

    private final MaskingRuleRepository repository;

    @Override
    public List<Map<String, Object>> mask(List<Map<String, Object>> rows, String currentRole) {
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        List<MaskingRule> rules = repository.findByEnabledTrue();
        if (rules == null || rules.isEmpty()) {
            return rows;
        }
        int currentRank = roleRank(currentRole);
        for (Map<String, Object> row : rows) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            for (MaskingRule rule : rules) {
                applyRule(row, rule, currentRank);
            }
        }
        return rows;
    }

    /**
     * 对单行套用单条规则：列名命中且当前角色低于可见角色时掩码。
     */
    private void applyRule(Map<String, Object> row, MaskingRule rule, int currentRank) {
        if (currentRank >= roleRank(rule.getMinRoleToView())) {
            return;
        }
        Pattern pattern = compile(rule.getColumnPattern());
        MaskType maskType = MaskType.fromName(rule.getMaskType());
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            String column = entry.getKey();
            Object value = entry.getValue();
            if (value == null || column == null) {
                continue;
            }
            if (matches(pattern, rule.getColumnPattern(), column)) {
                entry.setValue(maskType.apply(String.valueOf(value)));
            }
        }
    }

    private boolean matches(Pattern pattern, String rawPattern, String column) {
        if (pattern != null) {
            return pattern.matcher(column).matches();
        }
        // 正则非法时退化为忽略大小写等值匹配
        return rawPattern != null && rawPattern.equalsIgnoreCase(column);
    }

    private Pattern compile(String rawPattern) {
        if (rawPattern == null || rawPattern.trim().isEmpty()) {
            return null;
        }
        try {
            return Pattern.compile(rawPattern, Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            log.warn("脱敏列匹配正则非法，退化为等值匹配: {}", rawPattern);
            return null;
        }
    }

    /**
     * 角色权重：ADMIN > EXECUTE > QUERY > 其它/空。
     */
    private int roleRank(String role) {
        UserRole r = UserRole.fromString(role);
        if (r == null) {
            return 0;
        }
        switch (r) {
            case ADMIN:
                return 3;
            case EXECUTE:
                return 2;
            case QUERY:
                return 1;
            default:
                return 0;
        }
    }
}
// @AI-End Mi6Ev 20260625 Claude
