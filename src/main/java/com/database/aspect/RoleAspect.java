package com.database.aspect;

import com.database.annotation.RequireRole;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collection;
import java.util.stream.Collectors;

@Aspect
@Component
@Slf4j
public class RoleAspect {
    
    @Before("@annotation(requireRole)")
    public void checkRole(JoinPoint joinPoint, RequireRole requireRole) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        
        log.debug("RoleAspect 检查 - 用户: {}, 认证: {}, 需要角色: {}", 
                authentication != null ? authentication.getName() : "null",
                authentication != null ? authentication.isAuthenticated() : false,
                Arrays.toString(requireRole.value()));
        
        if (authentication == null) {
            log.warn("用户未认证");
            throw new AccessDeniedException("未认证");
        }
        
        if (!authentication.isAuthenticated()) {
            log.warn("用户未认证 (isAuthenticated=false)");
            throw new AccessDeniedException("未认证");
        }
        
        Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
        Collection<String> userRoles = authorities.stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());
        
        log.debug("用户拥有的权限: {}", userRoles);
        
        String[] requiredRoles = requireRole.value();
        if (requiredRoles.length == 0) {
            return;
        }
        
        boolean hasRequiredRole = Arrays.stream(requiredRoles)
                .anyMatch(role -> userRoles.contains("ROLE_" + role));
        
        if (!hasRequiredRole) {
            String msg = "权限不足，当前角色: " + userRoles + ", 需要角色: " + Arrays.toString(requiredRoles);
            log.warn(msg);
            throw new AccessDeniedException(msg);
        }
        
        log.debug("权限检查通过");
    }
}

