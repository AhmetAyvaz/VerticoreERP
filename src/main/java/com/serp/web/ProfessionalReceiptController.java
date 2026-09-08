package com.serp.web;

import com.serp.domain.edocument.EDocumentType;
import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.security.CurrentUser;
import com.serp.service.ProfessionalReceiptService;
import com.serp.service.edocument.EDocumentDetailService;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-SMM / e-Müstahsil Makbuzu ekranı.
 * bkz. PROGRESS madde 140 - TASLAK CRUD + Onayla + İptal (StockVoucherController ile AYNI mimari).
 */
@RestController
@RequestMapping("/api/accounting/professional-receipts")
public class ProfessionalReceiptController {

    private final ProfessionalReceiptService service;
    /** bkz. PROGRESS madde 153 — liste "ETTN" / "GİB Belge No" sütunları (e-SMM/e-Müstahsil
     * Uyumsoft entegrasyonu tamamlanınca otomatik dolar). */
    private final EDocumentDetailService eDocumentDetailService;

    public ProfessionalReceiptController(ProfessionalReceiptService service,
            EDocumentDetailService eDocumentDetailService) {
        this.service = service;
        this.eDocumentDetailService = eDocumentDetailService;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        Long companyId = CurrentUser.get().companyId();
        return service.list(companyId).stream()
                .map(r -> withGibNumber(companyId, r, view(r)))
                .toList();
    }

    @GetMapping("/{id}")
    public Map<String, Object> getById(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        ProfessionalReceipt r = service.get(companyId, id);
        return withGibNumber(companyId, r, view(r));
    }

    private Map<String, Object> withGibNumber(Long companyId, ProfessionalReceipt r, Map<String, Object> m) {
        if (r.getId() != null) {
            EDocumentType type = "MUSTAHSIL".equalsIgnoreCase(String.valueOf(r.getReceiptType()))
                    ? EDocumentType.E_MUSTAHSIL
                    : EDocumentType.E_SMM;
            eDocumentDetailService.find(companyId, type, r.getId()).ifPresent(d -> {
                if (d.getGibDocumentNumber() != null) {
                    m.put("gibDocumentNumber", d.getGibDocumentNumber());
                }
                if ((m.get("ettn") == null || String.valueOf(m.get("ettn")).isBlank()) && d.getEttn() != null) {
                    m.put("ettn", d.getEttn());
                }
            });
        }
        return m;
    }

    @PostMapping
    @Transactional
    public Map<String, Object> create(@RequestBody ProfessionalReceipt body) {
        return view(service.create(CurrentUser.get().companyId(), body, CurrentUser.get().userId()));
    }

    @PutMapping("/{id}")
    @Transactional
    public Map<String, Object> update(@PathVariable Long id, @RequestBody ProfessionalReceipt body) {
        return view(service.update(CurrentUser.get().companyId(), id, body, CurrentUser.get().userId()));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public void delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/{id}/approve")
    @Transactional
    public Map<String, Object> approve(@PathVariable Long id) {
        return view(service.approve(CurrentUser.get().companyId(), id, CurrentUser.get().userId()));
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public Map<String, Object> cancel(@PathVariable Long id) {
        return view(service.cancel(CurrentUser.get().companyId(), id, CurrentUser.get().userId()));
    }

    /** bkz. "Tüm e-Dönüşüm Modülleri" 2.B - ONAYLANDI makbuzu GİB'e gönder (ETTN üretir, UBL yollar). */
    @PostMapping("/{id}/send-to-gib")
    @Transactional
    public Map<String, Object> sendToGib(@PathVariable Long id) {
        return view(service.sendToGib(CurrentUser.get().companyId(), id, CurrentUser.get().userId()));
    }

    /** bkz. "Tüm e-Dönüşüm Modülleri" 2.B - CEVAP BEKLENIYOR makbuzun GİB durumunu sorgular. */
    @PostMapping("/{id}/sorgula")
    @Transactional
    public Map<String, Object> sorgula(@PathVariable Long id) {
        return view(service.sorgula(CurrentUser.get().companyId(), id));
    }

    private static Map<String, Object> view(ProfessionalReceipt r) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", r.getId());
        m.put("receiptType", r.getReceiptType());
        m.put("receiptNumber", r.getReceiptNumber());
        m.put("receiptDate", r.getReceiptDate());
        m.put("partyName", r.getPartyName());
        m.put("partyTckn", r.getPartyTckn());
        m.put("description", r.getDescription());
        m.put("grossAmount", r.getGrossAmount());
        m.put("withholdingRate", r.getWithholdingRate());
        m.put("withholdingAmount", r.getWithholdingAmount());
        m.put("vatRate", r.getVatRate());
        m.put("vatAmount", r.getVatAmount());
        m.put("netPayable", r.getNetPayable());
        m.put("cashBankAccountId", r.getCashBankAccountId());
        m.put("journalEntryId", r.getJournalEntryId());
        m.put("reversalEntryId", r.getReversalEntryId());
        m.put("status", r.getStatus());
        m.put("ettn", r.getEttn());
        m.put("gibDocumentNumber", null);
        m.put("edocumentStatus", r.getEdocumentStatus());
        m.put("edocumentSentAt", r.getEdocumentSentAt());
        m.put("edocumentError", r.getEdocumentError());
        m.put("profileType", r.getProfileType());
        return m;
    }
}
