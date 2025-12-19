package com.database.model;

import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * 连接分组关联表（多对多关系）
 */
@Entity
@Table(name = "connection_group_relation", 
       uniqueConstraints = @UniqueConstraint(columnNames = {"group_id", "connection_id"}))
@Data
public class ConnectionGroupRelation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(name = "group_id", nullable = false)
    private Long groupId;
    
    @Column(name = "connection_id", nullable = false)
    private Long connectionId;
    
    @Column(name = "create_time")
    private LocalDateTime createTime;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", insertable = false, updatable = false)
    private ConnectionGroup group;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "connection_id", insertable = false, updatable = false)
    private ConnectionConfig connection;
    
    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}

