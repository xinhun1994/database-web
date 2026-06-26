package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.model.UserConnectionGrant;
import com.database.service.UserGrantService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// @AI-Begin Bc3Ct 20260625 Claude
/**
 * 资源级授权管理（仅 ADMIN）。
 */
@RestController
@RequestMapping("/api/grants")
@RequiredArgsConstructor
public class UserGrantController {

    private final UserGrantService userGrantService;

    @GetMapping
    @RequireRole({"ADMIN"})
    public Result<List<UserConnectionGrant>> listByUser(@RequestParam Long userId) {
        return Result.success(userGrantService.listByUser(userId));
    }

    @PostMapping
    @RequireRole({"ADMIN"})
    public Result<UserConnectionGrant> grant(@RequestBody UserConnectionGrant grant) {
        return Result.success(userGrantService.grant(grant));
    }

    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN"})
    public Result<Void> revoke(@PathVariable Long id) {
        userGrantService.revoke(id);
        return Result.success(null);
    }
}
// @AI-End Bc3Ct 20260625 Claude
