package com.serp.web;

import com.serp.domain.audit.AuditLog;
import com.serp.domain.audit.AuditSeverity;
import com.serp.repository.AuditLogRepository;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.service.AuditLogService;
import com.serp.service.PermissionService;
import com.serp.web.dto.AuditLogDto;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.D - "Denetim İzi ve Güvenlik Hareket Logları (/audit-logs)".
 * Filtreleme bu projenin TÜM diğer liste ekranlarıyla AYNI ilkeyle (bkz. AuditLogRepository
 * sınıf yorumu) istemci tarafında (`DataTable.tsx`) yapılır - burası yalnızca sınırlı
 * (üst 500 satır) ham veriyi döner.
 */
@RestController
public class AuditLogController {

    private final AuditLogRepository auditLogRepository;
    private final AuditLogService auditLogService;
    private final UserRepository userRepository;
    private final PermissionService permissionService;

    public AuditLogController(
            AuditLogRepository auditLogRepository, AuditLogService auditLogService, UserRepository userRepository, PermissionService permissionService) {
        this.auditLogRepository = auditLogRepository;
        this.auditLogService = auditLogService;
        this.userRepository = userRepository;
        this.permissionService = permissionService;
    }

    @GetMapping("/api/audit-logs")
    public List<AuditLogDto> list() {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        return auditLogRepository.findTop500ByCompanyIdOrderByCreatedAtDesc(companyId).stream().map(this::toDto).toList();
    }

    /**
     * bkz. PROGRESS madde 162 FAZ 5 - "Bağlı Belgeler" çekmecesindeki "İşlem Tarihçesi" sekmesi:
     * tek bir belgeye ait audit log'ları döner. Genel `/api/audit-logs`'un aksine (ADMIN/MANAGER
     * şartlı, şirket geneli ham döküm) bu uç kullanıcının ZATEN görebildiği tek bir belgeye
     * kapsamlı olduğundan aynı şirketteki her kimlik doğrulanmış kullanıcıya açıktır -
     * `companyId` filtresiyle şirketler-arası sızıntı engellenir.
     */
    @GetMapping("/api/audit-logs/by-entity")
    public List<AuditLogDto> byEntity(@RequestParam String entity, @RequestParam Long id) {
        Long companyId = CurrentUser.get().companyId();
        return auditLogRepository
                .findTop200ByCompanyIdAndRelatedEntityAndRelatedIdOrderByCreatedAtDesc(companyId, entity, id)
                .stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * bkz. GÖREV bölüm 9.D "Alarm & Takip - Kritik buton tıklamalarında IP/Oturum kaydı" ve
     * "Excel/PDF dışa aktarımlarında kaç satır veri indirildiğinin kaydı" - frontend'in
     * (mevcut sayfalarında değişiklik yapmadan, opsiyonel olarak) çağırabileceği jenerik
     * istemci-taraflı olay kaydı ucu; IP/User-Agent/kullanıcı SUNUCU TARAFINDA, istekten
     * DEĞİL kimlik doğrulanmış bağlamdan çözülür (istemcinin taklit etmesi mümkün değildir).
     */
    @PostMapping("/api/audit-logs/client-event")
    public Map<String, Object> recordClientEvent(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        var user = CurrentUser.get();
        String severityRaw = String.valueOf(body.getOrDefault("severity", "INFO"));
        AuditSeverity severity;
        try {
            severity = AuditSeverity.valueOf(severityRaw);
        } catch (IllegalArgumentException e) {
            severity = AuditSeverity.INFO;
        }
        auditLogService.record(
                severity,
                user.companyId(),
                String.valueOf(body.getOrDefault("eventType", "BUTTON_CLICK")),
                String.valueOf(body.getOrDefault("message", "")),
                (String) body.get("relatedEntity"),
                body.get("relatedId") == null ? null : Long.valueOf(String.valueOf(body.get("relatedId"))),
                user.userId(),
                clientIp(request),
                request.getHeader("User-Agent"),
                String.valueOf(body.getOrDefault("actionType", "BUTTON_CLICK")),
                (String) body.get("module"),
                (String) body.get("page"),
                null,
                null);
        return Map.of("success", true);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private AuditLogDto toDto(AuditLog log) {
        AuditLogDto dto = new AuditLogDto();
        dto.setId(log.getId());
        dto.setSeverity(log.getSeverity() == null ? null : log.getSeverity().name());
        dto.setEventType(log.getEventType());
        dto.setMessage(log.getMessage());
        dto.setRelatedEntity(log.getRelatedEntity());
        dto.setRelatedId(log.getRelatedId());
        dto.setCreatedBy(log.getCreatedBy());
        dto.setCreatedByUsername(log.getCreatedBy() == null ? null : userRepository.findById(log.getCreatedBy()).map(u -> u.getUsername()).orElse(null));
        dto.setCreatedAt(log.getCreatedAt());
        dto.setIpAddress(log.getIpAddress());
        dto.setUserAgent(log.getUserAgent());
        dto.setActionType(log.getActionType());
        dto.setModule(log.getModule());
        dto.setPage(log.getPage());
        dto.setEntityBefore(log.getEntityBefore());
        dto.setEntityAfter(log.getEntityAfter());
        return dto;
    }
}
