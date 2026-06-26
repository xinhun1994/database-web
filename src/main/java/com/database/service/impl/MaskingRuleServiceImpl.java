package com.database.service.impl;

import com.database.enums.MaskType;
import com.database.enums.UserRole;
import com.database.model.MaskingRule;
import com.database.repository.MaskingRuleRepository;
import com.database.service.MaskingRuleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

// @AI-Begin Mc2Im 20260625 Claude
/**
 * {@link MaskingRuleService} 实现：CRUD + 取值校验。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MaskingRuleServiceImpl implements MaskingRuleService {

    private final MaskingRuleRepository repository;

    @Override
    public List<MaskingRule> findAll() {
        return repository.findAll();
    }

    @Override
    @Transactional
    public MaskingRule save(MaskingRule rule) {
        validate(rule);
        rule.setId(null);
        return repository.save(rule);
    }

    @Override
    @Transactional
    public MaskingRule update(Long id, MaskingRule rule) {
        validate(rule);
        MaskingRule existing = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("脱敏规则不存在"));
        existing.setColumnPattern(rule.getColumnPattern());
        existing.setMaskType(rule.getMaskType());
        existing.setMinRoleToView(rule.getMinRoleToView());
        existing.setEnabled(rule.getEnabled() != null ? rule.getEnabled() : Boolean.TRUE);
        return repository.save(existing);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
    }

    /**
     * 校验列匹配正则、掩码类型与可见角色合法性。
     */
    private void validate(MaskingRule rule) {
        if (rule.getColumnPattern() == null || rule.getColumnPattern().trim().isEmpty()) {
            throw new IllegalArgumentException("列匹配不能为空");
        }
        try {
            Pattern.compile(rule.getColumnPattern());
        } catch (Exception e) {
            throw new IllegalArgumentException("列匹配正则非法: " + rule.getColumnPattern());
        }
        // 归一化掩码类型与角色
        rule.setMaskType(MaskType.fromName(rule.getMaskType()).name());
        UserRole role = UserRole.fromString(rule.getMinRoleToView());
        rule.setMinRoleToView(role != null ? role.name() : UserRole.ADMIN.name());
    }
}
// @AI-End Mc2Im 20260625 Claude
