package com.database.repository;

import com.database.model.Dashboard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

// @AI-Begin Db3Rp 20260625 Claude
@Repository
public interface DashboardRepository extends JpaRepository<Dashboard, Long> {
    List<Dashboard> findByOwnerUsernameOrderByUpdateTimeDesc(String ownerUsername);
}
// @AI-End Db3Rp 20260625 Claude
