package com.database.service;

import java.util.List;

// @AI-Begin Az1Sv 20260625 Claude
/**
 * 资源级鉴权：判断用户对某连接是否具备 READ/WRITE 权限。
 */
public interface AuthorizationService {

    /**
     * 当前用户是否可访问指定连接。ADMIN 直通；否则查直接连接授权与其所属连接组授权。
     *
     * @param username   用户名
     * @param connectionId 连接 ID
     * @param permission READ / WRITE（WRITE 仅由 WRITE 授权满足）
     */
    boolean canAccess(String username, Long connectionId, String permission);

    /**
     * 当前用户可见的连接 ID 列表（ADMIN 返回 null 表示全部可见）。
     */
    List<Long> visibleConnectionIds(String username);
}
// @AI-End Az1Sv 20260625 Claude
