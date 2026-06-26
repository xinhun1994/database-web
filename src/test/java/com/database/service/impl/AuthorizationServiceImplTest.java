package com.database.service.impl;

import com.database.model.ConnectionGroupRelation;
import com.database.model.SystemUser;
import com.database.model.UserConnectionGrant;
import com.database.repository.ConnectionGroupRelationRepository;
import com.database.repository.SystemUserRepository;
import com.database.repository.UserConnectionGrantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// @AI-Begin Az8Tt 20260625 Claude
/**
 * {@link AuthorizationServiceImpl} 单测：ADMIN 直通、按连接/按组命中、READ/WRITE 区分、未授权拒绝。
 */
class AuthorizationServiceImplTest {

    private SystemUserRepository userRepository;
    private UserConnectionGrantRepository grantRepository;
    private ConnectionGroupRelationRepository groupRelationRepository;
    private AuthorizationServiceImpl service;

    @BeforeEach
    void setUp() {
        userRepository = mock(SystemUserRepository.class);
        grantRepository = mock(UserConnectionGrantRepository.class);
        groupRelationRepository = mock(ConnectionGroupRelationRepository.class);
        service = new AuthorizationServiceImpl(userRepository, grantRepository, groupRelationRepository);
        lenient().when(groupRelationRepository.findByConnectionId(anyLong()))
                .thenReturn(Collections.emptyList());
    }

    private SystemUser user(String name, String role) {
        SystemUser u = new SystemUser();
        u.setId(7L);
        u.setUsername(name);
        u.setRole(role);
        when(userRepository.findByUsername(name)).thenReturn(Optional.of(u));
        return u;
    }

    private UserConnectionGrant grant(String type, Long targetId, String perm) {
        UserConnectionGrant g = new UserConnectionGrant();
        g.setUserId(7L);
        g.setTargetType(type);
        g.setTargetId(targetId);
        g.setPermission(perm);
        return g;
    }

    @Test
    void adminBypassesAll() {
        user("root", "ADMIN");
        assertTrue(service.canAccess("root", 5L, "WRITE"));
        verify(grantRepository, never()).findByUserId(anyLong());
    }

    @Test
    void connectionGrantMatches() {
        user("q", "QUERY");
        when(grantRepository.findByUserId(7L)).thenReturn(List.of(grant("CONNECTION", 5L, "WRITE")));
        assertTrue(service.canAccess("q", 5L, "READ"));
        assertTrue(service.canAccess("q", 5L, "WRITE"));
    }

    @Test
    void readGrantDoesNotSatisfyWrite() {
        user("q", "QUERY");
        when(grantRepository.findByUserId(7L)).thenReturn(List.of(grant("CONNECTION", 5L, "READ")));
        assertTrue(service.canAccess("q", 5L, "READ"));
        assertFalse(service.canAccess("q", 5L, "WRITE"));
    }

    @Test
    void groupGrantMatches() {
        user("q", "QUERY");
        when(grantRepository.findByUserId(7L)).thenReturn(List.of(grant("GROUP", 10L, "WRITE")));
        ConnectionGroupRelation rel = new ConnectionGroupRelation();
        rel.setGroupId(10L);
        rel.setConnectionId(5L);
        when(groupRelationRepository.findByConnectionId(5L)).thenReturn(List.of(rel));
        assertTrue(service.canAccess("q", 5L, "WRITE"));
    }

    @Test
    void noGrantDenied() {
        user("q", "QUERY");
        when(grantRepository.findByUserId(7L)).thenReturn(Collections.emptyList());
        assertFalse(service.canAccess("q", 5L, "READ"));
    }

    @Test
    void visibleIdsNullForAdmin() {
        user("root", "ADMIN");
        assertNull(service.visibleConnectionIds("root"));
    }

    @Test
    void visibleIdsExpandsGroups() {
        user("q", "QUERY");
        when(grantRepository.findByUserId(7L))
                .thenReturn(List.of(grant("CONNECTION", 5L, "READ"), grant("GROUP", 10L, "READ")));
        ConnectionGroupRelation rel = new ConnectionGroupRelation();
        rel.setGroupId(10L);
        rel.setConnectionId(7L);
        when(groupRelationRepository.findByGroupId(10L)).thenReturn(List.of(rel));
        List<Long> ids = service.visibleConnectionIds("q");
        assertTrue(ids.contains(5L));
        assertTrue(ids.contains(7L));
    }
}
// @AI-End Az8Tt 20260625 Claude
