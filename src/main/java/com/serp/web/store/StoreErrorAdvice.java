package com.serp.web.store;

import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ConsentRequiredException;
import com.serp.service.TotpRequiredException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** bkz. Faz S / S4a - yalnız Store API: hata gövdesi {message, errorCode}; iç ayrıntı sızdırılmaz. */
@RestControllerAdvice(basePackages = "com.serp.web.store")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class StoreErrorAdvice {

    @ExceptionHandler(StoreException.class)
    public ResponseEntity<Map<String, Object>> store(StoreException e) {
        return body(e.status(), e.code(), e.getMessage());
    }

    @ExceptionHandler(TotpRequiredException.class)
    public ResponseEntity<Map<String, Object>> totp(TotpRequiredException e) {
        return body(HttpStatus.UNAUTHORIZED, "TOTP_REQUIRED", e.getMessage());
    }

    @ExceptionHandler(ConsentRequiredException.class)
    public ResponseEntity<Map<String, Object>> consent(ConsentRequiredException e) {
        return body(HttpStatus.CONFLICT, "CONSENT_REQUIRED", e.getMessage());
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<Map<String, Object>> rule(BusinessRuleViolationException e) {
        return body(HttpStatus.BAD_REQUEST, "INVALID", e.getMessage());
    }

    private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String code, String message) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("message", message);
        m.put("errorCode", code);
        return ResponseEntity.status(status).body(m);
    }
}
