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
    private final ExchangeRateService exchangeRateService;

    @org.springframework.beans.factory.annotation.Autowired
    private AccountRoleService accountRoleService;

    public TaxDeclarationService(EntityManager em, JournalEntryLineRepository jelRepository,
            SystemParameterService systemParameterService, ExchangeRateService exchangeRateService) {
        this.em = em;
        this.jelRepository = jelRepository;
        this.systemParameterService = systemParameterService;
        this.exchangeRateService = exchangeRateService;
    }

    // ═══════════════════════ Ba / Bs ═══════════════════════

    public BaBsResult baBs(Long companyId, int year, int month) {
        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.plusMonths(1);
        BigDecimal threshold = systemParameterService.getBigDecimal(companyId, "TAX_BABS_THRESHOLD", new BigDecimal("5000"));

        // bkz. test.md 2. tur BUG-R2-003 - eskiden yalnızca CANCELLED hariç tutuluyordu → DRAFT +
        // PENDING_APPROVAL (onaylanmamış) faturalar da Ba/Bs özetine giriyordu (gerçek dışı, çoğu
        // zaman onaylılardan büyük bir tutar). Yalnızca APPROVED sayılır.
        // bkz. BUG-R2-004 - net_total belge para biriminde; Ba/Bs TL cinsinden olmalı → para birimi
        // + tarih bazında satış kuruyla TL'ye çevrilir (partyRows içinde).
        List<BaBsRow> bs = partyRows(
                "SELECT COALESCE(c.company_name, CONCAT('#', i.customer_id)), c.tax_number, "
                        + "COALESCE(i.net_total,0), i.currency, i.invoice_date "
                        + "FROM invoices i LEFT JOIN customers c ON c.id = i.customer_id "
                        + "WHERE i.company_id = :cid AND i.is_deleted = false AND i.status = 'APPROVED' "
                        + "AND i.invoice_date >= :from AND i.invoice_date < :to",
                companyId, from, to, threshold);

        List<BaBsRow> ba = partyRows(
                "SELECT COALESCE(s.company_name, CONCAT('#', pi.supplier_id)), s.tax_number, "
                        + "COALESCE(pi.net_total,0), pi.currency, pi.invoice_date "
                        + "FROM purchase_invoices pi LEFT JOIN suppliers s ON s.id = pi.supplier_id "
                        + "WHERE pi.company_id = :cid AND pi.is_deleted = false AND pi.status = 'APPROVED' "
                        + "AND pi.invoice_date >= :from AND pi.invoice_date < :to",
                companyId, from, to, threshold);

        return new BaBsResult(year, month, threshold,
                ba, bs,
                ba.stream().map(BaBsRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                bs.stream().map(BaBsRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @SuppressWarnings("unchecked")
    private List<BaBsRow> partyRows(String sql, Long companyId, LocalDate from, LocalDate to, BigDecimal threshold) {
        // bkz. BUG-R2-004 - satır satır fatura döndürülür; her biri belge para birimi/tarihiyle
        // TL'ye çevrilir, sonra taraf (VKN varsa VKN, yoksa ad) bazında toplanır. Bu, aynı VKN'li
        // mükerrer cari kayıtlarının da GİB'in yaptığı gibi TEK satırda birleşmesini sağlar.
        List<Object[]> rows = em.createNativeQuery(sql)
                .setParameter("cid", companyId)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
        Map<String, BaBsRow> byParty = new java.util.LinkedHashMap<>();
        for (Object[] r : rows) {
            String name = (String) r[0];
            String taxNumber = (String) r[1];
            BigDecimal net = toBig(r[2]);
            String currency = r[3] == null ? "TRY" : r[3].toString();
            LocalDate docDate = r[4] == null ? from : ((java.sql.Date) r[4]).toLocalDate();
            BigDecimal tryAmount = "TRY".equalsIgnoreCase(currency)
                    ? net
                    : net.multiply(exchangeRateService.buyingRateInTry(companyId, currency, docDate))
                            .setScale(2, java.math.RoundingMode.HALF_UP);
            String key = (taxNumber != null && !taxNumber.isBlank()) ? "V:" + taxNumber.trim() : "N:" + name;
            BaBsRow cur = byParty.get(key);
            if (cur == null) {
                byParty.put(key, new BaBsRow(name, taxNumber, tryAmount, 1));
            } else {
                byParty.put(key, new BaBsRow(cur.partyName(), cur.taxNumber(),
                        cur.amount().add(tryAmount), cur.documentCount() + 1));
            }
        }
        List<BaBsRow> out = new ArrayList<>();
        for (BaBsRow row : byParty.values()) {
            if (row.amount().compareTo(threshold) >= 0) {
                out.add(row);
            }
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
        BigDecimal tevkifat = single(companyId, accountRoleService.codeOf(companyId, com.serp.domain.accounting.AccountRole.PURCHASE_WITHHOLDING_VAT_PAYABLE), from, to, true);
        BigDecimal otv = single(companyId, accountRoleService.codeOf(companyId, com.serp.domain.accounting.AccountRole.SPECIAL_TAX_PAYABLE_360_05), from, to, true);
        BigDecimal konaklama = single(companyId, accountRoleService.codeOf(companyId, com.serp.domain.accounting.AccountRole.ACCOMMODATION_TAX_PAYABLE), from, to, true);
        BigDecimal oiv = single(companyId, accountRoleService.codeOf(companyId, com.serp.domain.accounting.AccountRole.OIV_PAYABLE_360_07), from, to, true);

        BigDecimal hesaplananTotal = hesaplanan.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal indirilecekTotal = indirilecek.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        // bkz. test.md 2. tur BUG-R2-005 - eskiden netBalanceAsOf DRAFT/iptal fişleri de sayıyordu.
        BigDecimal oncekiDevir = nz(jelRepository.netBalanceAsOfPosted(companyId, accountRoleService.codeOf(companyId, com.serp.domain.accounting.AccountRole.VAT_CARRY_190), from.minusDays(1)));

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
        BigDecimal gelirDamgaStopaji = single(companyId, accountRoleService.codeOf(companyId, com.serp.domain.accounting.AccountRole.INCOME_STAMP_TAX_PAYABLE_360_01), from, to, true);
        BigDecimal sorumluKdv = single(companyId, accountRoleService.codeOf(companyId, com.serp.domain.accounting.AccountRole.PURCHASE_WITHHOLDING_VAT_PAYABLE), from, to, true);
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
