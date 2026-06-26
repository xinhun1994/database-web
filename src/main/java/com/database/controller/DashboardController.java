package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.model.Dashboard;
import com.database.model.DashboardCard;
import com.database.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// @AI-Begin Db7Ct 20260625 Claude
/**
 * 看板：看板/卡片 CRUD 与卡片数据。所有登录角色可用（数据访问受资源级授权约束）。
 */
@RestController
@RequestMapping("/api/dashboards")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Dashboard>> listMine() {
        return Result.success(dashboardService.listMine());
    }

    @PostMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Dashboard> create(@RequestBody Dashboard dashboard) {
        return Result.success(dashboardService.createDashboard(dashboard));
    }

    @PutMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Dashboard> update(@PathVariable Long id, @RequestBody Dashboard dashboard) {
        return Result.success(dashboardService.updateDashboard(id, dashboard));
    }

    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> delete(@PathVariable Long id) {
        dashboardService.deleteDashboard(id);
        return Result.success(null);
    }

    @GetMapping("/{dashboardId}/cards")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<DashboardCard>> listCards(@PathVariable Long dashboardId) {
        return Result.success(dashboardService.listCards(dashboardId));
    }

    @PostMapping("/cards")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<DashboardCard> saveCard(@RequestBody DashboardCard card) {
        return Result.success(dashboardService.saveCard(card));
    }

    @PutMapping("/cards/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<DashboardCard> updateCard(@PathVariable Long id, @RequestBody DashboardCard card) {
        return Result.success(dashboardService.updateCard(id, card));
    }

    @DeleteMapping("/cards/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> deleteCard(@PathVariable Long id) {
        dashboardService.deleteCard(id);
        return Result.success(null);
    }

    @GetMapping("/cards/{id}/data")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<PageResult<Map<String, Object>>> getCardData(@PathVariable Long id) {
        return Result.success(dashboardService.getCardData(id));
    }
}
// @AI-End Db7Ct 20260625 Claude
