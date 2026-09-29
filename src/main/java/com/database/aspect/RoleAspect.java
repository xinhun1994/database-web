package com.database.aspect;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.config.AIConfig;
import com.database.service.ai.AIGovernanceService;
// @AI-Begin p2Wm6 20260929 Claude Code
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
// @AI-End p2Wm6 20260929 Claude Code
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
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
@RequiredArgsConstructor
public class RoleAspect {

    private final AIGovernanceService aiGovernanceService;
    private final AIConfig aiConfig;
    // @AI-Begin p2Wm6 20260929 Claude Code
    private final LLMProviderResolver llmProviderResolver;
    // @AI-End p2Wm6 20260929 Claude Code

    @Before("@annotation(requireRole)")
    public void checkMethodRole(JoinPoint joinPoint, RequireRole requireRole) {
        checkRole(requireRole);
    }

    @Before("@within(requireRole) && !@annotation(com.database.annotation.RequireRole)")
    public void checkClassRole(JoinPoint joinPoint, RequireRole requireRole) {
        checkRole(requireRole);
    }

    @Around("@within(com.database.annotation.AIEndpoint) || @annotation(com.database.annotation.AIEndpoint)")
    public Object governAIEndpoint(ProceedingJoinPoint joinPoint) throws Throwable {
        AIEndpoint endpoint = resolveAIEndpoint(joinPoint);
        String requestType = endpoint != null ? endpoint.value() : "UNKNOWN";
        aiGovernanceService.checkRateLimit();

        long start = System.currentTimeMillis();
        Object requestBody = joinPoint.getArgs().length > 0 ? joinPoint.getArgs()[0] : null;
        try {
            Object result = joinPoint.proceed();
            aiGovernanceService.logRequest(
                    requestType,
                    requestBody,
                    result,
                    // @AI-Begin p2Wm6 20260929 Claude Code
                    resolveProviderName(),
                    // @AI-End p2Wm6 20260929 Claude Code
                    System.currentTimeMillis() - start,
                    true,
                    null
            );
            return result;
        } catch (Throwable ex) {
            aiGovernanceService.logRequest(
                    requestType,
                    requestBody,
                    null,
                    // @AI-Begin p2Wm6 20260929 Claude Code
                    resolveProviderName(),
                    // @AI-End p2Wm6 20260929 Claude Code
                    System.currentTimeMillis() - start,
                    false,
                    ex.getMessage()
            );
            throw ex;
        }
    }

    // @AI-Begin p2Wm6 20260929 Claude Code
    /** 记录真正服务本次请求的条目 id，而非配置里的默认值（多 Provider 下二者可能不同） */
    private String resolveProviderName() {
        LLMProvider provider = llmProviderResolver.getAvailableProvider();
        return provider != null ? StringUtils.defaultIfBlank(provider.getName(), aiConfig.getDefaultProvider())
                : aiConfig.getDefaultProvider();
    }
    // @AI-End p2Wm6 20260929 Claude Code

    private AIEndpoint resolveAIEndpoint(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        AIEndpoint methodAnnotation = signature.getMethod().getAnnotation(AIEndpoint.class);
        if (methodAnnotation != null) {
            return methodAnnotation;
        }
        return joinPoint.getTarget().getClass().getAnnotation(AIEndpoint.class);
    }

    private void checkRole(RequireRole requireRole) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("未认证");
        }

        String[] requiredRoles = requireRole.value();
        if (requiredRoles.length == 0) {
            return;
        }

        Collection<String> userRoles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());

        boolean hasRequiredRole = Arrays.stream(requiredRoles)
                .anyMatch(role -> userRoles.contains("ROLE_" + role));

        if (!hasRequiredRole) {
            throw new AccessDeniedException(
                    "权限不足，当前角色: " + userRoles + ", 需要角色: " + Arrays.toString(requiredRoles));
        }
    }
}
