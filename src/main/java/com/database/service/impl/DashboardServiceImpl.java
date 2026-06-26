package com.database.service.impl;

import com.database.common.PageResult;
import com.database.dto.QueryDTO;
import com.database.model.Dashboard;
import com.database.model.DashboardCard;
import com.database.repository.DashboardCardRepository;
import com.database.repository.DashboardRepository;
import com.database.service.AuthorizationService;
import com.database.service.DashboardService;
import com.database.service.QueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

// @AI-Begin Db6Im 20260625 Claude
/**
 * {@link DashboardService} 实现：看板/卡片 CRUD（owner 隔离），卡片数据执行受资源级授权约束。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardServiceImpl implements DashboardService {

    private final DashboardRepository dashboardRepository;
    private final DashboardCardRepository cardRepository;
    private final QueryService queryService;
    private final AuthorizationService authorizationService;

    @Override
    public List<Dashboard> listMine() {
        return dashboardRepository.findByOwnerUsernameOrderByUpdateTimeDesc(currentUsername());
    }

    @Override
    @Transactional
    public Dashboard createDashboard(Dashboard dashboard) {
        dashboard.setId(null);
        dashboard.setOwnerUsername(currentUsername());
        return dashboardRepository.save(dashboard);
    }

    @Override
    @Transactional
    public Dashboard updateDashboard(Long id, Dashboard dashboard) {
        Dashboard existing = requireOwnedDashboard(id);
        existing.setName(dashboard.getName());
        existing.setDescription(dashboard.getDescription());
        return dashboardRepository.save(existing);
    }

    @Override
    @Transactional
    public void deleteDashboard(Long id) {
        requireOwnedDashboard(id);
        cardRepository.deleteByDashboardId(id);
        dashboardRepository.deleteById(id);
    }

    @Override
    public List<DashboardCard> listCards(Long dashboardId) {
        requireOwnedDashboard(dashboardId);
        return cardRepository.findByDashboardIdOrderBySortOrderAsc(dashboardId);
    }

    @Override
    @Transactional
    public DashboardCard saveCard(DashboardCard card) {
        requireOwnedDashboard(card.getDashboardId());
        card.setId(null);
        return cardRepository.save(card);
    }

    @Override
    @Transactional
    public DashboardCard updateCard(Long id, DashboardCard card) {
        DashboardCard existing = cardRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("看板卡片不存在"));
        requireOwnedDashboard(existing.getDashboardId());
        existing.setTitle(card.getTitle());
        existing.setConnectionId(card.getConnectionId());
        existing.setSql(card.getSql());
        existing.setChartType(card.getChartType());
        existing.setFieldMapping(card.getFieldMapping());
        existing.setRefreshIntervalSec(card.getRefreshIntervalSec());
        existing.setSortOrder(card.getSortOrder());
        return cardRepository.save(existing);
    }

    @Override
    @Transactional
    public void deleteCard(Long id) {
        DashboardCard existing = cardRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("看板卡片不存在"));
        requireOwnedDashboard(existing.getDashboardId());
        cardRepository.deleteById(id);
    }

    @Override
    public PageResult<Map<String, Object>> getCardData(Long cardId) {
        DashboardCard card = cardRepository.findById(cardId)
                .orElseThrow(() -> new RuntimeException("看板卡片不存在"));
        if (!authorizationService.canAccess(currentUsername(), card.getConnectionId(), "READ")) {
            throw new AccessDeniedException("无该连接的 READ 权限");
        }
        QueryDTO dto = new QueryDTO();
        dto.setConnectionId(card.getConnectionId());
        dto.setSql(card.getSql());
        dto.setCurrent(1);
        dto.setSize(1000);
        return queryService.executeQuery(dto);
    }

    private Dashboard requireOwnedDashboard(Long id) {
        Dashboard d = dashboardRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("看板不存在"));
        String user = currentUsername();
        if (user == null || !user.equals(d.getOwnerUsername())) {
            throw new AccessDeniedException("只能操作自己的看板");
        }
        return d;
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}
// @AI-End Db6Im 20260625 Claude
