package com.database.service;

import com.database.common.PageResult;
import com.database.model.Dashboard;
import com.database.model.DashboardCard;

import java.util.List;
import java.util.Map;

// @AI-Begin Db5Sv 20260625 Claude
/**
 * 看板服务：看板/卡片 CRUD 与卡片数据（执行卡片 SQL 供图表渲染）。
 */
public interface DashboardService {

    List<Dashboard> listMine();

    Dashboard createDashboard(Dashboard dashboard);

    Dashboard updateDashboard(Long id, Dashboard dashboard);

    void deleteDashboard(Long id);

    List<DashboardCard> listCards(Long dashboardId);

    DashboardCard saveCard(DashboardCard card);

    DashboardCard updateCard(Long id, DashboardCard card);

    void deleteCard(Long id);

    /**
     * 执行卡片 SQL 返回数据（受资源级授权约束、结果脱敏由查询出口处理）。
     */
    PageResult<Map<String, Object>> getCardData(Long cardId);
}
// @AI-End Db5Sv 20260625 Claude
