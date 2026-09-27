package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.NumeratorService;
import com.serp.web.dto.NumeratorDto;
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
 *
 * <p>CRUD mantığının TEK gerçek kaynağı {@link NumeratorService} - platform panelinden
 * (bkz. {@code PlatformAdminController#companyNumerators}) da AYNI servis çağrılır, kod
 * tekrar edilmez.
 */
@RestController
@RequestMapping("/api/numerators")
public class NumeratorController {

    private final NumeratorService numeratorService;

    public NumeratorController(NumeratorService numeratorService) {
        this.numeratorService = numeratorService;
    }

    @GetMapping
    public List<NumeratorDto> list() {
        return numeratorService.list(CurrentUser.get().companyId());
    }

    @PostMapping
    public ResponseEntity<NumeratorDto> create(@RequestBody NumeratorDto req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(numeratorService.create(CurrentUser.get().companyId(), req));
    }

    @PutMapping("/{id}")
    public ResponseEntity<NumeratorDto> update(@PathVariable Long id, @RequestBody NumeratorDto req) {
        return ResponseEntity.ok(numeratorService.update(CurrentUser.get().companyId(), id, req));
    }
}
