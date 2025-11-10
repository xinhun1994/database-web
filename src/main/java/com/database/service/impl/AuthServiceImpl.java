package com.database.service.impl;

import com.database.dto.ChangePasswordDTO;
import com.database.dto.LoginDTO;
import com.database.dto.LoginResponseDTO;
import com.database.dto.UserInfoDTO;
import com.database.model.SystemUser;
import com.database.repository.SystemUserRepository;
import com.database.service.AuthService;
import com.database.util.JwtUtil;
import com.database.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {
    
    private final SystemUserRepository userRepository;
    private final JwtUtil jwtUtil;
    private final PasswordUtil passwordUtil;
    
    @Override
    @Transactional
    public LoginResponseDTO login(LoginDTO loginDTO) {
        SystemUser user = userRepository.findByUsername(loginDTO.getUsername())
                .orElseThrow(() -> new RuntimeException("用户名或密码错误"));
        
        if (!user.getEnabled()) {
            throw new RuntimeException("用户已被禁用");
        }
        
        // 检查密码（支持旧密码和新加密密码）
        boolean passwordMatches = false;
        if (user.getPassword().startsWith("$2a$") || user.getPassword().startsWith("$2b$") || user.getPassword().startsWith("$2y$")) {
            // BCrypt 加密的密码
            passwordMatches = passwordUtil.matches(loginDTO.getPassword(), user.getPassword());
        } else {
            // 旧密码（明文），直接比较
            passwordMatches = user.getPassword().equals(loginDTO.getPassword());
            // 如果匹配，更新为加密密码
            if (passwordMatches) {
                user.setPassword(passwordUtil.encode(loginDTO.getPassword()));
                userRepository.save(user);
            }
        }
        
        if (!passwordMatches) {
            throw new RuntimeException("用户名或密码错误");
        }
        
        String token = jwtUtil.generateToken(user.getUsername(), user.getRole());
        
        return new LoginResponseDTO(token, user.getUsername(), user.getRole(), user.getId());
    }
    
    @Override
    public UserInfoDTO getCurrentUserInfo(String token) {
        if (token == null || !token.startsWith("Bearer ")) {
            throw new RuntimeException("无效的token");
        }
        
        String jwtToken = token.substring(7);
        if (!jwtUtil.validateToken(jwtToken)) {
            throw new RuntimeException("token已过期或无效");
        }
        
        String username = jwtUtil.getUsernameFromToken(jwtToken);
        SystemUser user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("用户不存在"));
        
        return new UserInfoDTO(user.getId(), user.getUsername(), user.getRole(), user.getEnabled());
    }
    
    @Override
    public void logout(String token) {
        // JWT 是无状态的，这里可以记录 token 到黑名单（可选）
        // 简单实现：直接返回成功
    }
    
    @Override
    @Transactional
    public void changePassword(String token, ChangePasswordDTO changePasswordDTO) {
        if (token == null || !token.startsWith("Bearer ")) {
            throw new RuntimeException("无效的token");
        }
        
        String jwtToken = token.substring(7);
        if (!jwtUtil.validateToken(jwtToken)) {
            throw new RuntimeException("token已过期或无效");
        }
        
        String username = jwtUtil.getUsernameFromToken(jwtToken);
        SystemUser user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("用户不存在"));
        
        // 验证旧密码
        boolean passwordMatches = false;
        if (user.getPassword().startsWith("$2a$") || user.getPassword().startsWith("$2b$") || user.getPassword().startsWith("$2y$")) {
            // BCrypt 加密的密码
            passwordMatches = passwordUtil.matches(changePasswordDTO.getOldPassword(), user.getPassword());
        } else {
            // 旧密码（明文），直接比较
            passwordMatches = user.getPassword().equals(changePasswordDTO.getOldPassword());
        }
        
        if (!passwordMatches) {
            throw new RuntimeException("旧密码错误");
        }
        
        // 更新为新密码
        user.setPassword(passwordUtil.encode(changePasswordDTO.getNewPassword()));
        userRepository.save(user);
    }
}

