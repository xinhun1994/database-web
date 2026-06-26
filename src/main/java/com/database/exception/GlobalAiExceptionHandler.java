package com.database.exception;

import com.database.common.Result;
import com.database.dto.GuardResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import javax.validation.ConstraintViolationException;
import java.util.stream.Collectors;

/**
 * 全局异常处理，统一返回Result结构
 */
@RestControllerAdvice
@Slf4j
public class GlobalAiExceptionHandler {
    
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDeniedException(AccessDeniedException ex) {
        log.warn("权限不足: {}", ex.getMessage());
        Result<Void> body = Result.error(403, "权限不足");
        return ResponseEntity.status(403).body(body);
    }
    
    @ExceptionHandler(AiServiceException.class)
    public ResponseEntity<Result<Void>> handleAiServiceException(AiServiceException ex) {
        log.warn("AI业务异常: {}", ex.getMessage());
        Result<Void> body = Result.error(ex.getStatusCode(), ex.getMessage());
        return ResponseEntity.status(ex.getStatusCode()).body(body);
    }
    
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValidationException(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        if (message.isEmpty()) {
            message = "请求参数不合法";
        }
        Result<Void> body = Result.error(400, message);
        return ResponseEntity.badRequest().body(body);
    }
    
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolationException(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations()
                .stream()
                .map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
                .collect(Collectors.joining("; "));
        Result<Void> body = Result.error(400, message);
        return ResponseEntity.badRequest().body(body);
    }
    
    // @AI-Begin Ge2Ex 20260625 Claude
    @ExceptionHandler(ConfirmRequiredException.class)
    public ResponseEntity<Result<GuardResult>> handleConfirmRequiredException(ConfirmRequiredException ex) {
        log.warn("危险操作需二次确认: {}", ex.getGuardResult().getHitRules());
        Result<GuardResult> body = Result.error(409, ex.getMessage());
        body.setData(ex.getGuardResult());
        return ResponseEntity.status(409).body(body);
    }
    // @AI-End Ge2Ex 20260625 Claude

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Void>> handleIllegalArgumentException(IllegalArgumentException ex) {
        Result<Void> body = Result.error(400, ex.getMessage());
        return ResponseEntity.badRequest().body(body);
    }
    
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Result<Void>> handleRuntimeException(RuntimeException ex) {
        log.error("运行时异常", ex);
        String message = ex.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = "系统繁忙，请稍后重试";
        }
        Result<Void> body = Result.error(500, message);
        return ResponseEntity.status(500).body(body);
    }
    
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleGenericException(Exception ex) {
        log.error("系统异常", ex);
        Result<Void> body = Result.error(500, "系统繁忙，请稍后重试");
        return ResponseEntity.status(500).body(body);
    }
    
    private String formatFieldError(FieldError error) {
        return String.format("%s %s", error.getField(), error.getDefaultMessage());
    }
}

