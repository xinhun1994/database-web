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
}

