package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Mr3Ev 20260625 Claude
/**
 * 数据脱敏规则：命中列名的结果按 maskType 掩码，仅当当前角色不低于 minRoleToView 时可见明文。
 */
@Entity
@Table(name = "masking_rule")
@Data
public class MaskingRule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 列名匹配（正则，按列名忽略大小写匹配，如 .*PHONE.* / MOBILE） */
    @Column(name = "column_pattern", nullable = false, length = 200)
    private String columnPattern;

    /** 掩码类型：PHONE/IDCARD/EMAIL/BANKCARD/CUSTOM */
    @Column(name = "mask_type", nullable = false, length = 16)
    private String maskType;

    /** 可见明文所需的最低角色：ADMIN/EXECUTE/QUERY，低于该角色则掩码 */
    @Column(name = "min_role_to_view", length = 16)
    private String minRoleToView = "ADMIN";

    /** 是否启用 */
    @Column(nullable = false)
    private Boolean enabled = true;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @Column(name = "update_time")
    private LocalDateTime updateTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
        updateTime = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updateTime = LocalDateTime.now();
    }
}
// @AI-End Mr3Ev 20260625 Claude
