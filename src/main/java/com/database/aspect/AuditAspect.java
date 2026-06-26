package com.database.aspect;

import com.database.annotation.Audited;
import com.database.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

// @AI-Begin Au6As 20260625 Claude
/**
 * 审计切面：对 {@link Audited} 方法无侵入采集，成功/异常均落审计。
 * Order 晚于鉴权切面（RoleAspect 默认 Order），确保越权请求不产生业务审计。
 */
@Aspect
@Component
@Slf4j
@RequiredArgsConstructor
@Order(100)
public class AuditAspect {

    private final AuditService auditService;

    @Around("@annotation(audited)")
    public Object record(ProceedingJoinPoint jp, Audited audited) throws Throwable {
        try {
            Object result = jp.proceed();
            auditService.save(audited.action(), jp.getArgs(), result, true, null);
            return result;
        } catch (Throwable ex) {
            auditService.save(audited.action(), jp.getArgs(), null, false, ex.getMessage());
            throw ex;
        }
    }
}
// @AI-End Au6As 20260625 Claude
