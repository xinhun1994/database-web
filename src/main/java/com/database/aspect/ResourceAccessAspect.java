package com.database.aspect;

import com.database.annotation.RequireResourceAccess;
import com.database.service.AuthorizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

// @AI-Begin Az3As 20260625 Claude
/**
 * 资源级授权切面：对标注 {@link RequireResourceAccess} 的方法/类，校验当前用户对入参连接的权限。
 * 无法从入参解析连接 ID 时放行（该端点不承载连接维度），由其它机制兜底。
 */
@Aspect
@Component
@Slf4j
@RequiredArgsConstructor
public class ResourceAccessAspect {

    private final AuthorizationService authorizationService;

    @Before("@annotation(access)")
    public void checkMethod(JoinPoint jp, RequireResourceAccess access) {
        check(jp, access);
    }

    @Before("@within(access) && !@annotation(com.database.annotation.RequireResourceAccess)")
    public void checkClass(JoinPoint jp, RequireResourceAccess access) {
        check(jp, access);
    }

    private void check(JoinPoint jp, RequireResourceAccess access) {
        Long connectionId = extractConnectionId(jp.getArgs());
        if (connectionId == null) {
            // 该端点未承载连接 ID，无法在此层判定，放行
            return;
        }
        String username = currentUsername();
        if (!authorizationService.canAccess(username, connectionId, access.permission())) {
            throw new AccessDeniedException(
                    "无该连接的 " + access.permission() + " 权限（connectionId=" + connectionId + "）");
        }
    }

    /**
     * 从入参解析连接 ID：优先 DTO 的 getConnectionId()，否则取首个 Long 参数。
     */
    private Long extractConnectionId(Object[] args) {
        if (args == null) {
            return null;
        }
        for (Object arg : args) {
            Long v = invokeGetConnectionId(arg);
            if (v != null) {
                return v;
            }
        }
        for (Object arg : args) {
            if (arg instanceof Long) {
                return (Long) arg;
            }
        }
        return null;
    }

    private Long invokeGetConnectionId(Object target) {
        if (target == null) {
            return null;
        }
        try {
            Method m = target.getClass().getMethod("getConnectionId");
            Object v = m.invoke(target);
            return v instanceof Number ? ((Number) v).longValue() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}
// @AI-End Az3As 20260625 Claude
