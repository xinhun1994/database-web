package com.database.config;

import com.database.enums.UserRole;
import com.database.model.SystemUser;
import com.database.repository.SystemUserRepository;
import com.database.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements ApplicationRunner {
    
    private final SystemUserRepository userRepository;
    private final PasswordUtil passwordUtil;
    
    @Override
    public void run(ApplicationArguments args) throws Exception {
        initializeDefaultAdmin();
    }
    
    private void initializeDefaultAdmin() {
        // 检查是否已存在 admin 用户
        if (userRepository.findByUsername("admin").isPresent()) {
            log.info("默认管理员用户已存在，跳过初始化");
            return;
        }
        
        // 创建默认管理员用户
        SystemUser admin = new SystemUser();
        admin.setUsername("admin");
        admin.setPassword(passwordUtil.encode("admin"));
        admin.setRole(UserRole.ADMIN.name());
        admin.setEnabled(true);
        
        userRepository.save(admin);
        log.info("默认管理员用户创建成功 - 用户名: admin, 密码: admin");
    }
}

