package com.serp.web;

import com.serp.domain.accounting.TaxExemptionReason;
import com.serp.domain.accounting.IncomeTaxWithholdingCode;
import com.serp.domain.accounting.WithholdingTaxCode;
import com.serp.repository.IncomeTaxWithholdingCodeRepository;
import com.serp.repository.TaxExemptionReasonRepository;
import com.serp.repository.WithholdingTaxCodeRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003] / [TC-VERGI-046]) - KDV tevkifat kodları ve
 * istisna gerekçe kodları için parametrik referans uçları (fatura formu dropdown'ları + admin CRUD).
 */
@RestController
@RequestMapping("/api/accounting/tax-reference")
public class TaxReferenceController {

    private final WithholdingTaxCodeRepository withholdingRepo;
    private final TaxExemptionReasonRepository exemptionRepo;
    private final IncomeTaxWithholdingCodeRepository incomeTaxRepo;

    public TaxReferenceController(WithholdingTaxCodeRepository withholdingRepo, TaxExemptionReasonRepository exemptionRepo,
            IncomeTaxWithholdingCodeRepository incomeTaxRepo) {
        this.withholdingRepo = withholdingRepo;
        this.exemptionRepo = exemptionRepo;
        this.incomeTaxRepo = incomeTaxRepo;
    }

    // ── Tevkifat kodları ──
    @GetMapping("/withholding-codes")
    public List<WithholdingTaxCode> listWithholding(@RequestParam(defaultValue = "true") boolean activeOnly) {
        Long companyId = CurrentUser.get().companyId();
        return activeOnly
                ? withholdingRepo.findByCompanyIdAndIsActiveTrueOrderByCodeAsc(companyId)
                : withholdingRepo.findByCompanyIdOrderByCodeAsc(companyId);
    }

    @PostMapping("/withholding-codes")
    public WithholdingTaxCode saveWithholding(@RequestBody WithholdingTaxCode body) {
        Long companyId = CurrentUser.get().companyId();
        if (body.getCode() == null || body.getCode().isBlank() || body.getNumerator() == null) {
            throw new BusinessRuleViolationException("Tevkifat kodu ve kesir payı zorunlu.");
        }
        WithholdingTaxCode target = body.getId() != null
                ? withholdingRepo.findById(body.getId())
                        .filter(w -> companyId.equals(w.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Kayıt bulunamadı"))
                : withholdingRepo.findByCompanyIdAndCode(companyId, body.getCode().trim())
                        .orElseGet(WithholdingTaxCode::new);
        target.setCompanyId(companyId);
        target.setCode(body.getCode().trim());
        target.setName(body.getName());
        target.setNumerator(body.getNumerator());
        target.setDenominator(body.getDenominator() == null ? 10 : body.getDenominator());
        target.setTaxTypeCode(body.getTaxTypeCode() == null ? "0015" : body.getTaxTypeCode());
        target.setIsActive(body.getIsActive() == null || body.getIsActive());
        return withholdingRepo.save(target);
    }

    // ── İstisna gerekçe kodları ──
    @GetMapping("/exemption-reasons")
    public List<TaxExemptionReason> listExemptions(@RequestParam(defaultValue = "true") boolean activeOnly) {
        Long companyId = CurrentUser.get().companyId();
        return activeOnly
                ? exemptionRepo.findByCompanyIdAndIsActiveTrueOrderByCodeAsc(companyId)
                : exemptionRepo.findByCompanyIdOrderByCodeAsc(companyId);
    }

    @PostMapping("/exemption-reasons")
    public TaxExemptionReason saveExemption(@RequestBody TaxExemptionReason body) {
        Long companyId = CurrentUser.get().companyId();
        if (body.getCode() == null || body.getCode().isBlank() || body.getName() == null) {
            throw new BusinessRuleViolationException("İstisna kodu ve adı zorunlu.");
        }
        TaxExemptionReason target = body.getId() != null
                ? exemptionRepo.findById(body.getId())
                        .filter(w -> companyId.equals(w.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Kayıt bulunamadı"))
                : exemptionRepo.findByCompanyIdAndCode(companyId, body.getCode().trim())
                        .orElseGet(TaxExemptionReason::new);
        target.setCompanyId(companyId);
        target.setCode(body.getCode().trim());
        target.setName(body.getName());
        target.setAppliesTo(body.getAppliesTo() == null ? "ISTISNA" : body.getAppliesTo());
        target.setIsActive(body.getIsActive() == null || body.getIsActive());
        return exemptionRepo.save(target);
    }

    // ── Gelir vergisi stopaj kodları (GVK 94; KDV tevkifatından ayrı, yüzde oranlı) ──
    @GetMapping("/income-tax-codes")
    public List<IncomeTaxWithholdingCode> listIncomeTax(@RequestParam(defaultValue = "true") boolean activeOnly) {
        Long companyId = CurrentUser.get().companyId();
        return activeOnly
                ? incomeTaxRepo.findByCompanyIdAndIsActiveTrueOrderByCodeAsc(companyId)
                : incomeTaxRepo.findByCompanyIdOrderByCodeAsc(companyId);
    }

    @PostMapping("/income-tax-codes")
    public IncomeTaxWithholdingCode saveIncomeTax(@RequestBody IncomeTaxWithholdingCode body) {
        Long companyId = CurrentUser.get().companyId();
        if (body.getCode() == null || body.getCode().isBlank() || body.getName() == null || body.getName().isBlank()
                || body.getRatePercent() == null || body.getRatePercent().signum() < 0
                || body.getRatePercent().compareTo(java.math.BigDecimal.valueOf(100)) > 0) {
            throw new BusinessRuleViolationException("Stopaj kodu, adı ve 0-100 arası oran zorunlu.");
        }
        IncomeTaxWithholdingCode target = body.getId() != null
                ? incomeTaxRepo.findById(body.getId())
                        .filter(w -> companyId.equals(w.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Kayıt bulunamadı"))
                : incomeTaxRepo.findByCompanyIdAndCode(companyId, body.getCode().trim())
                        .orElseGet(IncomeTaxWithholdingCode::new);
        String receiptType = body.getReceiptType() == null || body.getReceiptType().isBlank() ? null : body.getReceiptType();
        if (receiptType != null && !List.of("SMM", "MUSTAHSIL").contains(receiptType)) {
            throw new BusinessRuleViolationException("Makbuz türü SMM veya MUSTAHSIL olmalı.");
        }
        if (receiptType != null && Boolean.FALSE.equals(body.getIsActive())) {
            throw new BusinessRuleViolationException("Varsayılan makbuz kodu pasife alınamaz; önce başka bir kodu varsayılan yapın.");
        }
        target.setCompanyId(companyId);
        target.setCode(body.getCode().trim());
        target.setName(body.getName());
        target.setRatePercent(body.getRatePercent());
        if (receiptType != null) { // bir makbuz türünün tek varsayılan kodu olur
            incomeTaxRepo.findByCompanyIdOrderByCodeAsc(companyId).stream()
                    .filter(c -> receiptType.equals(c.getReceiptType()) && !c.getCode().equals(target.getCode()))
                    .forEach(c -> { c.setReceiptType(null); incomeTaxRepo.save(c); });
            incomeTaxRepo.flush();
        }
        target.setReceiptType(receiptType);
        target.setIsActive(body.getIsActive() == null || body.getIsActive());
        return incomeTaxRepo.save(target);
    }
}
