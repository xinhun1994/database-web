package com.database.service.impl;

import com.database.dto.ConnectionGroupDTO;
import com.database.dto.ConnectionGroupDetailDTO;
import com.database.model.ConnectionConfig;
import com.database.model.ConnectionGroup;
import com.database.model.ConnectionGroupRelation;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.ConnectionGroupRelationRepository;
import com.database.repository.ConnectionGroupRepository;
import com.database.service.ConnectionGroupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConnectionGroupServiceImpl implements ConnectionGroupService {
    
    private final ConnectionGroupRepository groupRepository;
    private final ConnectionGroupRelationRepository relationRepository;
    private final ConnectionConfigRepository connectionRepository;
    
    @Override
    @Transactional
    public ConnectionGroup create(ConnectionGroupDTO dto) {
        if (groupRepository.existsByName(dto.getName())) {
            throw new RuntimeException("分组名称已存在: " + dto.getName());
        }
        
        ConnectionGroup group = new ConnectionGroup();
        group.setName(dto.getName());
        group.setDescription(dto.getDescription());
        group = groupRepository.save(group);
        
        // 添加连接关联
        if (dto.getConnectionIds() != null && !dto.getConnectionIds().isEmpty()) {
            addConnections(group.getId(), dto.getConnectionIds());
        }
        
        log.info("创建连接分组: id={}, name={}", group.getId(), group.getName());
        return group;
    }
    
    @Override
    @Transactional
    public ConnectionGroup update(Long id, ConnectionGroupDTO dto) {
        ConnectionGroup group = groupRepository.findById(id)
            .orElseThrow(() -> new RuntimeException("分组不存在: " + id));
        
        // 检查名称是否重复（排除自己）
        if (!group.getName().equals(dto.getName()) && groupRepository.existsByName(dto.getName())) {
            throw new RuntimeException("分组名称已存在: " + dto.getName());
        }
        
        group.setName(dto.getName());
        group.setDescription(dto.getDescription());
        group = groupRepository.save(group);
        
        // 更新连接关联
        if (dto.getConnectionIds() != null) {
            updateConnections(id, dto.getConnectionIds());
        }
        
        log.info("更新连接分组: id={}, name={}", id, group.getName());
        return group;
    }
    
    @Override
    @Transactional
    public void delete(Long id) {
        if (!groupRepository.existsById(id)) {
            throw new RuntimeException("分组不存在: " + id);
        }
        
        // 删除所有关联
        relationRepository.deleteByGroupId(id);
        
        // 删除分组
        groupRepository.deleteById(id);
        
        log.info("删除连接分组: id={}", id);
    }
    
    @Override
    public ConnectionGroup findById(Long id) {
        return groupRepository.findById(id)
            .orElseThrow(() -> new RuntimeException("分组不存在: " + id));
    }
    
    @Override
    public List<ConnectionGroup> findAll() {
        return groupRepository.findAll();
    }
    
    @Override
    public ConnectionGroupDetailDTO getDetail(Long id) {
        ConnectionGroup group = findById(id);
        return convertToDetailDTO(group);
    }
    
    @Override
    public List<ConnectionGroupDetailDTO> findAllDetails() {
        List<ConnectionGroup> groups = findAll();
        return groups.stream()
            .map(this::convertToDetailDTO)
            .collect(Collectors.toList());
    }
    
    @Override
    @Transactional
    public void addConnections(Long groupId, List<Long> connectionIds) {
        // 验证分组存在
        findById(groupId);
        
        for (Long connectionId : connectionIds) {
            // 检查连接是否存在
            if (!connectionRepository.existsById(connectionId)) {
                throw new RuntimeException("连接不存在: " + connectionId);
            }
            
            // 检查关联是否已存在
            if (!relationRepository.existsByGroupIdAndConnectionId(groupId, connectionId)) {
                ConnectionGroupRelation relation = new ConnectionGroupRelation();
                relation.setGroupId(groupId);
                relation.setConnectionId(connectionId);
                relationRepository.save(relation);
            }
        }
        
        log.info("向分组添加连接: groupId={}, connectionIds={}", groupId, connectionIds);
    }
    
    @Override
    @Transactional
    public void removeConnections(Long groupId, List<Long> connectionIds) {
        for (Long connectionId : connectionIds) {
            relationRepository.deleteByGroupIdAndConnectionId(groupId, connectionId);
        }
        
        log.info("从分组移除连接: groupId={}, connectionIds={}", groupId, connectionIds);
    }
    
    @Override
    @Transactional
    public void updateConnections(Long groupId, List<Long> connectionIds) {
        // 删除现有关联
        relationRepository.deleteByGroupId(groupId);
        
        // 添加新关联
        if (connectionIds != null && !connectionIds.isEmpty()) {
            addConnections(groupId, connectionIds);
        }
        
        log.info("更新分组连接: groupId={}, connectionIds={}", groupId, connectionIds);
    }
    
    @Override
    public List<ConnectionGroup> findGroupsByConnectionId(Long connectionId) {
        List<ConnectionGroupRelation> relations = relationRepository.findByConnectionId(connectionId);
        return relations.stream()
            .map(relation -> {
                // 由于是LAZY加载，需要手动获取
                return groupRepository.findById(relation.getGroupId()).orElse(null);
            })
            .filter(group -> group != null)
            .collect(Collectors.toList());
    }
    
    /**
     * 转换为详情DTO
     */
    private ConnectionGroupDetailDTO convertToDetailDTO(ConnectionGroup group) {
        ConnectionGroupDetailDTO dto = new ConnectionGroupDetailDTO();
        dto.setId(group.getId());
        dto.setName(group.getName());
        dto.setDescription(group.getDescription());
        
        // 获取分组的所有连接
        List<ConnectionGroupRelation> relations = relationRepository.findByGroupId(group.getId());
        List<ConnectionGroupDetailDTO.ConnectionInfo> connections = new ArrayList<>();
        
        for (ConnectionGroupRelation relation : relations) {
            ConnectionConfig connection = connectionRepository.findById(relation.getConnectionId())
                .orElse(null);
            if (connection != null) {
                ConnectionGroupDetailDTO.ConnectionInfo info = new ConnectionGroupDetailDTO.ConnectionInfo();
                info.setId(connection.getId());
                info.setName(connection.getName());
                info.setDatabaseType(connection.getDatabaseType());
                info.setHost(connection.getHost());
                info.setPort(connection.getPort());
                info.setDatabase(connection.getDatabase());
                connections.add(info);
            }
        }
        
        dto.setConnections(connections);
        return dto;
    }
}

