package com.serp.web;

import com.serp.domain.edocument.InboundEDocumentStatus;
import com.serp.security.CurrentUser;
import com.serp.service.einvoice.inbound.InboundEDocumentService;
import com.serp.service.einvoice.inbound.InboundEDocumentService.ImportOverrides;
import com.serp.web.dto.InboundEDocumentDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS madde 156 - "Gelen e-Belgeler" staging ekranı. Rota {@code /api/purchases/...}
 * altında olduğundan {@code RbacGuardInterceptor} PURCHASE modülünü çözer.
 */
@RestController
@RequestMapping("/api/purchases/inbound-edocuments")
public class InboundEDocumentController {

    private final InboundEDocumentService service;

    public InboundEDocumentController(InboundEDocumentService service) {
        this.service = service;
    }

    private static Long companyId() {
        return CurrentUser.get().companyId();
    }

    @GetMapping
    public List<InboundEDocumentDto> list(@RequestParam(required = false) String status) {
        InboundEDocumentStatus st = status == null || status.isBlank()
                ? null : InboundEDocumentStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
        return service.list(companyId(), st).stream().map(d -> service.toDto(d, false)).toList();
    }

    @GetMapping("/pending-count")
    public Map<String, Long> pendingCount() {
        return Map.of("count", service.pendingCount(companyId()));
    }

    @GetMapping("/{id}")
    public InboundEDocumentDto get(@PathVariable Long id) {
        return service.toDto(service.get(companyId(), id), false);
    }

    @GetMapping("/{id}/xml")
    public Map<String, String> xml(@PathVariable Long id) {
        return Map.of("xml", service.get(companyId(), id).getRawUblXml());
    }

    /** Entegratör gelen kutusunu şimdi çeker. */
    @PostMapping("/poll")
    public InboundEDocumentService.PollResult poll() {
        return service.pollInbox(companyId());
    }

    /** bkz. PROGRESS madde 162 FAZ 6 - {@code createNew}: bir "Mühürleme" adayı bulunsa bile
     * kullanıcı "Hayır, bu bir eşleşme değil, yeni fatura oluştur" derse true gönderilir. */
    public record ImportRequest(Long supplierId, Long warehouseId, LocalDate dueDate,
            Map<Integer, Long> productIdByLine, boolean createNew) {}

    @PostMapping("/{id}/import")
    public InboundEDocumentDto importDoc(@PathVariable Long id, @RequestBody(required = false) ImportRequest req) {
        ImportOverrides ov = req == null ? null
                : new ImportOverrides(req.supplierId(), req.warehouseId(), req.dueDate(), req.productIdByLine(), req.createNew());
        return service.toDto(
                service.importDocument(companyId(), id, ov, CurrentUser.get().userId()), false);
    }

    /** bkz. PROGRESS madde 162 FAZ 6 - kullanıcı "🔗 Mühürle" ile bir MATCH_CANDIDATE'i onaylar. */
    @PostMapping("/{id}/seal")
    public InboundEDocumentDto seal(@PathVariable Long id, @RequestBody Map<String, Long> body) {
        Long targetPurchaseInvoiceId = body.get("purchaseInvoiceId");
        if (targetPurchaseInvoiceId == null) {
            throw new com.serp.service.BusinessRuleViolationException("purchaseInvoiceId zorunludur.");
        }
        return service.toDto(
                service.seal(companyId(), id, targetPurchaseInvoiceId, CurrentUser.get().userId()), false);
    }

    @PostMapping("/{id}/reject")
    public InboundEDocumentDto reject(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String reason = body == null ? null : body.get("reason");
        return service.toDto(service.reject(companyId(), id, reason), false);
    }

    @PostMapping("/{id}/ignore")
    public InboundEDocumentDto ignore(@PathVariable Long id) {
        return service.toDto(service.ignore(companyId(), id), false);
    }
}
