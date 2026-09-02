package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.pricing.CommercialAgreementService;
import com.serp.service.pricing.PriceListService;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementDto;
import com.serp.web.dto.pricing.PricingAdminDtos.BatchUpdateRequest;
import com.serp.web.dto.pricing.PricingAdminDtos.BatchUpdateResult;
import com.serp.web.dto.pricing.PricingAdminDtos.PriceListDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 126 FAZ 4 - "Fiyat ve Anlaşma Yönetimi" (spec §9). `/api/v1/pricing/**`
 * artık {@code RbacGuardInterceptor}'da PRICING modülüne map edilir (GET -> VIEW, yazma -> EDIT,
 * onay -> APPROVE); V81 seed'i ADMIN/MANAGER'a tam, diğer rollere yalnızca VIEW verir.
 */
@RestController
@RequestMapping("/api/v1/pricing")
public class PricingAdminController {

    private final PriceListService priceListService;
    private final CommercialAgreementService agreementService;

    public PricingAdminController(PriceListService priceListService, CommercialAgreementService agreementService) {
        this.priceListService = priceListService;
        this.agreementService = agreementService;
    }

    // ── Fiyat Listeleri ─────────────────────────────────────────────────────

    @GetMapping("/price-lists")
    public List<PriceListDto> priceLists() {
        return priceListService.list(CurrentUser.get().companyId());
    }

    @GetMapping("/price-lists/{id}")
    public PriceListDto priceList(@PathVariable Long id) {
        return priceListService.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/price-lists")
    public ResponseEntity<PriceListDto> createPriceList(@RequestBody PriceListDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(priceListService.create(CurrentUser.get().companyId(), dto));
    }

    @PutMapping("/price-lists/{id}")
    public PriceListDto updatePriceList(@PathVariable Long id, @RequestBody PriceListDto dto) {
        return priceListService.update(CurrentUser.get().companyId(), id, dto);
    }

    @PostMapping("/price-lists/{id}/status")
    public PriceListDto setPriceListStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return priceListService.setStatus(CurrentUser.get().companyId(), id, body.get("status"));
    }

    @DeleteMapping("/price-lists/{id}")
    public ResponseEntity<Void> deletePriceList(@PathVariable Long id) {
        priceListService.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }

    /** spec §9 - POST /api/v1/pricing/batch-update. */
    @PostMapping("/batch-update")
    public BatchUpdateResult batchUpdate(@RequestBody BatchUpdateRequest request) {
        return priceListService.batchUpdate(CurrentUser.get().companyId(), request);
    }

    // ── Cari Anlaşmalar ────────────────────────────────────────────────────

    @GetMapping("/agreements")
    public List<AgreementDto> agreements() {
        return agreementService.list(CurrentUser.get().companyId());
    }

    @GetMapping("/agreements/{id}")
    public AgreementDto agreement(@PathVariable Long id) {
        return agreementService.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/agreements")
    public ResponseEntity<AgreementDto> createAgreement(@RequestBody AgreementDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(agreementService.create(CurrentUser.get().companyId(), dto));
    }

    @PutMapping("/agreements/{id}")
    public AgreementDto updateAgreement(@PathVariable Long id, @RequestBody AgreementDto dto) {
        return agreementService.update(CurrentUser.get().companyId(), id, dto);
    }

    /** submit | reject | suspend | resume | cancel (durum geçişi). */
    @PostMapping("/agreements/{id}/{action}")
    public AgreementDto transition(@PathVariable Long id, @PathVariable String action) {
        var u = CurrentUser.get();
        return agreementService.transition(u.companyId(), id, action, u.userId());
    }

    @PostMapping("/agreements/{id}/new-version")
    public ResponseEntity<AgreementDto> newVersion(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(agreementService.createNewVersion(CurrentUser.get().companyId(), id));
    }

    @DeleteMapping("/agreements/{id}")
    public ResponseEntity<Void> deleteAgreement(@PathVariable Long id) {
        agreementService.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
