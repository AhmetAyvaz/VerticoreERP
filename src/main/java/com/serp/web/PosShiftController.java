package com.serp.web;

import com.serp.domain.pos.PosShift;
import com.serp.repository.PosShiftRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-POS-008]) - POS Vardiya / Z Raporu / Kasa Devri.
 * Vardiya aç → satışlar (mevcut POS akışı) → kapat (Z raporu: sistem nakit/kart/çek toplamları
 * hesaplanır, sayılan nakitle karşılaştırılır, fark KASIYER/ŞİRKET'e yazılır, kalan sonraki
 * vardiyaya devir).
 */
@RestController
@RequestMapping("/api/pos/shifts")
public class PosShiftController {

    private final PosShiftRepository repository;
    private final EntityManager em;

    public PosShiftController(PosShiftRepository repository, EntityManager em) {
        this.repository = repository;
        this.em = em;
    }

    @GetMapping
    public List<PosShift> list() {
        return repository.findByCompanyIdOrderByOpenedAtDesc(CurrentUser.get().companyId());
    }

    @GetMapping("/current")
    public PosShift current() {
        return repository.findFirstByCompanyIdAndCashierUserIdAndStatusOrderByOpenedAtDesc(
                CurrentUser.get().companyId(), CurrentUser.get().userId(), "OPEN").orElse(null);
    }

    @PostMapping("/open")
    @Transactional
    public PosShift open(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        if (repository.findFirstByCompanyIdAndCashierUserIdAndStatusOrderByOpenedAtDesc(companyId, userId, "OPEN").isPresent()) {
            throw new BusinessRuleViolationException("Bu kasiyerin zaten açık bir vardiyası var. Önce kapatın.");
        }
        PosShift s = new PosShift();
        s.setCompanyId(companyId);
        s.setCashierUserId(userId);
        s.setWarehouseId(body.get("warehouseId") == null ? null : Long.valueOf(String.valueOf(body.get("warehouseId"))));
        s.setOpeningFloat(new BigDecimal(String.valueOf(body.getOrDefault("openingFloat", "0"))));
        s.setOpenedAt(LocalDateTime.now());
        return repository.save(s);
    }

    @PostMapping("/{id}/close")
    @Transactional
    public PosShift close(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        PosShift s = repository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Vardiya bulunamadı"));
        if (!"OPEN".equals(s.getStatus())) {
            throw new BusinessRuleViolationException("Vardiya zaten kapalı");
        }
        LocalDateTime now = LocalDateTime.now();
        // vardiya penceresindeki POS tahsilat bileşenleri (yöntem bazında)
        Object[] agg = (Object[]) em.createNativeQuery(
                        "SELECT "
                                + "COALESCE(SUM(CASE WHEN p.method='NAKIT' THEN p.amount ELSE 0 END),0), "
                                + "COALESCE(SUM(CASE WHEN p.method='KREDI_KARTI' THEN p.amount ELSE 0 END),0), "
                                + "COALESCE(SUM(CASE WHEN p.method IN ('YEMEK_CEKI','HEDIYE_CEKI') THEN p.amount ELSE 0 END),0) "
                                + "FROM pos_receipt_payments p JOIN sales_pos_receipts r ON r.id = p.receipt_id "
                                + "WHERE p.company_id = :cid AND r.sale_datetime >= :from AND r.sale_datetime < :to")
                .setParameter("cid", companyId)
                .setParameter("from", s.getOpenedAt())
                .setParameter("to", now)
                .getSingleResult();
        BigDecimal cash = big(agg[0]);
        BigDecimal card = big(agg[1]);
        BigDecimal check = big(agg[2]);
        BigDecimal refund = new BigDecimal(String.valueOf(body.getOrDefault("refundTotal", "0")));
        BigDecimal counted = new BigDecimal(String.valueOf(body.getOrDefault("countedCash", "0")));
        BigDecimal carry = new BigDecimal(String.valueOf(body.getOrDefault("carriedToNext", "0")));

        BigDecimal expected = s.getOpeningFloat().add(cash).subtract(refund);
        BigDecimal diff = counted.add(carry).subtract(expected);

        s.setCardTotal(card);
        s.setCheckTotal(check);
        s.setRefundTotal(refund);
        s.setExpectedCash(expected);
        s.setCountedCash(counted);
        s.setDifference(diff);
        s.setDifferenceOwner(body.get("differenceOwner") == null ? "SIRKET" : String.valueOf(body.get("differenceOwner")));
        s.setCarriedToNext(carry);
        s.setNotes(body.get("notes") == null ? null : String.valueOf(body.get("notes")));
        s.setClosedAt(now);
        s.setStatus("CLOSED");
        return repository.save(s);
    }

    private static BigDecimal big(Object o) {
        return o == null ? BigDecimal.ZERO : (o instanceof BigDecimal b ? b : new BigDecimal(o.toString()));
    }
}
