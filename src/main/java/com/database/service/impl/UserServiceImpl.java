package com.database.service.impl;

import com.database.model.SystemUser;
import com.database.repository.SystemUserRepository;
import com.database.service.UserService;
import com.database.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {
    
    private final SystemUserRepository repository;
    private final PasswordUtil passwordUtil;
    
    @Override
    @Transactional
    public SystemUser save(SystemUser user) {
        // 如果密码不是加密格式，则加密
        if (user.getPassword() != null && !user.getPassword().isEmpty()) {
            if (!user.getPassword().startsWith("$2a$") && !user.getPassword().startsWith("$2b$") && !user.getPassword().startsWith("$2y$")) {
                user.setPassword(passwordUtil.encode(user.getPassword()));
            }
        }
        return repository.save(user);
    }
    
    @Override
    @Transactional
    public SystemUser update(Long id, SystemUser user) {
        SystemUser existing = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("用户不存在"));
        existing.setUsername(user.getUsername());
        if (user.getPassword() != null && !user.getPassword().isEmpty()) {
            // 如果密码不是加密格式，则加密
            if (!user.getPassword().startsWith("$2a$") && !user.getPassword().startsWith("$2b$") && !user.getPassword().startsWith("$2y$")) {
                existing.setPassword(passwordUtil.encode(user.getPassword()));
            } else {
                existing.setPassword(user.getPassword());
            }
        }
        existing.setRole(user.getRole());
        existing.setEnabled(user.getEnabled());
        return repository.save(existing);
    }
    
    @Override
    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
    }
    
    @Override
    public SystemUser findById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("用户不存在"));
    }
    
    @Override
    public List<SystemUser> findAll() {
        return repository.findAll();
    }
    
    @Override
    public SystemUser findByUsername(String username) {
        return repository.findByUsername(username)
                .orElse(null);
    }
}

