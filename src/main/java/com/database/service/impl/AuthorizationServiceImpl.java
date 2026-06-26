package com.database.service.impl;

import com.database.enums.UserRole;
import com.database.model.ConnectionGroupRelation;
import com.database.model.SystemUser;
import com.database.model.UserConnectionGrant;
import com.database.repository.ConnectionGroupRelationRepository;
import com.database.repository.SystemUserRepository;
import com.database.repository.UserConnectionGrantRepository;
import com.database.service.AuthorizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

// @AI-Begin Az2Im 20260625 Claude
/**
 * {@link AuthorizationService} 实现：ADMIN 直通，否则按直接连接授权与连接组授权判定。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthorizationServiceImpl implements AuthorizationService {

    private static final String TARGET_CONNECTION = "CONNECTION";
    private static final String TARGET_GROUP = "GROUP";
    private static final String PERM_WRITE = "WRITE";

    private final SystemUserRepository userRepository;
    private final UserConnectionGrantRepository grantRepository;
    private final ConnectionGroupRelationRepository groupRelationRepository;

    @Override
    public boolean canAccess(String username, Long connectionId, String permission) {
        if (username == null || connectionId == null) {
            return false;
        }
        SystemUser user = userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            return false;
        }
        if (UserRole.ADMIN.name().equalsIgnoreCase(user.getRole())) {
            return true;
        }
        boolean needWrite = PERM_WRITE.equalsIgnoreCase(permission);
        List<UserConnectionGrant> grants = grantRepository.findByUserId(user.getId());
        if (grants.isEmpty()) {
            return false;
        }
        Set<Long> groupIds = groupRelationRepository.findByConnectionId(connectionId).stream()
                .map(ConnectionGroupRelation::getGroupId)
                .collect(Collectors.toSet());
        for (UserConnectionGrant g : grants) {
            if (!permissionSatisfies(g.getPermission(), needWrite)) {
                continue;
            }
            if (TARGET_CONNECTION.equalsIgnoreCase(g.getTargetType())
                    && connectionId.equals(g.getTargetId())) {
                return true;
            }
            if (TARGET_GROUP.equalsIgnoreCase(g.getTargetType())
                    && groupIds.contains(g.getTargetId())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<Long> visibleConnectionIds(String username) {
        SystemUser user = username == null ? null
                : userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            return new ArrayList<>();
        }
        if (UserRole.ADMIN.name().equalsIgnoreCase(user.getRole())) {
            return null; // 全部可见
        }
        List<UserConnectionGrant> grants = grantRepository.findByUserId(user.getId());
        Set<Long> ids = grants.stream()
                .filter(g -> TARGET_CONNECTION.equalsIgnoreCase(g.getTargetType()))
                .map(UserConnectionGrant::getTargetId)
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
        // 连接组授权 → 展开为组内连接
        grants.stream()
                .filter(g -> TARGET_GROUP.equalsIgnoreCase(g.getTargetType()))
                .forEach(g -> groupRelationRepository.findByGroupId(g.getTargetId())
                        .forEach(rel -> ids.add(rel.getConnectionId())));
        return new ArrayList<>(ids);
    }

    /**
     * WRITE 授权满足 READ/WRITE；READ 授权仅满足 READ。
     */
    private boolean permissionSatisfies(String granted, boolean needWrite) {
        boolean grantedWrite = PERM_WRITE.equalsIgnoreCase(granted);
        return needWrite ? grantedWrite : true;
    }
}
// @AI-End Az2Im 20260625 Claude
