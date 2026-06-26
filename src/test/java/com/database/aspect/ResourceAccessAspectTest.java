package com.database.aspect;

import com.database.annotation.RequireResourceAccess;
import com.database.dto.QueryDTO;
import com.database.service.AuthorizationService;
import org.aspectj.lang.JoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// @AI-Begin Az9Tt 20260625 Claude
/**
 * {@link ResourceAccessAspect} 单测：从 DTO/路径参数解析 connId 并按授权放行或拒绝。
 */
class ResourceAccessAspectTest {

    private AuthorizationService authorizationService;
    private ResourceAccessAspect aspect;
    private RequireResourceAccess access;

    @BeforeEach
    void setUp() {
        authorizationService = mock(AuthorizationService.class);
        aspect = new ResourceAccessAspect(authorizationService);
        access = mock(RequireResourceAccess.class);
        when(access.permission()).thenReturn("READ");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("q", "x", java.util.Collections.emptyList()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private JoinPoint jpWith(Object... args) {
        JoinPoint jp = mock(JoinPoint.class);
        when(jp.getArgs()).thenReturn(args);
        return jp;
    }

    @Test
    void deniesWhenNoAccessViaDto() {
        QueryDTO dto = new QueryDTO();
        dto.setConnectionId(5L);
        when(authorizationService.canAccess("q", 5L, "READ")).thenReturn(false);
        assertThrows(AccessDeniedException.class, () -> aspect.checkMethod(jpWith(dto), access));
    }

    @Test
    void allowsWhenAccessViaPathLong() {
        when(authorizationService.canAccess("q", 9L, "READ")).thenReturn(true);
        assertDoesNotThrow(() -> aspect.checkMethod(jpWith(9L, "schema"), access));
        verify(authorizationService).canAccess("q", 9L, "READ");
    }

    @Test
    void allowsWhenConnectionIdNotResolvable() {
        // 无连接维度入参 → 放行，不调用鉴权
        assertDoesNotThrow(() -> aspect.checkMethod(jpWith("onlyString"), access));
        verify(authorizationService, never()).canAccess(any(), any(), any());
    }
}
// @AI-End Az9Tt 20260625 Claude
