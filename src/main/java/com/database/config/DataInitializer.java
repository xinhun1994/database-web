package com.database.config;

import com.database.enums.UserRole;
import com.database.model.SystemUser;
import com.database.repository.SystemUserRepository;
import com.database.util.Md5Util;
import com.database.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements ApplicationRunner {

    private final SystemUserRepository userRepository;
    private final PasswordUtil passwordUtil;

    @Value("${app.default-users.query.username:query}")
    private String defaultQueryUsername;

    @Value("${app.default-users.query.password:query}")
    private String defaultQueryPassword;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        initializeDefaultAdmin();
        initializeDefaultQueryUser();
    }

    private void initializeDefaultAdmin() {
        String adminPlain = "admin";
        String adminMd5 = Md5Util.md5Hex(adminPlain);
        userRepository.findByUsername("admin").ifPresentOrElse(
                existing -> {
                    // 仅当当前密码仍是默认明文时，迁移为 MD5 格式，避免覆盖已修改的密码
                    if (passwordUtil.matches(adminPlain, existing.getPassword())) {
                        existing.setPassword(passwordUtil.encode(adminMd5));
                        userRepository.save(existing);
                        log.info("已更新默认管理员密码为 MD5 传输格式");
                    }
                },
                () -> {
                    SystemUser admin = new SystemUser();
                    admin.setUsername("admin");
                    admin.setPassword(passwordUtil.encode(adminMd5));
                    admin.setRole(UserRole.ADMIN.name());
                    admin.setEnabled(true);
                    userRepository.save(admin);
                    log.info("默认管理员用户创建成功 - 用户名: admin, 密码: admin（前端传输前请做 MD5）");
                }
        );
    }

    /**
     * 默认查询用户：可创建数据源、执行 SQL 查询、汇总查询、查看数据库对象（无执行更新/批量执行等权限）。
     */
    private void initializeDefaultQueryUser() {
        if (defaultQueryUsername == null || defaultQueryUsername.isBlank()) {
            return;
        }
        String queryPlain = defaultQueryPassword != null ? defaultQueryPassword : "query";
        String queryMd5 = Md5Util.md5Hex(queryPlain);
        userRepository.findByUsername(defaultQueryUsername).ifPresentOrElse(
                existing -> {
                    if (passwordUtil.matches(queryPlain, existing.getPassword())) {
                        existing.setPassword(passwordUtil.encode(queryMd5));
                        userRepository.save(existing);
                        log.info("已更新默认查询用户密码为 MD5 传输格式: {}", defaultQueryUsername);
                    }
                },
                () -> {
                    SystemUser queryUser = new SystemUser();
                    queryUser.setUsername(defaultQueryUsername);
                    queryUser.setPassword(passwordUtil.encode(queryMd5));
                    queryUser.setRole(UserRole.QUERY.name());
                    queryUser.setEnabled(true);
                    userRepository.save(queryUser);
                    log.info("默认查询用户创建成功 - 用户名: {}, 密码: {} (前端传输前请做 MD5)", defaultQueryUsername, defaultQueryPassword);
                }
        );
    }
}

