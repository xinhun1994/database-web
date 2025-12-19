package com.database.repository;

import com.database.model.ConnectionGroupRelation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConnectionGroupRelationRepository extends JpaRepository<ConnectionGroupRelation, Long> {
    /**
     * 根据分组ID查找所有关联
     */
    List<ConnectionGroupRelation> findByGroupId(Long groupId);
    
    /**
     * 根据连接ID查找所有关联
     */
    List<ConnectionGroupRelation> findByConnectionId(Long connectionId);
    
    /**
     * 删除分组的所有关联
     */
    @Modifying
    @Query("DELETE FROM ConnectionGroupRelation r WHERE r.groupId = ?1")
    void deleteByGroupId(Long groupId);
    
    /**
     * 删除连接的所有关联
     */
    @Modifying
    @Query("DELETE FROM ConnectionGroupRelation r WHERE r.connectionId = ?1")
    void deleteByConnectionId(Long connectionId);
    
    /**
     * 删除特定的分组-连接关联
     */
    @Modifying
    @Query("DELETE FROM ConnectionGroupRelation r WHERE r.groupId = ?1 AND r.connectionId = ?2")
    void deleteByGroupIdAndConnectionId(Long groupId, Long connectionId);
    
    /**
     * 检查关联是否存在
     */
    boolean existsByGroupIdAndConnectionId(Long groupId, Long connectionId);
}

