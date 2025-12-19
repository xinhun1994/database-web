package com.database.repository;

import com.database.model.ConnectionGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ConnectionGroupRepository extends JpaRepository<ConnectionGroup, Long> {
    boolean existsByName(String name);
}

