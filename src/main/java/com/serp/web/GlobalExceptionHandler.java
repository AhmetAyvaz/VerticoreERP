package com.serp.web;

import com.serp.security.InvalidCredentialsException;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DeleteBlockedException;
import com.serp.service.DeleteNeedsConfirmationException;
import com.serp.service.ForbiddenOperationException;
import com.serp.service.NeedsConfirmationException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Servis katmanindaki dogrulama/durum hatalarini temiz JSON yanitlarina
 * cevirir (500 yerine). Sondaki genel {@code Exception} yakalayicisi
 * kritik onemdedir: bu olmadan yakalanmamis herhangi bir istisna Spring
 * Boot'un varsayilan /error yoluna dusuyor, bu yol SecurityConfig'te
 * permitAll degil ve JWT filtresi ERROR dispatch'inde calismadigi icin
 * gercek 500 hatasi yanlislikla 401 "Unauthorized" olarak goruluyordu
 * (bkz. SS15 ek gorev 16 dogrulamasi sirasinda bulunan gercek hata).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ForbiddenOperationException.class)
    public ResponseEntity<Object> handleForbiddenOperation(ForbiddenOperationException ex) {
        return body(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<Object> handleInvalidCredentials(InvalidCredentialsException ex) {
        return body(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(com.serp.security.WebhookAuthException.class)
    public ResponseEntity<Object> handleWebhookAuth(com.serp.security.WebhookAuthException ex) {
        return body(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<Object> handleBusinessRuleViolation(BusinessRuleViolationException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * bkz. PROGRESS madde 129 BUG-5 - Sipariş (SalesOrder/PurchaseOrder + kalemleri) üzerinde
     * {@code @Version} optimistic locking. İki eşzamanlı yazım (güncelleme veya İrsaliye/Fatura
     * dönüşümü) çarpıştığında ikinci commit bu istisnayı fırlatır; işlem TAMAMEN rollback olur
     * (kısmi miktar/rezervasyon değişikliği kalıcı OLMAZ). Kullanıcıya 409 + "yeniden dene".
     */
    @ExceptionHandler({
        org.springframework.orm.ObjectOptimisticLockingFailureException.class,
        jakarta.persistence.OptimisticLockException.class
    })
    public ResponseEntity<Object> handleOptimisticLock(Exception ex) {
        log.warn("Optimistic lock çatışması: {}", ex.getMessage());
        return body(
                HttpStatus.CONFLICT,
                "Bu belge siz düzenlerken başka bir işlem tarafından değiştirildi. "
                        + "Lütfen sayfayı yenileyip işlemi tekrar deneyin.",
                Map.of("errorCode", "OPTIMISTIC_LOCK"));
    }

    /** bkz. PROGRESS madde 126 - Pricing Engine çözümleme hataları (spec §4.1). */
    @ExceptionHandler(com.serp.service.pricing.PricingResolutionException.class)
    public ResponseEntity<Object> handlePricingResolution(com.serp.service.pricing.PricingResolutionException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage(), Map.of("errorCode", ex.getCode().name()));
    }

    /** bkz. PROGRESS madde 126 FAZ 2 - birim dönüşümü çözülemedi. */
    @ExceptionHandler(com.serp.service.pricing.UnitConversionException.class)
    public ResponseEntity<Object> handleUnitConversion(com.serp.service.pricing.UnitConversionException ex) {
        return body(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** bkz. PROGRESS madde 127 - e-Defter standart hata modeli (spec §52-53):
     * {@code {code, message, details, correlation_id, timestamp, status}}. */
    @ExceptionHandler(com.serp.service.edefter.EdefterException.class)
    public ResponseEntity<Object> handleEdefter(com.serp.service.edefter.EdefterException ex) {
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("timestamp", LocalDateTime.now());
        payload.put("status", ex.getStatus().value());
        payload.put("code", ex.getCode());
        payload.put("message", ex.getMessage());
        payload.put("details", ex.getDetails());
        payload.put("correlation_id", ex.getCorrelationId());
        return ResponseEntity.status(ex.getStatus()).body(payload);
    }

    @ExceptionHandler(DeleteBlockedException.class)
    public ResponseEntity<Object> handleDeleteBlocked(DeleteBlockedException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage(), Map.of("blocked", true));
    }

    @ExceptionHandler(DeleteNeedsConfirmationException.class)
    public ResponseEntity<Object> handleDeleteNeedsConfirmation(DeleteNeedsConfirmationException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage(), Map.of("needsConfirmation", true));
    }

    /** bkz. PROGRESS madde 162 FAZ 8 - DeleteNeedsConfirmationException ile AYNI 409 gövdesi,
     * silme dışındaki WARN_AND_ALLOW-tarzı eylemler için (örn. mükerrer belge no ile fatura
     * oluşturma). */
    @ExceptionHandler(NeedsConfirmationException.class)
    public ResponseEntity<Object> handleNeedsConfirmation(NeedsConfirmationException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage(), Map.of("needsConfirmation", true));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Object> handleIllegalState(IllegalStateException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Object> handleIllegalArgument(IllegalArgumentException ex) {
        return body(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /**
     * bkz. GÖREV bölüm 3.C.3 (madde 47) doğrulaması sırasında bulunan gerçek bir hata:
     * {@code ResponseStatusException} (orn. JournalEntryController'ın "en az 2 satır"/"borç-alacak
     * eşit değil" 400'leri - bu ÖNCEDEN de var olan bir desendi, sadece hiç canlı test
     * edilmemişti) için özel bir handler YOKTU - aşağıdaki genel `Exception` yakalayıcısına
     * düşüp kendi 400/409 durumu yerine hep 500 dönüyordu. `getStatusCode()`/`getReason()` ile
     * exception'ın KENDİ taşıdığı durumu/mesajı kullanılır.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Object> handleResponseStatus(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        return body(status != null ? status : HttpStatus.BAD_REQUEST, ex.getReason() != null ? ex.getReason() : ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        // bkz. PROGRESS madde 115 QA bulgusu (FINDING-6) - alan sınırından uzun metin (SQLState
        // 22001 / "value too long") jenerik "veri bütünlüğü" mesajıyla anlaşılmaz kalıyordu.
        String root = rootMessage(ex).toLowerCase(java.util.Locale.ROOT);
        if (root.contains("value too long") || root.contains("22001")) {
            return body(HttpStatus.BAD_REQUEST,
                    "Girdiğiniz bir metin alanı izin verilen uzunluğu aşıyor. Lütfen daha kısa bir değer girin.");
        }
        return body(HttpStatus.BAD_REQUEST, "Veri butunlugu ihlali: eksik zorunlu alan ya da tekil kisit catismasi");
    }

    private static String rootMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage() != null ? cur.getMessage() : "";
    }

    /**
     * bkz. PROGRESS madde 115 QA bulgusu (FINDING-19) - Spring MVC'nin çatı-seviyesi
     * yönlendirme istisnaları ({@code NoResourceFoundException} = rota yok,
     * {@code HttpRequestMethodNotSupportedException} = yanlış HTTP metodu) aşağıdaki genel
     * {@code Exception} yakalayıcısına düşüp 500 + "Beklenmeyen hata" logu üretiyordu.
     * Bunlar istemci hatası; doğru durum kodlarıyla döndürülür ve ERROR seviyesinde
     * loglanmaz.
     */
    @ExceptionHandler({NoResourceFoundException.class})
    public ResponseEntity<Object> handleNotFound(Exception ex) {
        return body(HttpStatus.NOT_FOUND, "İstenen kaynak bulunamadı.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Object> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return body(HttpStatus.METHOD_NOT_ALLOWED, "Bu uç nokta '" + ex.getMethod() + "' metodunu desteklemiyor.");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Object> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return body(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Desteklenmeyen içerik tipi.");
    }

    /**
     * bkz. PROGRESS madde 115 QA bulgusu (FINDING-22) - okunamayan/hatalı biçimli istek gövdesi
     * (ör. tarih alanına "not-a-date", sayı alanına metin) {@code HttpMessageNotReadableException}
     * fırlatır; handler yoktu, 500 + ERROR log üretiyordu. İstemci hatası → 400.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Object> handleNotReadable(HttpMessageNotReadableException ex) {
        // bkz. test.md MUH-04 - geçersiz bir enum değeri (ör. yanlış yazılmış bir durum/tip kodu)
        // gönderildiğinde bu istisna hangi ALANIN ve hangi GEÇERLİ değerlerin beklendiğini hiç
        // söylemiyordu - istemci sadece jenerik "biçim hatalı" mesajı görüyordu.
        Throwable cause = ex.getCause();
        if (cause instanceof com.fasterxml.jackson.databind.exc.InvalidFormatException ife
                && ife.getTargetType() != null && ife.getTargetType().isEnum()) {
            String field = ife.getPath().isEmpty() ? "?" : ife.getPath().get(ife.getPath().size() - 1).getFieldName();
            String validValues = java.util.Arrays.stream(ife.getTargetType().getEnumConstants())
                    .map(Object::toString)
                    .collect(java.util.stream.Collectors.joining(", "));
            return body(HttpStatus.BAD_REQUEST,
                    "'" + field + "' alanı için geçersiz değer: '" + ife.getValue() + "'. Geçerli değerler: " + validValues + ".");
        }
        return body(HttpStatus.BAD_REQUEST, "İstek gövdesi okunamadı: alan tipleri veya JSON biçimi hatalı olabilir.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleValidation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .orElse("Doğrulama hatası");
        return body(HttpStatus.BAD_REQUEST, msg);
    }

    /**
     * bkz. test.md KAT-MUHASEBE-06 - zorunlu bir {@code @RequestParam} olmadan çağrılan uç
     * (ör. {@code /api/accounting/reports/ledger} accountCode'suz) ya da param tip uyuşmazlığı
     * (ör. sayı beklenen yere metin), handler yokluğunda genel {@code Exception} yakalayıcısına
     * düşüp 500 + ERROR log üretiyordu. İstemci hatası → 400.
     */
    @ExceptionHandler({
        org.springframework.web.bind.MissingServletRequestParameterException.class,
        org.springframework.web.bind.MissingRequestHeaderException.class,
        org.springframework.web.bind.ServletRequestBindingException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
        org.springframework.web.bind.MissingPathVariableException.class
    })
    public ResponseEntity<Object> handleBadRequestParam(Exception ex) {
        String msg;
        if (ex instanceof org.springframework.web.bind.MissingServletRequestParameterException m) {
            msg = "Zorunlu istek parametresi eksik: '" + m.getParameterName() + "'.";
        } else if (ex instanceof org.springframework.web.method.annotation.MethodArgumentTypeMismatchException m) {
            msg = "İstek parametresi '" + m.getName() + "' beklenen tipe dönüştürülemedi.";
        } else {
            msg = "İstek parametreleri geçersiz veya eksik.";
        }
        return body(HttpStatus.BAD_REQUEST, msg);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex) {
        log.error("Beklenmeyen hata", ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir sunucu hatasi olustu");
    }

    private ResponseEntity<Object> body(HttpStatus status, String message) {
        return body(status, message, Map.of());
    }

    private ResponseEntity<Object> body(HttpStatus status, String message, Map<String, Object> extra) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("timestamp", LocalDateTime.now());
        payload.put("status", status.value());
        payload.put("error", status.getReasonPhrase());
        payload.put("message", message);
        payload.putAll(extra);
        return ResponseEntity.status(status).body(payload);
    }
}
