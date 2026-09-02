package com.serp.service.pricing;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingSide;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.JournalEntryRepository;
import com.serp.service.PricingCalculator;
import com.serp.service.SystemParameterService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 7 - spec §8 "Muhasebe ve Vergi Entegrasyon Matrisi (TDHP Coupling)".
 *
 * <p><b>RULE-004</b>: Pricing Engine, Tax Engine ve Accounting Engine'den TAM bağımsızdır. Bu
 * köprü Pricing Engine'i ÇAĞIRMAZ - yalnızca faturanın satırlarına <i>kalıcı olarak yazılmış</i>
 * fiyat alanlarını ({@code base_unit_price} / {@code net_unit_price} snapshot'ı) ve klasik
 * kalem iskontolarını ({@link PricingCalculator}) okur.
 *
 * <p>spec §8.1 - Satış Faturası TDHP: mevcut otomatik yevmiye fişi iskontoyu 600'ün içinde
 * netleştiriyordu (600 = matrah). Bu köprü, belge onaylandığında oluşan dengeli fişe
 * <b>toplamsal</b> bir reklasifikasyon uygular:
 * <pre>
 *   600 YURT İÇİ SATIŞLAR   +D  (matrah -&gt; BRÜT satışa yükseltilir, KDV oranına göre bölünür)
 *   611 SATIŞ İSKONTOLARI(-) +D  (toplam iskonto, tek satır - Borç)
 * </pre>
 * Fiş dengede kalır (kredi += D via 600, borç += D via 611). İskonto YOKSA (klasik iskontosuz
 * fatura ya da snapshot'sız fatura) HİÇBİR ŞEY yapmaz - sıfır regresyon.
 *
 * <p>spec §8.2 - Satın Alma Faturası: ticari alış iskontoları zaten stok maliyetinden
 * düşülüyor (153 = NET_TOTAL borç); değişiklik gerekmez.
 */
@Service
public class PricingAccountingBridge {

    /** KDV oranı (%) → TDHP 600/611 alt hesap eki (VatRateAccountRouter ile AYNI tablo). */
    private static final Map<Integer, String> RATE_SUFFIX = Map.of(
            0, "00", 1, "01", 8, "08", 10, "10", 18, "18", 20, "20");

    private final JournalEntryRepository journalEntryRepository;
    private final SystemParameterService systemParameterService;

    public PricingAccountingBridge(
            JournalEntryRepository journalEntryRepository,
            SystemParameterService systemParameterService) {
        this.journalEntryRepository = journalEntryRepository;
        this.systemParameterService = systemParameterService;
    }

    /** Onay fişi: satış 600 Alacak tarafında, 611 Borç. */
    @Transactional
    public void reclassifySalesDiscountsOnApproval(JournalEntry entry, Invoice invoice) {
        reclassify(entry, invoice, PostingSide.CREDIT);
    }

    /** İptal/storno fişi: taraflar ters (600 Borç, 611 Alacak) - onay fişini tam karşılar. */
    @Transactional
    public void reclassifySalesDiscountsOnCancellation(JournalEntry entry, Invoice invoice) {
        reclassify(entry, invoice, PostingSide.DEBIT);
    }

    private void reclassify(JournalEntry entry, Invoice invoice, PostingSide salesSide) {
        if (entry == null || invoice.getItems() == null || invoice.getItems().isEmpty()) {
            return;
        }
        Map<String, BigDecimal> discountBySuffix = discountByRateSuffix(invoice);
        BigDecimal totalDiscount = discountBySuffix.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalDiscount.signum() <= 0) {
            return; // iskontosuz belge - dokunma
        }

        String discountAccount = systemParameterService
                .getString(invoice.getCompanyId(), "ACCOUNTING_SALES_DISCOUNT_ACCOUNT", "611.01");
        PostingSide discountSide = salesSide == PostingSide.CREDIT ? PostingSide.DEBIT : PostingSide.CREDIT;

        // 600.xx: matrah -> brüt (KDV oranına göre, mevcut satırı büyüterek ya da yeni satır ekleyerek)
        for (Map.Entry<String, BigDecimal> e : discountBySuffix.entrySet()) {
            if (e.getValue().signum() <= 0) {
                continue;
            }
            bumpOrAddLine(entry, "600." + e.getKey(), salesSide, e.getValue());
        }
        // 611 SATIŞ İSKONTOLARI (-): tek konsolide satır
        bumpOrAddLine(entry, discountAccount, discountSide, totalDiscount);

        journalEntryRepository.save(entry);
    }

    /** Faturanın KDV oranı ekine ({@code "20"}, {@code "10"} ...) göre toplam iskonto tutarı. */
    private Map<String, BigDecimal> discountByRateSuffix(Invoice invoice) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (InvoiceItem it : invoice.getItems()) {
            BigDecimal qtyMult = nz(it.getQuantity())
                    .multiply(it.getUnitMultiplier() == null ? BigDecimal.ONE : it.getUnitMultiplier());

            // (a) Pricing Engine snapshot iskontosu: (baz birim fiyat - net birim fiyat) × miktar
            BigDecimal peDiscount = BigDecimal.ZERO;
            if (it.getBaseUnitPrice() != null && it.getNetUnitPrice() != null
                    && it.getBaseUnitPrice().compareTo(it.getNetUnitPrice()) > 0) {
                peDiscount = it.getBaseUnitPrice().subtract(it.getNetUnitPrice()).multiply(qtyMult);
            }

            // (b) Klasik kalem iskontosu (discount1/discount2/discountAmount): brüt - net
            BigDecimal gross = nz(it.getQuantity()).multiply(nz(it.getUnitPrice())).multiply(
                    it.getUnitMultiplier() == null ? BigDecimal.ONE : it.getUnitMultiplier());
            PricingCalculator.LineTotals t = PricingCalculator.computeLine(
                    it.getQuantity(), it.getUnitPrice(), it.getDiscount1(), it.getDiscount2(),
                    it.getDiscountAmount(), it.getVatRate(),
                    it.getUnitMultiplier() == null ? BigDecimal.ONE : it.getUnitMultiplier());
            BigDecimal classicDiscount = gross.subtract(t.net()).max(BigDecimal.ZERO);

            BigDecimal lineDiscount = peDiscount.add(classicDiscount).setScale(2, RoundingMode.HALF_UP);
            if (lineDiscount.signum() <= 0) {
                continue;
            }
            out.merge(rateSuffix(it.getVatRate()), lineDiscount, BigDecimal::add);
        }
        return out;
    }

    private static void bumpOrAddLine(JournalEntry entry, String accountCode, PostingSide side, BigDecimal amount) {
        for (JournalEntryLine l : entry.getLines()) {
            if (!accountCode.equals(l.getAccountCode())) {
                continue;
            }
            boolean lineIsDebit = l.getDebit() != null && l.getDebit().signum() != 0;
            boolean lineIsCredit = l.getCredit() != null && l.getCredit().signum() != 0;
            if (side == PostingSide.DEBIT && (lineIsDebit || !lineIsCredit)) {
                l.setDebit(nz(l.getDebit()).add(amount));
                return;
            }
            if (side == PostingSide.CREDIT && (lineIsCredit || !lineIsDebit)) {
                l.setCredit(nz(l.getCredit()).add(amount));
                return;
            }
        }
        JournalEntryLine line = new JournalEntryLine();
        line.setAccountCode(accountCode);
        if (side == PostingSide.DEBIT) {
            line.setDebit(amount);
        } else {
            line.setCredit(amount);
        }
        entry.addLine(line);
    }

    private static String rateSuffix(BigDecimal vatRate) {
        int r = nz(vatRate).setScale(0, RoundingMode.HALF_UP).intValueExact();
        return RATE_SUFFIX.getOrDefault(r, "01");
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
