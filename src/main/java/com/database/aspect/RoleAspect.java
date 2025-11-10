package com.database.aspect;

import com.database.annotation.RequireRole;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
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
        
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new RuntimeException("未认证");
        }
        
        Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
        Collection<String> userRoles = authorities.stream()
                .map(GrantedAuthority::getAuthority)
                .map(auth -> auth.replace("ROLE_", ""))
                .collect(Collectors.toList());
        
        String[] requiredRoles = requireRole.value();
        if (requiredRoles.length == 0) {
            return;
        }
        
        boolean hasRequiredRole = Arrays.stream(requiredRoles)
                .anyMatch(role -> userRoles.contains(role));
        
        if (!hasRequiredRole) {
            throw new RuntimeException("权限不足，需要角色: " + Arrays.toString(requiredRoles));
        }
    }
}

