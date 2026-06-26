package com.database.exception;

/**
 * 自定义AI服务异常，支持携带HTTP状态码
 */
public class AiServiceException extends RuntimeException {
    
    private final int statusCode;
    private final String errorCode;
    
    public AiServiceException(int statusCode, String message) {
        this(statusCode, message, null, null);
    }
    
    public AiServiceException(int statusCode, String message, Throwable cause) {
        this(statusCode, message, null, cause);
    }
    
    public AiServiceException(int statusCode, String message, String errorCode) {
        this(statusCode, message, errorCode, null);
    }
    
    public AiServiceException(int statusCode, String message, String errorCode, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
        this.errorCode = errorCode;
    }
    
    public int getStatusCode() {
        return statusCode;
    }
    
    public String getErrorCode() {
        return errorCode;
    }
    
    public static AiServiceException badRequest(String message) {
        return new AiServiceException(400, message);
    }
    
    public static AiServiceException notFound(String message) {
        return new AiServiceException(404, message);
    }
    
    public static AiServiceException providerUnavailable(String message) {
        return new AiServiceException(503, message);
    }
    
    public static AiServiceException providerUnavailable(String message, Throwable cause) {
        return new AiServiceException(503, message, null, cause);
    }

    public static AiServiceException rateLimitExceeded(String message) {
        return new AiServiceException(429, message, "RATE_LIMIT_EXCEEDED");
    }
}

