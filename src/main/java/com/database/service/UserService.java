package com.database.service;

import com.database.model.SystemUser;

import java.util.List;

public interface UserService {
    SystemUser save(SystemUser user);
    
    SystemUser update(Long id, SystemUser user);
    
    void delete(Long id);
    
    SystemUser findById(Long id);
    
    List<SystemUser> findAll();
    
    SystemUser findByUsername(String username);
}

