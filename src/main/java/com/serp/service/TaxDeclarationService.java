package com.serp.service;

import com.serp.repository.JournalEntryLineRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-142/143]) - Ba/Bs + KDV1 + Muhtasar (MUHSGK) beyanname
 * <b>hazırlık</b> özetleri. Canlı mizan + fatura verisinden hesaplar; GİB XML/BEDS sertifikasyonu
 * (Mali Mühür, şema doğrulama) Faz 2 kapsamındadır (dış sistem).
 */
@Service
public class TaxDeclarationService {

    private final EntityManager em;
    private final JournalEntryLineRepository jelRepository;
    private final SystemParameterService systemParameterService;

    public TaxDeclarationService(EntityManager em, JournalEntryLineRepository jelRepository,
            SystemParameterService systemParameterService) {
        this.em = em;
        this.jelRepository = jelRepository;
        this.systemParameterService = systemParameterService;
    }

    // ═══════════════════════ Ba / Bs ═══════════════════════

    public BaBsResult baBs(Long companyId, int year, int month) {
        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.plusMonths(1);
        BigDecimal threshold = systemParameterService.getBigDecimal(companyId, "TAX_BABS_THRESHOLD", new BigDecimal("5000"));

        List<BaBsRow> bs = partyRows(
                "SELECT COALESCE(c.company_name, CONCAT('#', i.customer_id)), c.tax_number, "
                        + "SUM(COALESCE(i.net_total,0)), COUNT(*) "
                        + "FROM invoices i LEFT JOIN customers c ON c.id = i.customer_id "
                        + "WHERE i.company_id = :cid AND i.is_deleted = false AND i.status <> 'CANCELLED' "
                        + "AND i.invoice_date >= :from AND i.invoice_date < :to "
                        + "GROUP BY c.company_name, c.tax_number, i.customer_id",
                companyId, from, to, threshold);

        List<BaBsRow> ba = partyRows(
                "SELECT COALESCE(s.company_name, CONCAT('#', pi.supplier_id)), s.tax_number, "
                        + "SUM(COALESCE(pi.net_total,0)), COUNT(*) "
                        + "FROM purchase_invoices pi LEFT JOIN suppliers s ON s.id = pi.supplier_id "
                        + "WHERE pi.company_id = :cid AND pi.is_deleted = false AND pi.status <> 'CANCELLED' "
                        + "AND pi.invoice_date >= :from AND pi.invoice_date < :to "
                        + "GROUP BY s.company_name, s.tax_number, pi.supplier_id",
                companyId, from, to, threshold);

        return new BaBsResult(year, month, threshold,
                ba, bs,
                ba.stream().map(BaBsRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                bs.stream().map(BaBsRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @SuppressWarnings("unchecked")
    private List<BaBsRow> partyRows(String sql, Long companyId, LocalDate from, LocalDate to, BigDecimal threshold) {
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("cid", companyId)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
        List<BaBsRow> out = new ArrayList<>();
        for (Object[] r : rows) {
            BigDecimal amount = toBig(r[2]);
            if (amount.compareTo(threshold) < 0) {
                continue;
            }
            out.add(new BaBsRow((String) r[0], (String) r[1], amount, ((Number) r[3]).intValue()));
        }
        out.sort((a, b) -> b.amount().compareTo(a.amount()));
        return out;
    }

    // ═══════════════════════ KDV1 ═══════════════════════

    public KdvResult kdv1(Long companyId, int year, int month) {
        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.plusMonths(1).minusDays(1);

        Map<String, BigDecimal> hesaplanan = prefixNet(companyId, "391", from, to, true);   // credit-normal
        Map<String, BigDecimal> indirilecek = prefixNet(companyId, "191", from, to, false); // debit-normal
        BigDecimal tevkifat = single(companyId, "360.03", from, to, true);
        BigDecimal otv = single(companyId, "360.05", from, to, true);
        BigDecimal konaklama = single(companyId, "360.06", from, to, true);
        BigDecimal oiv = single(companyId, "360.07", from, to, true);

        BigDecimal hesaplananTotal = hesaplanan.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal indirilecekTotal = indirilecek.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal oncekiDevir = nz(jelRepository.netBalanceAsOf(companyId, "190.01", from.minusDays(1)));

        BigDecimal fark = hesaplananTotal.subtract(indirilecekTotal).subtract(oncekiDevir);
        BigDecimal odenecek = fark.signum() > 0 ? fark : BigDecimal.ZERO;
        BigDecimal sonrakiDevir = fark.signum() < 0 ? fark.negate() : BigDecimal.ZERO;

        return new KdvResult(year, month, hesaplanan, indirilecek, hesaplananTotal, indirilecekTotal,
                oncekiDevir, tevkifat, otv, konaklama, oiv, odenecek, sonrakiDevir);
    }

    // ═══════════════════════ Muhtasar (MUHSGK) ═══════════════════════

    public MuhtasarResult muhtasar(Long companyId, int year, int month) {
        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.plusMonths(1).minusDays(1);
        BigDecimal gelirDamgaStopaji = single(companyId, "360.01", from, to, true);
        BigDecimal sorumluKdv = single(companyId, "360.03", from, to, true);
        BigDecimal sgkKesinti = single(companyId, "361", from, to, true);
        return new MuhtasarResult(year, month, gelirDamgaStopaji, sorumluKdv, sgkKesinti,
                gelirDamgaStopaji.add(sorumluKdv));
    }

    // ── yardımcılar ──

    private Map<String, BigDecimal> prefixNet(Long companyId, String prefix, LocalDate from, LocalDate to, boolean creditNormal) {
        Map<String, BigDecimal> out = new TreeMap<>();
        for (Object[] r : jelRepository.periodTotalsByPrefix(companyId, prefix, from, to)) {
            BigDecimal d = toBig(r[1]);
            BigDecimal c = toBig(r[2]);
            BigDecimal v = creditNormal ? c.subtract(d) : d.subtract(c);
            if (v.signum() != 0) {
                out.put((String) r[0], v);
            }
        }
        return out;
    }

    private BigDecimal single(Long companyId, String prefix, LocalDate from, LocalDate to, boolean creditNormal) {
        return prefixNet(companyId, prefix, from, to, creditNormal).values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal toBig(Object o) {
        return o == null ? BigDecimal.ZERO : (o instanceof BigDecimal b ? b : new BigDecimal(o.toString()));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public record BaBsRow(String partyName, String taxNumber, BigDecimal amount, int documentCount) {}

    public record BaBsResult(int year, int month, BigDecimal threshold,
            List<BaBsRow> ba, List<BaBsRow> bs, BigDecimal baTotal, BigDecimal bsTotal) {}

    public record KdvResult(int year, int month,
            Map<String, BigDecimal> hesaplananByAccount, Map<String, BigDecimal> indirilecekByAccount,
            BigDecimal hesaplananTotal, BigDecimal indirilecekTotal, BigDecimal oncekiDevir,
            BigDecimal tevkifat, BigDecimal otv, BigDecimal konaklama, BigDecimal oiv,
            BigDecimal odenecekKdv, BigDecimal sonrakiDoneneDevir) {}

    public record MuhtasarResult(int year, int month, BigDecimal gelirDamgaStopaji,
            BigDecimal sorumluSifatiylaKdv, BigDecimal sgkKesinti, BigDecimal toplamStopaj) {}
}
