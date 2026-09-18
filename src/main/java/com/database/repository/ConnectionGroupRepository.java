package com.database.repository;

import com.database.model.ConnectionGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConnectionGroupRepository extends JpaRepository<ConnectionGroup, Long> {
    boolean existsByName(String name);

    // @AI-Begin Gq3Zm 20260918 Claude
    /**
     * 反查某连接所属的分组。
     *
     * <p>必须用子查询直接查分组，**不能**先查 connection_group_relation 再按 id 回查分组：
     * 加载关联行时 Hibernate 会为其 LAZY 的 group 关联建一个代理并注册进一级缓存，随后按同一 id
     * 回查会命中缓存、原样返回那个未初始化代理（实测确认），Jackson 按运行时类序列化时就会撞上
     * 代理的 hibernateLazyInitializer 而抛 InvalidDefinitionException。
     *
     * <p>子查询不返回关联实体，因此不会产生代理，同时也避免了原先 1+N 次查询。
     */
    @Query("SELECT g FROM ConnectionGroup g WHERE g.id IN "
            + "(SELECT r.groupId FROM ConnectionGroupRelation r WHERE r.connectionId = :connectionId) "
            + "ORDER BY g.id")
    List<ConnectionGroup> findByConnectionId(@Param("connectionId") Long connectionId);
    // @AI-End Gq3Zm 20260918 Claude
}

