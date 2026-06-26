package com.database.aspect;

import com.database.annotation.Audited;
import com.database.service.AuditService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// @AI-Begin Ad8Tt 20260625 Claude
/**
 * {@link AuditAspect} 单测：成功与异常均落审计。
 */
class AuditAspectTest {

    private AuditService auditService;
    private AuditAspect aspect;
    private Audited audited;

    @BeforeEach
    void setUp() {
        auditService = mock(AuditService.class);
        aspect = new AuditAspect(auditService);
        audited = mock(Audited.class);
        when(audited.action()).thenReturn("WRITE_SQL");
    }

    @Test
    void recordsSuccess() throws Throwable {
        ProceedingJoinPoint jp = mock(ProceedingJoinPoint.class);
        Object[] args = new Object[]{"arg"};
        when(jp.getArgs()).thenReturn(args);
        when(jp.proceed()).thenReturn(42);

        Object result = aspect.record(jp, audited);

        assertEquals(42, result);
        verify(auditService).save("WRITE_SQL", args, 42, true, null);
    }

    @Test
    void recordsFailureAndRethrows() throws Throwable {
        ProceedingJoinPoint jp = mock(ProceedingJoinPoint.class);
        Object[] args = new Object[]{"arg"};
        when(jp.getArgs()).thenReturn(args);
        when(jp.proceed()).thenThrow(new RuntimeException("boom"));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> aspect.record(jp, audited));
        assertEquals("boom", ex.getMessage());
        verify(auditService).save("WRITE_SQL", args, null, false, "boom");
    }
}
// @AI-End Ad8Tt 20260625 Claude
