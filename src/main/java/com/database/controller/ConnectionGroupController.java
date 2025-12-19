package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.ConnectionGroupDTO;
import com.database.dto.ConnectionGroupDetailDTO;
import com.database.model.ConnectionGroup;
import com.database.service.ConnectionGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/connection-group")
@RequiredArgsConstructor
public class ConnectionGroupController {
    
    private final ConnectionGroupService groupService;
    
    /**
     * 创建分组
     */
    @PostMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionGroup> create(@Valid @RequestBody ConnectionGroupDTO dto) {
        return Result.success(groupService.create(dto));
    }
    
    /**
     * 更新分组
     */
    @PutMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionGroup> update(@PathVariable Long id, @Valid @RequestBody ConnectionGroupDTO dto) {
        return Result.success(groupService.update(id, dto));
    }
    
    /**
     * 删除分组
     */
    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> delete(@PathVariable Long id) {
        groupService.delete(id);
        return Result.success(null);
    }
    
    /**
     * 根据ID查找分组
     */
    @GetMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionGroup> findById(@PathVariable Long id) {
        return Result.success(groupService.findById(id));
    }
    
    /**
     * 获取分组详情（包含连接信息）
     */
    @GetMapping("/{id}/detail")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionGroupDetailDTO> getDetail(@PathVariable Long id) {
        return Result.success(groupService.getDetail(id));
    }
    
    /**
     * 查找所有分组
     */
    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<ConnectionGroup>> findAll() {
        return Result.success(groupService.findAll());
    }
    
    /**
     * 获取所有分组详情
     */
    @GetMapping("/details")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<ConnectionGroupDetailDTO>> findAllDetails() {
        return Result.success(groupService.findAllDetails());
    }
    
    /**
     * 向分组添加连接
     */
    @PostMapping("/{id}/connections")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> addConnections(@PathVariable Long id, @RequestBody List<Long> connectionIds) {
        groupService.addConnections(id, connectionIds);
        return Result.success(null);
    }
    
    /**
     * 从分组移除连接
     */
    @DeleteMapping("/{id}/connections")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> removeConnections(@PathVariable Long id, @RequestBody List<Long> connectionIds) {
        groupService.removeConnections(id, connectionIds);
        return Result.success(null);
    }
    
    /**
     * 更新分组的连接列表
     */
    @PutMapping("/{id}/connections")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> updateConnections(@PathVariable Long id, @RequestBody List<Long> connectionIds) {
        groupService.updateConnections(id, connectionIds);
        return Result.success(null);
    }
    
    /**
     * 获取连接所属的所有分组
     */
    @GetMapping("/by-connection/{connectionId}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<ConnectionGroup>> findGroupsByConnectionId(@PathVariable Long connectionId) {
        return Result.success(groupService.findGroupsByConnectionId(connectionId));
    }
}

