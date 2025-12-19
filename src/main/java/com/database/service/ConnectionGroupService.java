package com.database.service;

import com.database.dto.ConnectionGroupDTO;
import com.database.dto.ConnectionGroupDetailDTO;
import com.database.model.ConnectionGroup;

import java.util.List;

public interface ConnectionGroupService {
    /**
     * 创建分组
     */
    ConnectionGroup create(ConnectionGroupDTO dto);
    
    /**
     * 更新分组
     */
    ConnectionGroup update(Long id, ConnectionGroupDTO dto);
    
    /**
     * 删除分组
     */
    void delete(Long id);
    
    /**
     * 根据ID查找分组
     */
    ConnectionGroup findById(Long id);
    
    /**
     * 查找所有分组
     */
    List<ConnectionGroup> findAll();
    
    /**
     * 获取分组详情（包含连接信息）
     */
    ConnectionGroupDetailDTO getDetail(Long id);
    
    /**
     * 获取所有分组详情
     */
    List<ConnectionGroupDetailDTO> findAllDetails();
    
    /**
     * 向分组添加连接
     */
    void addConnections(Long groupId, List<Long> connectionIds);
    
    /**
     * 从分组移除连接
     */
    void removeConnections(Long groupId, List<Long> connectionIds);
    
    /**
     * 更新分组的连接列表
     */
    void updateConnections(Long groupId, List<Long> connectionIds);
    
    /**
     * 获取连接所属的所有分组
     */
    List<ConnectionGroup> findGroupsByConnectionId(Long connectionId);
}

