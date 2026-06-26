package com.database.repository;

import com.database.model.MaskingRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

// @AI-Begin Mq4Ev 20260625 Claude
@Repository
public interface MaskingRuleRepository extends JpaRepository<MaskingRule, Long> {
    List<MaskingRule> findByEnabledTrue();
}
// @AI-End Mq4Ev 20260625 Claude
