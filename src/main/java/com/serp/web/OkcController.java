package com.serp.web;

import com.serp.domain.pos.OkcDevice;
import com.serp.domain.pos.OkcZReport;
import com.serp.repository.OkcDeviceRepository;
import com.serp.repository.OkcZReportRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-POS-009]) - ÖKC (Yeni Nesil Yazarkasa) cihaz kaydı + Z raporu içe
 * aktarma + POS satışlarıyla günlük mutabakat. GMP-3 canlı protokol Faz 2 (dış donanım/GİB); burada
 * bilgi fişi/Z raporu manuel/CSV içe aktarma + tutar eşleştirme yapılır.
 */
@RestController
@RequestMapping("/api/pos/okc")
public class OkcController {

    private final OkcDeviceRepository deviceRepository;
    private final OkcZReportRepository zReportRepository;
    private final EntityManager em;

    public OkcController(OkcDeviceRepository deviceRepository, OkcZReportRepository zReportRepository, EntityManager em) {
        this.deviceRepository = deviceRepository;
        this.zReportRepository = zReportRepository;
        this.em = em;
    }

    @GetMapping("/devices")
    public List<OkcDevice> devices() {
        return deviceRepository.findByCompanyIdOrderByDeviceSerialAsc(CurrentUser.get().companyId());
    }

    @PostMapping("/devices")
    @Transactional
    public OkcDevice saveDevice(@RequestBody OkcDevice body) {
        Long companyId = CurrentUser.get().companyId();
        if (body.getId() == null && deviceRepository.existsByCompanyIdAndDeviceSerial(companyId, body.getDeviceSerial())) {
            throw new BusinessRuleViolationException("Bu cihaz seri no zaten kayıtlı: " + body.getDeviceSerial());
        }
        body.setCompanyId(companyId);
        return deviceRepository.save(body);
    }

    @GetMapping("/z-reports")
    public List<OkcZReport> zReports() {
        return zReportRepository.findByCompanyIdOrderByReportDateDescIdDesc(CurrentUser.get().companyId());
    }

    @PostMapping("/z-reports")
    @Transactional
    public OkcZReport importZ(@RequestBody OkcZReport body) {
        Long companyId = CurrentUser.get().companyId();
        if (zReportRepository.existsByCompanyIdAndDeviceSerialAndReportNo(companyId, body.getDeviceSerial(), body.getReportNo())) {
            throw new BusinessRuleViolationException("Bu Z raporu (cihaz + no) zaten içe aktarılmış");
        }
        body.setCompanyId(companyId);
        // aynı güne ait POS satış toplamı ile eşleştir
        Number posTotal = (Number) em.createNativeQuery(
                        "SELECT COALESCE(SUM(grand_total),0) FROM sales_pos_receipts "
                                + "WHERE company_id = :cid AND CAST(sale_datetime AS date) = :d AND status <> 'IPTAL'")
                .setParameter("cid", companyId)
                .setParameter("d", body.getReportDate())
                .getSingleResult();
        BigDecimal pos = posTotal == null ? BigDecimal.ZERO : new BigDecimal(posTotal.toString());
        body.setMatchedPosAmount(pos);
        body.setReconciled(pos.subtract(body.getGrossSales()).abs().compareTo(new BigDecimal("1.00")) <= 0);
        return zReportRepository.save(body);
    }

    @GetMapping("/reconciliation")
    public Map<String, Object> reconciliation(@RequestParam String date) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate d = LocalDate.parse(date);
        List<OkcZReport> reports = zReportRepository.findByCompanyIdAndReportDate(companyId, d);
        BigDecimal zTotal = reports.stream().map(OkcZReport::getGrossSales).reduce(BigDecimal.ZERO, BigDecimal::add);
        Number posTotal = (Number) em.createNativeQuery(
                        "SELECT COALESCE(SUM(grand_total),0) FROM sales_pos_receipts "
                                + "WHERE company_id = :cid AND CAST(sale_datetime AS date) = :d AND status <> 'IPTAL'")
                .setParameter("cid", companyId).setParameter("d", d).getSingleResult();
        BigDecimal pos = posTotal == null ? BigDecimal.ZERO : new BigDecimal(posTotal.toString());
        return Map.of("date", d, "zReportTotal", zTotal, "posTotal", pos, "difference", pos.subtract(zTotal),
                "reports", reports);
    }
}
