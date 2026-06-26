package com.database.service;

import com.database.model.MaskingRule;

import java.util.List;

// @AI-Begin Mc1Ev 20260625 Claude
/**
 * 脱敏规则管理（CRUD），供管理员维护。
 */
public interface MaskingRuleService {

    List<MaskingRule> findAll();

    MaskingRule save(MaskingRule rule);

    MaskingRule update(Long id, MaskingRule rule);

    void delete(Long id);
}
// @AI-End Mc1Ev 20260625 Claude
