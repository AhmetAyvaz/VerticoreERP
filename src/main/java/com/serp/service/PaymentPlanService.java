package com.serp.service;

import com.serp.domain.finance.PaymentTerm;
import com.serp.domain.finance.PaymentTermLine;
import com.serp.repository.PaymentTermLineRepository;
import com.serp.repository.PaymentTermRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. Faz S / S1b - çok satırlı ödeme planı: satırların kaydı ve (fatura tarihi, tutar) için taksit takvimi.
 * Satırı olmayan koşul, {@code termDays} ile tek satırlı (kalan) plan sayılır.
 */
@Service
public class PaymentPlanService {

    public record LineDto(String lineType, BigDecimal lineValue, String offsetType, Integer offsetDays) {}

    public record InstallmentDto(int lineNo, LocalDate dueDate, BigDecimal amount) {}

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MAX_LINES = 36;

    private final PaymentTermRepository termRepository;
    private final PaymentTermLineRepository lineRepository;

    public PaymentPlanService(PaymentTermRepository termRepository, PaymentTermLineRepository lineRepository) {
        this.termRepository = termRepository;
        this.lineRepository = lineRepository;
    }

    @Transactional(readOnly = true)
    public List<LineDto> lines(Long companyId, Long termId) {
        term(companyId, termId);
        return lineRepository.findByCompanyIdAndPaymentTermIdOrderByLineNoAsc(companyId, termId).stream()
                .map(l -> new LineDto(l.getLineType(), l.getLineValue(), l.getOffsetType(), l.getOffsetDays())).toList();
    }

    @Transactional
    public List<LineDto> saveLines(Long companyId, Long termId, List<LineDto> requested) {
        term(companyId, termId);
        List<LineDto> lines = requested == null ? List.of() : requested;
        validate(lines);
        lineRepository.deleteByCompanyIdAndPaymentTermId(companyId, termId);
        lineRepository.flush(); // bkz. Strix: silme sonrası aynı anahtarla (line_no) yeniden kayıt
        int no = 1;
        for (LineDto d : lines) {
            PaymentTermLine e = new PaymentTermLine();
            e.setCompanyId(companyId);
            e.setPaymentTermId(termId);
            e.setLineNo(no++);
            e.setLineType(d.lineType());
            e.setLineValue("REMAINDER".equals(d.lineType()) ? null : d.lineValue());
            e.setOffsetType(d.offsetType());
            e.setOffsetDays(d.offsetDays());
            lineRepository.save(e);
        }
        return lines(companyId, termId);
    }

    /** Taksit takvimi; tutarlar toplamı {@code total}'a TAM eşittir (yuvarlama farkı son satıra gider). */
    @Transactional(readOnly = true)
    public List<InstallmentDto> schedule(Long companyId, Long termId, LocalDate invoiceDate, BigDecimal total) {
        PaymentTerm t = term(companyId, termId);
        if (total == null || total.signum() <= 0) {
            throw new BusinessRuleViolationException("Plan için tutar sıfırdan büyük olmalıdır.");
        }
        BigDecimal scaledTotal = total.setScale(2, RoundingMode.HALF_UP);
        List<PaymentTermLine> stored = lineRepository.findByCompanyIdAndPaymentTermIdOrderByLineNoAsc(companyId, termId);
        if (stored.isEmpty()) {
            return List.of(new InstallmentDto(1, invoiceDate.plusDays(t.getTermDays()), scaledTotal));
        }
        boolean hasRemainder = "REMAINDER".equals(stored.get(stored.size() - 1).getLineType());
        BigDecimal allocated = BigDecimal.ZERO;
        List<InstallmentDto> out = new ArrayList<>();
        for (int i = 0; i < stored.size(); i++) {
            PaymentTermLine l = stored.get(i);
            boolean last = i == stored.size() - 1;
            BigDecimal amount;
            if ("REMAINDER".equals(l.getLineType()) || (last && !hasRemainder)) {
                amount = scaledTotal.subtract(allocated);
            } else if ("PERCENT".equals(l.getLineType())) {
                amount = scaledTotal.multiply(l.getLineValue()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            } else {
                amount = l.getLineValue();
            }
            if (amount.signum() <= 0) {
                throw new BusinessRuleViolationException("Ödeme planı bu tutar için uygulanamıyor (satır " + l.getLineNo()
                        + " tutarı sıfır veya negatif): sabit tutarlar toplamı fatura tutarını aşıyor.");
            }
            allocated = allocated.add(amount);
            out.add(new InstallmentDto(l.getLineNo(), due(invoiceDate, l), amount));
        }
        return out;
    }

    private static LocalDate due(LocalDate invoiceDate, PaymentTermLine l) {
        LocalDate base = "MONTH_END".equals(l.getOffsetType()) ? invoiceDate.with(TemporalAdjusters.lastDayOfMonth()) : invoiceDate;
        return base.plusDays(l.getOffsetDays());
    }

    /** Kural: en çok bir REMAINDER ve o SON satır; REMAINDER yoksa yalnız PERCENT ve toplamı tam %100; PERCENT toplamı %100'ü geçemez. */
    private static void validate(List<LineDto> lines) {
        if (lines.size() > MAX_LINES) {
            throw new BusinessRuleViolationException("En fazla " + MAX_LINES + " plan satırı tanımlanabilir.");
        }
        BigDecimal percent = BigDecimal.ZERO;
        boolean hasFixed = false;
        for (int i = 0; i < lines.size(); i++) {
            LineDto l = lines.get(i);
            if (l.offsetDays() == null || l.offsetDays() < 0 || l.offsetDays() > 3650
                    || !("DAYS".equals(l.offsetType()) || "MONTH_END".equals(l.offsetType()))) {
                throw new BusinessRuleViolationException("Satır " + (i + 1) + ": vade türü (DAYS/MONTH_END) ve gün (0-3650) geçersiz.");
            }
            if (l.lineValue() != null && l.lineValue().stripTrailingZeros().scale() > 2) {
                throw new BusinessRuleViolationException("Satır " + (i + 1) + ": en fazla 2 ondalık basamak girilebilir.");
            }
            switch (String.valueOf(l.lineType())) {
                case "REMAINDER" -> {
                    if (i != lines.size() - 1) {
                        throw new BusinessRuleViolationException("Kalan satırı yalnızca son satır olabilir.");
                    }
                }
                case "PERCENT" -> {
                    if (l.lineValue() == null || l.lineValue().signum() <= 0 || l.lineValue().compareTo(HUNDRED) > 0) {
                        throw new BusinessRuleViolationException("Satır " + (i + 1) + ": yüzde 0'dan büyük, en çok 100 olmalı.");
                    }
                    percent = percent.add(l.lineValue());
                }
                case "FIXED" -> {
                    if (l.lineValue() == null || l.lineValue().signum() <= 0) {
                        throw new BusinessRuleViolationException("Satır " + (i + 1) + ": sabit tutar sıfırdan büyük olmalı.");
                    }
                    hasFixed = true;
                }
                default -> throw new BusinessRuleViolationException("Satır " + (i + 1) + ": satır türü PERCENT, FIXED veya REMAINDER olmalı.");
            }
        }
        if (percent.compareTo(HUNDRED) > 0) {
            throw new BusinessRuleViolationException("Yüzde satırlarının toplamı %100'ü geçemez.");
        }
        boolean endsWithRemainder = !lines.isEmpty() && "REMAINDER".equals(lines.get(lines.size() - 1).lineType());
        if (!lines.isEmpty() && !endsWithRemainder && (hasFixed || percent.compareTo(HUNDRED) != 0)) {
            throw new BusinessRuleViolationException("Plan Kalan satırıyla bitmeli ya da yalnız yüzde satırlarından oluşup toplamı tam %100 olmalı.");
        }
    }

    private PaymentTerm term(Long companyId, Long termId) {
        return termRepository.findById(termId).filter(t -> companyId.equals(t.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Ödeme koşulu bulunamadı"));
    }
}
