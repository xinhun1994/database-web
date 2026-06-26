package com.database.service;

import com.database.model.UserConnectionGrant;

import java.util.List;

// @AI-Begin Bc1Sv 20260625 Claude
/**
 * 资源级授权管理（ADMIN）：维护用户对连接/连接组的 READ/WRITE 授权。
 */
public interface UserGrantService {

    List<UserConnectionGrant> listByUser(Long userId);

    UserConnectionGrant grant(UserConnectionGrant grant);

    void revoke(Long id);
}
// @AI-End Bc1Sv 20260625 Claude
