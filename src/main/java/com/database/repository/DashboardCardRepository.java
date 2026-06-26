package com.database.repository;

import com.database.model.DashboardCard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

// @AI-Begin Db4Rp 20260625 Claude
@Repository
public interface DashboardCardRepository extends JpaRepository<DashboardCard, Long> {
    List<DashboardCard> findByDashboardIdOrderBySortOrderAsc(Long dashboardId);

    void deleteByDashboardId(Long dashboardId);
}
// @AI-End Db4Rp 20260625 Claude
