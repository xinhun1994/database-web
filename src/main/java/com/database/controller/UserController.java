package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.model.SystemUser;
import com.database.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {
    
    private final UserService userService;
    
    // 用户管理：只有管理员可以
    @PostMapping
    @RequireRole({"ADMIN"})
    public Result<SystemUser> save(@Valid @RequestBody SystemUser user) {
        return Result.success(userService.save(user));
    }
    
    @PutMapping("/{id}")
    @RequireRole({"ADMIN"})
    public Result<SystemUser> update(@PathVariable Long id, @Valid @RequestBody SystemUser user) {
        return Result.success(userService.update(id, user));
    }
    
    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN"})
    public Result<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return Result.success(null);
    }
    
    @GetMapping("/{id}")
    @RequireRole({"ADMIN"})
    public Result<SystemUser> findById(@PathVariable Long id) {
        return Result.success(userService.findById(id));
    }
    
    @GetMapping
    @RequireRole({"ADMIN"})
    public Result<List<SystemUser>> findAll() {
        return Result.success(userService.findAll());
    }
}

