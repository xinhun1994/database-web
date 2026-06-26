package com.database.repository;

import com.database.model.SqlSnippet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

// @AI-Begin Sn2Rp 20260625 Claude
@Repository
public interface SqlSnippetRepository extends JpaRepository<SqlSnippet, Long> {

    List<SqlSnippet> findByOwnerUsernameOrderByUpdateTimeDesc(String ownerUsername);

    List<SqlSnippet> findByOwnerUsernameOrSharedTrueOrderByUpdateTimeDesc(String ownerUsername);
}
// @AI-End Sn2Rp 20260625 Claude
