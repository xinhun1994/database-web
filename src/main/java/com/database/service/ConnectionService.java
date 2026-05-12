package com.database.service;

import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.model.ConnectionConfig;

import java.util.List;

public interface ConnectionService {
    ConnectionConfig save(ConnectionDTO dto);
    
    ConnectionConfig update(Long id, ConnectionDTO dto);
    
    void delete(Long id);
    
    ConnectionConfig findById(Long id);
    
    List<ConnectionConfig> findAll();
    
    ConnectionTestResult testConnection(ConnectionDTO dto);

    /**
     * 将持久化实体转为 DTO（含 dynamicParams 解析）
     */
    ConnectionDTO convertEntityToDto(ConnectionConfig config);
}

