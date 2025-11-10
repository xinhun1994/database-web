package com.database.repository;

import com.database.model.ConnectionConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ConnectionConfigRepository extends JpaRepository<ConnectionConfig, Long> {
}

