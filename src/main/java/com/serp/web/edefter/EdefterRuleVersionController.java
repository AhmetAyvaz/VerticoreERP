package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterRuleVersion;
import com.serp.domain.user.User;
import com.serp.repository.UserRepository;
import com.serp.repository.edefter.EdefterRuleVersionRepository;
import com.serp.security.CurrentUser;
import com.serp.service.PermissionService;
import com.serp.service.UserPermissionService;
import com.serp.service.edefter.EdefterException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. kullanıcı talebi ("kanunen bir şey değiştiğinde manuel değiştirmeler yapılabilmesi").
 * {@code edefter_rule_versions} (GİB'in deadline/dosya boyutu/saklama süresi/XSD sürümü gibi
 * değerlerinin versiyonlu, tarihe-göre-geçerli kaynağı - spec §1.1/§36/§64/§67) daha önce
 * yalnızca SQL/migration ile yönetilebiliyordu; bu ekran/uç nokta onu yetkili bir kullanıcıya açar.
 *
 * <p><b>Küresel (tüm şirketleri etkileyen, {@code company_id=NULL}) bir kural eklemek/değiştirmek
 * PLATFORM ADMIN gerektirir</b> (bkz. {@link com.serp.web.PlatformAdminController} ile AYNI ilke) -
 * bir şirketin kendi yetkilisi başka şirketleri de etkileyecek bir yasal parametreyi
 * değiştiremez. Şirkete özel (override) bir kural eklemek yalnızca {@code EDEFTER.ADMIN} ister.
 *
 * <p>Kayıtlar HİÇBİR ZAMAN silinmez/üzerine yazılmaz (append-only, spec §1.1 ile AYNI ilke) -
 * "değiştirme" yeni bir versiyon EKLEMEK demektir (eski kayıt geçmiş dönemler için geçerli
 * kalmaya devam eder); {@code deactivate} yalnızca {@code is_active=false} yapar, satırı silmez.
 */
@RestController
@RequestMapping("/api/v1/edefter/rule-versions")
public class EdefterRuleVersionController {

    private final EdefterRuleVersionRepository repository;
    private final UserPermissionService userPermissionService;
    private final UserRepository userRepository;
    private final PermissionService permissionService;

    public EdefterRuleVersionController(
            EdefterRuleVersionRepository repository,
            UserPermissionService userPermissionService,
            UserRepository userRepository,
            PermissionService permissionService) {
        this.repository = repository;
        this.userPermissionService = userPermissionService;
        this.userRepository = userRepository;
        this.permissionService = permissionService;
    }

    public record RuleVersionDto(Long id, Long companyId, String ruleCode, String version,
            LocalDate effectiveFrom, LocalDate effectiveTo, String valueJson, String sourceReference,
            Boolean isActive, LocalDateTime createdAt) {
        static RuleVersionDto of(EdefterRuleVersion r) {
            return new RuleVersionDto(r.getId(), r.getCompanyId(), r.getRuleCode(), r.getVersion(),
                    r.getEffectiveFrom(), r.getEffectiveTo(), r.getValueJson(), r.getSourceReference(),
                    r.getIsActive(), r.getCreatedAt());
        }
    }

    public record CreateRuleVersionRequest(boolean global, String ruleCode, String version,
            LocalDate effectiveFrom, LocalDate effectiveTo, String valueJson, String sourceReference) {}

    /** Bu şirket için geçerli olabilecek TÜM kural satırları (kendi override'ları + küresel),
     * kural koduna göre gruplu görülebilsin diye {@code ruleCode, effectiveFrom} sırasıyla döner. */
    @GetMapping
    public List<RuleVersionDto> list() {
        // Okuma "e-Defter Kural Parametreleri" ekran izniyle (RbacGuardInterceptor); ekleme/pasife alma EDEFTER.ADMIN ister.
        var u = CurrentUser.get();
        return repository.findAll().stream()
                .filter(r -> r.getCompanyId() == null || r.getCompanyId().equals(u.companyId()))
                .sorted(Comparator.comparing(EdefterRuleVersion::getRuleCode)
                        .thenComparing(EdefterRuleVersion::getEffectiveFrom))
                .map(RuleVersionDto::of)
                .toList();
    }

    /** Yeni bir kural VERSİYONU ekler (spec §1.1 - append-only, mevcut satırlar DEĞİŞMEZ).
     * {@code global=true} ise PLATFORM ADMIN gerektirir ve tüm şirketleri etkiler; aksi halde
     * yalnızca çağıranın kendi şirketine özel bir override satırı ({@code company_id} = çağıranın
     * şirketi) eklenir. */
    @PostMapping
    public RuleVersionDto create(@RequestBody CreateRuleVersionRequest req) {
        var u = CurrentUser.get();
        if (req.ruleCode() == null || req.ruleCode().isBlank()) {
            throw EdefterException.badRequest("MISSING_FIELD", "ruleCode zorunludur.");
        }
        if (req.version() == null || req.version().isBlank()) {
            throw EdefterException.badRequest("MISSING_FIELD", "version zorunludur.");
        }
        if (req.effectiveFrom() == null) {
            throw EdefterException.badRequest("MISSING_FIELD", "effectiveFrom zorunludur.");
        }
        if (req.valueJson() == null || req.valueJson().isBlank()) {
            throw EdefterException.badRequest("MISSING_FIELD", "valueJson zorunludur.");
        }
        if (req.sourceReference() == null || req.sourceReference().isBlank()) {
            throw EdefterException.badRequest("MISSING_FIELD",
                    "sourceReference zorunludur (hangi GİB duyurusuna/tebliğe dayandığı - denetlenebilirlik için).");
        }
        Long companyId;
        if (req.global()) {
            User user = userRepository.findById(u.userId()).orElseThrow();
            permissionService.requirePlatformAdmin(user.getIsPlatformAdmin());
            companyId = null;
        } else {
            requireAdmin(u.userId());
            companyId = u.companyId();
        }

        EdefterRuleVersion r = new EdefterRuleVersion();
        r.setCompanyId(companyId);
        r.setRuleCode(req.ruleCode().trim().toUpperCase());
        r.setVersion(req.version().trim());
        r.setEffectiveFrom(req.effectiveFrom());
        r.setEffectiveTo(req.effectiveTo());
        r.setValueJson(req.valueJson());
        r.setSourceReference(req.sourceReference().trim());
        r.setIsActive(true);
        return RuleVersionDto.of(repository.save(r));
    }

    /** Bir kural satırını pasife alır (SİLMEZ - spec §1.1 append-only ilkesi). Küresel bir
     * satırı pasife almak da PLATFORM ADMIN gerektirir. */
    @PutMapping("/{id}/deactivate")
    public RuleVersionDto deactivate(@PathVariable Long id) {
        var u = CurrentUser.get();
        EdefterRuleVersion r = repository.findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> EdefterException.notFound("RULE_VERSION_NOT_FOUND", "Kural versiyonu bulunamadı: " + id));
        if (r.getCompanyId() == null) {
            User user = userRepository.findById(u.userId()).orElseThrow();
            permissionService.requirePlatformAdmin(user.getIsPlatformAdmin());
        } else {
            if (!r.getCompanyId().equals(u.companyId())) {
                throw EdefterException.notFound("RULE_VERSION_NOT_FOUND", "Kural versiyonu bulunamadı: " + id);
            }
            requireAdmin(u.userId());
        }
        r.setIsActive(false);
        return RuleVersionDto.of(repository.save(r));
    }

    private void requireAdmin(Long userId) {
        if (!userPermissionService.hasPermission(userId, "EDEFTER.ADMIN")) {
            throw new EdefterException("EDEFTER_PERMISSION_REQUIRED", HttpStatus.FORBIDDEN,
                    "Bu işlem için EDEFTER.ADMIN yetkisi gereklidir.");
        }
    }
}
