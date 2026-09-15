package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.pricing.CampaignService;
import com.serp.service.pricing.CommercialAgreementService;
import com.serp.service.pricing.PriceListService;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementDto;
import com.serp.web.dto.pricing.PricingAdminDtos.BatchUpdateRequest;
import com.serp.web.dto.pricing.PricingAdminDtos.BatchUpdateResult;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationRequest;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationResult;
import com.serp.web.dto.pricing.PricingAdminDtos.PriceListDto;
import com.serp.web.dto.pricing.PricingAdminDtos.PricingAuditLogDto;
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
    private final CampaignService campaignService;
    private final com.serp.repository.PricingAuditLogRepository pricingAuditLogRepository;
    private final com.serp.repository.UserRepository userRepository;

    public PricingAdminController(
            PriceListService priceListService,
            CommercialAgreementService agreementService,
            CampaignService campaignService,
            com.serp.repository.PricingAuditLogRepository pricingAuditLogRepository,
            com.serp.repository.UserRepository userRepository) {
        this.priceListService = priceListService;
        this.agreementService = agreementService;
        this.campaignService = campaignService;
        this.pricingAuditLogRepository = pricingAuditLogRepository;
        this.userRepository = userRepository;
    }

    // ── Manuel Fiyat Override İz Kaydı (spec §7) ────────────────────────────

    /** bkz. PROGRESS madde 126 FAZ 6 - manuel fiyat override iz kayıtları; opsiyonel
     * {@code documentType}+{@code documentId} filtresiyle tek belgeye daraltılır. */
    @GetMapping("/audit-logs")
    public List<PricingAuditLogDto> auditLogs(
            @RequestParam(required = false) String documentType,
            @RequestParam(required = false) Long documentId) {
        Long companyId = CurrentUser.get().companyId();
        List<com.serp.domain.pricing.PricingAuditLog> logs = (documentType != null && documentId != null)
                ? pricingAuditLogRepository.findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(companyId, documentType, documentId)
                : pricingAuditLogRepository.findByCompanyIdOrderByIdDesc(companyId);
        java.util.Map<Long, String> userNames = new java.util.HashMap<>();
        return logs.stream().map(l -> {
            PricingAuditLogDto d = new PricingAuditLogDto();
            d.setId(l.getId());
            d.setDocumentType(l.getDocumentType());
            d.setDocumentId(l.getDocumentId());
            d.setLineId(l.getLineId());
            d.setUserId(l.getUserId());
            if (l.getUserId() != null) {
                d.setUserName(userNames.computeIfAbsent(l.getUserId(),
                        uid -> userRepository.findById(uid).map(com.serp.domain.user.User::getUsername).orElse("#" + uid)));
            }
            d.setOriginalPrice(l.getOriginalPrice());
            d.setOverriddenPrice(l.getOverriddenPrice());
            d.setReason(l.getReason());
            d.setCreatedAt(l.getCreatedAt());
            return d;
        }).toList();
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
    public List<AgreementDto> agreements(
            @org.springframework.web.bind.annotation.RequestParam(required = false) String scope) {
        // bkz. madde 158 — scope=PARTY (tek cari) | GROUP (Grup Bazlı Anlaşma) | null (tümü)
        return agreementService.list(CurrentUser.get().companyId(), scope);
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

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 8 - "Fiyat Override Geçmişi" arşivindeki süresi
     * dolmuş bir sözleşmeyi yeni tarih aralığıyla tekrar aktifleştirir. */
    @PostMapping("/agreements/{id}/reactivate")
    public ResponseEntity<AgreementDto> reactivateAgreement(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED).body(agreementService.reactivate(
                u.companyId(), id,
                java.time.LocalDateTime.parse(body.get("validFrom")),
                java.time.LocalDateTime.parse(body.get("validTo")),
                u.userId()));
    }

    @DeleteMapping("/agreements/{id}")
    public ResponseEntity<Void> deleteAgreement(@PathVariable Long id) {
        agreementService.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }

    // ── Kampanyalar (bkz. PROGRESS madde 143) ───────────────────────────────

    @GetMapping("/campaigns")
    public List<CampaignDto> campaigns() {
        return campaignService.list(CurrentUser.get().companyId());
    }

    @GetMapping("/campaigns/{id}")
    public CampaignDto campaign(@PathVariable Long id) {
        return campaignService.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/campaigns")
    public ResponseEntity<CampaignDto> createCampaign(@RequestBody CampaignDto dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(campaignService.create(CurrentUser.get().companyId(), dto));
    }

    @PutMapping("/campaigns/{id}")
    public CampaignDto updateCampaign(@PathVariable Long id, @RequestBody CampaignDto dto) {
        return campaignService.update(CurrentUser.get().companyId(), id, dto);
    }

    @PostMapping("/campaigns/{id}/status")
    public CampaignDto setCampaignStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        return campaignService.setActive(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(body.get("isActive")));
    }

    @DeleteMapping("/campaigns/{id}")
    public ResponseEntity<Void> deleteCampaign(@PathVariable Long id) {
        campaignService.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }

    /** bkz. PROGRESS madde 143 FAZ 3 - "Canlı Simülatör Panel": kaydetmeden kampanya taslağını test eder. */
    @PostMapping("/campaigns/simulate")
    public CampaignSimulationResult simulateCampaign(@RequestBody CampaignSimulationRequest request) {
        return campaignService.simulate(CurrentUser.get().companyId(), request);
    }
}
