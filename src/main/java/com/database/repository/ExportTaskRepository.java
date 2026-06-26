package com.database.repository;

import com.database.model.ExportTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

// @AI-Begin Et3Rp 20260625 Claude
@Repository
public interface ExportTaskRepository extends JpaRepository<ExportTask, Long> {
    List<ExportTask> findByUsernameOrderByCreateTimeDesc(String username);
}
// @AI-End Et3Rp 20260625 Claude
