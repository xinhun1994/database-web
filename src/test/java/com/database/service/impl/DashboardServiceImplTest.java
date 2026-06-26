package com.database.service.impl;

import com.database.common.PageResult;
import com.database.dto.QueryDTO;
import com.database.model.DashboardCard;
import com.database.repository.DashboardCardRepository;
import com.database.repository.DashboardRepository;
import com.database.service.AuthorizationService;
import com.database.service.QueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// @AI-Begin Db9Tt 20260625 Claude
/**
 * {@link DashboardServiceImpl} 单测：卡片数据受资源级授权约束、授权通过则委派查询。
 */
class DashboardServiceImplTest {

    private DashboardCardRepository cardRepository;
    private QueryService queryService;
    private AuthorizationService authorizationService;
    private DashboardServiceImpl service;

    @BeforeEach
    void setUp() {
        DashboardRepository dashboardRepository = mock(DashboardRepository.class);
        cardRepository = mock(DashboardCardRepository.class);
        queryService = mock(QueryService.class);
        authorizationService = mock(AuthorizationService.class);
        service = new DashboardServiceImpl(dashboardRepository, cardRepository, queryService, authorizationService);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("q", "x", Collections.emptyList()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private DashboardCard card() {
        DashboardCard c = new DashboardCard();
        c.setId(1L);
        c.setDashboardId(2L);
        c.setConnectionId(9L);
        c.setSql("SELECT month, amount FROM sales");
        when(cardRepository.findById(1L)).thenReturn(Optional.of(c));
        return c;
    }

    @Test
    void getCardDataDelegatesWhenAuthorized() {
        card();
        when(authorizationService.canAccess("q", 9L, "READ")).thenReturn(true);
        PageResult<Map<String, Object>> pr = new PageResult<>(Collections.emptyList(), 0L, 1, 1000);
        when(queryService.executeQuery(any(QueryDTO.class))).thenReturn(pr);

        assertSame(pr, service.getCardData(1L));
        verify(queryService).executeQuery(any(QueryDTO.class));
    }

    @Test
    void getCardDataDeniedWhenUnauthorized() {
        card();
        when(authorizationService.canAccess("q", 9L, "READ")).thenReturn(false);
        assertThrows(AccessDeniedException.class, () -> service.getCardData(1L));
        verify(queryService, never()).executeQuery(any());
    }
}
// @AI-End Db9Tt 20260625 Claude
