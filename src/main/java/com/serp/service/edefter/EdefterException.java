package com.serp.service.edefter;

import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * bkz. PROGRESS madde 127 - spec §52-53. e-Defter modülünün standart hata modeli:
 * {@code {code, message, details, correlation_id}} gövdesiyle ({@link
 * com.serp.web.GlobalExceptionHandler}). {@code code} spec §53'teki sabit hata kodlarından
 * biridir (PERIOD_ALREADY_LOCKED, INVALID_STATE_TRANSITION, ...).
 */
public class EdefterException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final transient Map<String, Object> details;
    private final String correlationId;

    public EdefterException(String code, HttpStatus status, String message) {
        this(code, status, message, Map.of(), null);
    }

    public EdefterException(String code, HttpStatus status, String message,
            Map<String, Object> details, String correlationId) {
        super(message);
        this.code = code;
        this.status = status;
        this.details = details == null ? Map.of() : details;
        this.correlationId = correlationId;
    }

    public static EdefterException conflict(String code, String message) {
        return new EdefterException(code, HttpStatus.CONFLICT, message);
    }

    public static EdefterException badRequest(String code, String message) {
        return new EdefterException(code, HttpStatus.BAD_REQUEST, message);
    }

    public static EdefterException notFound(String code, String message) {
        return new EdefterException(code, HttpStatus.NOT_FOUND, message);
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public Map<String, Object> getDetails() {
        return details;
    }

    public String getCorrelationId() {
        return correlationId;
    }
}
