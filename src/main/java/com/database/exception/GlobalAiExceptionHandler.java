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
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletResponse;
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
        // @AI-Begin Gh7Bz 20260918 Claude
        // 序列化中途失败（Jackson 抛 InvalidDefinitionException 后被包成 HttpMessageConversionException，
        // 属 NestedRuntimeException 即 RuntimeException，会落到这里）时，响应里已经残留了
        // 一段写了一半的 body。必须先把残留内容丢掉，否则 500 的 JSON 会被追加在残body后面，
        // 客户端拿到两段拼接的非法 JSON。
        if (discardPartialBody()) {
            return null;
        }
        // @AI-End Gh7Bz 20260918 Claude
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
        // @AI-Begin Gh9Nc 20260918 Claude
        if (discardPartialBody()) {
            return null;
        }
        // @AI-End Gh9Nc 20260918 Claude
        Result<Void> body = Result.error(500, "系统繁忙，请稍后重试");
        return ResponseEntity.status(500).body(body);
    }

    // @AI-Begin Gh5Yw 20260918 Claude
    /**
     * 丢弃响应中写了一半的残留 body，让本次错误响应保持完整可解析。
     *
     * <p>序列化中途失败时，响应缓冲区里已经留下了半截 JSON（实测此时响应尚未提交，
     * {@code isCommitted()} 为 false，所以直接返回并不管用）；调用 resetBuffer 丢掉这段残留，
     * 再由调用方写入结构完整的错误 JSON。一旦响应确已提交（例如 body 大到写满缓冲区已发出去），
     * 就无从撤回，只能放弃写 body。
     *
     * @return true 表示响应已提交、调用方不应再写任何内容
     */
    private boolean discardPartialBody() {
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return false;
        }
        HttpServletResponse response = attributes.getResponse();
        if (response == null) {
            return false;
        }
        if (response.isCommitted()) {
            return true;
        }
        response.resetBuffer();
        return false;
    }
    // @AI-End Gh5Yw 20260918 Claude

    private String formatFieldError(FieldError error) {
        return String.format("%s %s", error.getField(), error.getDefaultMessage());
    }
}

