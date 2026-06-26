package com.database.service.impl;

import com.database.model.UserConnectionGrant;
import com.database.repository.UserConnectionGrantRepository;
import com.database.service.UserGrantService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// @AI-Begin Bc2Im 20260625 Claude
/**
 * {@link UserGrantService} 实现：授权 CRUD + 取值校验。
 */
@Service
@RequiredArgsConstructor
public class UserGrantServiceImpl implements UserGrantService {

    private final UserConnectionGrantRepository repository;

    @Override
    public List<UserConnectionGrant> listByUser(Long userId) {
        return repository.findByUserId(userId);
    }

    @Override
    @Transactional
    public UserConnectionGrant grant(UserConnectionGrant grant) {
        validate(grant);
        if (repository.existsByUserIdAndTargetTypeAndTargetId(
                grant.getUserId(), grant.getTargetType(), grant.getTargetId())) {
            // 已存在则更新权限
            List<UserConnectionGrant> existing = repository.findByUserId(grant.getUserId());
            for (UserConnectionGrant g : existing) {
                if (g.getTargetType().equalsIgnoreCase(grant.getTargetType())
                        && g.getTargetId().equals(grant.getTargetId())) {
                    g.setPermission(grant.getPermission());
                    return repository.save(g);
                }
            }
        }
        grant.setId(null);
        return repository.save(grant);
    }

    @Override
    @Transactional
    public void revoke(Long id) {
        repository.deleteById(id);
    }

    private void validate(UserConnectionGrant grant) {
        if (grant.getUserId() == null || grant.getTargetId() == null) {
            throw new IllegalArgumentException("userId 与 targetId 不能为空");
        }
        String type = grant.getTargetType();
        if (!"CONNECTION".equalsIgnoreCase(type) && !"GROUP".equalsIgnoreCase(type)) {
            throw new IllegalArgumentException("targetType 必须为 CONNECTION 或 GROUP");
        }
        String perm = grant.getPermission();
        if (!"READ".equalsIgnoreCase(perm) && !"WRITE".equalsIgnoreCase(perm)) {
            throw new IllegalArgumentException("permission 必须为 READ 或 WRITE");
        }
        grant.setTargetType(type.toUpperCase());
        grant.setPermission(perm.toUpperCase());
    }
}
// @AI-End Bc2Im 20260625 Claude
