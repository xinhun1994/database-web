package com.database.repository;

import com.database.model.UserConnectionGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

// @AI-Begin Ug2Rp 20260625 Claude
@Repository
public interface UserConnectionGrantRepository extends JpaRepository<UserConnectionGrant, Long> {

    List<UserConnectionGrant> findByUserId(Long userId);

    boolean existsByUserIdAndTargetTypeAndTargetId(Long userId, String targetType, Long targetId);

    List<UserConnectionGrant> findByUserIdAndTargetType(Long userId, String targetType);
}
// @AI-End Ug2Rp 20260625 Claude
