package com.serp.web;

import com.serp.domain.parameter.Numerator;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.NumeratorRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.PermissionService;
import com.serp.web.dto.NumeratorDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. GÖREV bölüm 1 (madde 45) - `Sistem &gt; Numaratör Yönetimi`
 * (`/settings/numerators`). Kasıtlı olarak DELETE eşlemesi YOK
 * (`MasterDataController`/`PartyGroupController` ile aynı "kritik sistem
 * parametresi fiziksel silinmez" ilkesi - gerçek üretim akışları bir
 * `object_type` için satırın VAR OLDUĞUNU varsayar, silinirse
 * {@link com.serp.service.NumeratorService#generate} `IllegalStateException`
 * fırlatır). `object_type` oluşturma anında sabitlenir, Düzenle'de değişmez
 * (diğer tüm "kimlik alanı kilitli" formlarla aynı desen). Kasıtlı olarak
 * `/api/settings/...` ÖN EKİNDE DEĞİL - {@link RbacGuardInterceptor} yalnızca
 * o önek için modül bazlı (SYSTEM) RBAC uygular; bu ekran ise (Stok Kodu/
 * Barkod üretimini şirket genelinde etkilediği için) o yapılandırılabilir
 * matristen bağımsız, sabit bir ADMIN/MANAGER tabanı gerektirir - bkz.
 * {@link CustomerGroupController} ile AYNI desen/gerekçe.
 */
@RestController
@RequestMapping("/api/numerators")
public class NumeratorController {

    private final NumeratorRepository numeratorRepository;
    private final PermissionService permissionService;

    public NumeratorController(NumeratorRepository numeratorRepository, PermissionService permissionService) {
        this.numeratorRepository = numeratorRepository;
        this.permissionService = permissionService;
    }

    @GetMapping
    public List<NumeratorDto> list() {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        return numeratorRepository.findByCompanyIdOrderByObjectTypeAsc(user.companyId()).stream()
                .map(NumeratorController::toDto)
                .toList();
    }

    @PostMapping
    public ResponseEntity<NumeratorDto> create(@RequestBody NumeratorDto req) {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        Long companyId = user.companyId();
        NumeratorObjectType objectType = parseObjectType(req.getObjectType());
        numeratorRepository.findByCompanyIdAndObjectType(companyId, objectType).ifPresent(n -> {
            throw new BusinessRuleViolationException("Bu nesne türü için zaten bir numaratör tanımlı: " + objectType);
        });

        Numerator numerator = new Numerator();
        numerator.setCompanyId(companyId);
        numerator.setObjectType(objectType);
        applyAndValidate(numerator, req);
        numerator.setCreatedAt(LocalDateTime.now());
        numerator.setUpdatedAt(LocalDateTime.now());
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(numeratorRepository.save(numerator)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<NumeratorDto> update(@PathVariable Long id, @RequestBody NumeratorDto req) {
        var user = CurrentUser.get();
        permissionService.requireAdminOrManager(user.role());
        Long companyId = user.companyId();
        return numeratorRepository
                .findById(id)
                .filter(n -> companyId.equals(n.getCompanyId()))
                .map(numerator -> {
                    applyAndValidate(numerator, req);
                    numerator.setUpdatedAt(LocalDateTime.now());
                    return ResponseEntity.ok(toDto(numeratorRepository.save(numerator)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * bkz. GÖREV bölüm 1.A.7 (Kritik Kısıt) - EAN-13 açıkken Ayraç zorlanarak boşa çekilir
     * (frontend zaten devre dışı bırakır, burası API doğrudan çağrılsa bile aynı kuralı
     * uygular) ve önek+dolgu TOPLAMININ tam 12 haneli rakam olması ZORUNLU kılınır (13.
     * hane check digit olarak {@link com.serp.service.NumeratorService} tarafından
     * üretim anında eklenir - burada saklanmaz).
     */
    private void applyAndValidate(Numerator numerator, NumeratorDto req) {
        if (req.getLabel() == null || req.getLabel().isBlank()) {
            throw new IllegalArgumentException("Etiket zorunludur");
        }
        int padding = req.getPadding() == null ? 6 : req.getPadding();
        if (padding < 1 || padding > 15) {
            throw new IllegalArgumentException("Sayaç hane sayısı 1-15 arasında olmalıdır");
        }
        boolean ean13 = Boolean.TRUE.equals(req.getIsEan13());
        String prefix = req.getPrefix() == null ? "" : req.getPrefix().trim();
        String separator = ean13 ? "" : (req.getSeparator() == null ? "" : req.getSeparator());

        if (ean13) {
            if (prefix.contains("{")) {
                throw new IllegalArgumentException(
                        "EAN-13 numaratöründe dinamik token ({CATEGORY_CODE} vb.) kullanılamaz - önek sabit rakamlardan oluşmalıdır.");
            }
            if (!prefix.matches("\\d*")) {
                throw new IllegalArgumentException("EAN-13 numaratöründe önek yalnızca rakam içerebilir.");
            }
            if (prefix.length() + padding != 12) {
                throw new IllegalArgumentException(
                        "EAN-13 için önek uzunluğu + dolgu hanesi TAM 12 olmalıdır (13. hane check digit olarak otomatik eklenir). "
                                + "Şu an: " + prefix.length() + " + " + padding + " = " + (prefix.length() + padding));
            }
        }

        numerator.setLabel(req.getLabel().trim());
        numerator.setPrefix(prefix);
        numerator.setSeparator(separator);
        numerator.setPadding(padding);
        numerator.setYearlyReset(Boolean.TRUE.equals(req.getYearlyReset()));
        numerator.setIsEan13(ean13);
    }

    private NumeratorObjectType parseObjectType(String value) {
        try {
            return NumeratorObjectType.valueOf(value);
        } catch (Exception e) {
            throw new IllegalArgumentException("Gecersiz Modul/Nesne turu: " + value);
        }
    }

    private static NumeratorDto toDto(Numerator n) {
        NumeratorDto dto = new NumeratorDto();
        dto.setId(n.getId());
        dto.setObjectType(n.getObjectType().name());
        dto.setLabel(n.getLabel());
        dto.setPrefix(n.getPrefix());
        dto.setSeparator(n.getSeparator());
        dto.setPadding(n.getPadding());
        dto.setCurrentCounter(n.getCurrentCounter());
        dto.setYearlyReset(n.getYearlyReset());
        dto.setIsEan13(n.getIsEan13());
        return dto;
    }
}
