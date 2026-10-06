package com.serp.service;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.FieldDefinitionRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.SalesOrderRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * Satis kurulumu ekranindaki (SS1.14) is kurali parametrelerini uygular:
 * risk limiti asimi, maksimum iskonto, vade/gecikme (overdue) politikasi ve
 * acik irsaliye faturalandirma suresi asimi (bkz. SS15 ek gorev 8).
 */
@Service
public class SalesRuleValidationService {

    private final SystemParameterService systemParameterService;
    private final CustomerRepository customerRepository;
    private final InvoiceRepository invoiceRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final FieldDefinitionRepository fieldDefinitionRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final WarnAndAllowChannelService warnAndAllowChannelService;
    private final CheckNoteRepository checkNoteRepository;

    public SalesRuleValidationService(
            SystemParameterService systemParameterService,
            CustomerRepository customerRepository,
            InvoiceRepository invoiceRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            FieldDefinitionRepository fieldDefinitionRepository,
            SalesOrderRepository salesOrderRepository,
            WarnAndAllowChannelService warnAndAllowChannelService,
            CheckNoteRepository checkNoteRepository) {
        this.checkNoteRepository = checkNoteRepository;
        this.systemParameterService = systemParameterService;
        this.customerRepository = customerRepository;
        this.invoiceRepository = invoiceRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.fieldDefinitionRepository = fieldDefinitionRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.warnAndAllowChannelService = warnAndAllowChannelService;
    }

    /** Carinin risk durumu: tahmini bakiye = cari bakiye + yeni belge + (parametreyle) açık siparişler + (parametreyle) portföydeki çek/senetler. */
    public record RiskProjection(BigDecimal limit, BigDecimal balance, BigDecimal newTotal, BigDecimal openOrders, BigDecimal portfolioChecks) {
        public BigDecimal projected() {
            return balance.add(newTotal).add(openOrders).add(portfolioChecks);
        }

        public boolean exceeded() {
            return projected().compareTo(limit) > 0;
        }

        public String detail() {
            return "Müşteri risk limiti asiliyor: limit=" + limit + ", tahmini bakiye=" + projected() + " (cari bakiye " + balance + " + yeni belge " + newTotal
                    + (openOrders.signum() > 0 ? " + açık siparisler " + openOrders : "") + (portfolioChecks.signum() > 0 ? " + portföydeki çek/senet " + portfolioChecks : "") + ")";
        }
    }

    /** Risk limiti tanımlı (&gt; 0) carinin tahmini bakiyesi; cari yoksa istisna, limitsizse null. */
    public RiskProjection riskProjection(Long companyId, Long customerId, BigDecimal newTotal) {
        Customer customer = customerRepository
                .findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Müşteri bulunamadı: id=" + customerId));
        if (customer.getRiskLimit() == null || customer.getRiskLimit().signum() <= 0) {
            return null;
        }
        // bkz. test.md SIS-06 - "açık faturalar" terimi customer.balance içinde zaten sayıldığından burada AYRICA eklenmez (çift sayım).
        // Açık onaylı siparişler (SALES_RISK_INCLUDE_OPEN_ORDERS=true ise) ayrı, gerçek bir taahhüttür.
        BigDecimal openOrders = BigDecimal.ZERO;
        if (systemParameterService.getBoolean(companyId, "SALES_RISK_INCLUDE_OPEN_ORDERS", false)) {
            openOrders = nz(salesOrderRepository.sumOpenOrderTotal(companyId, customerId));
        }
        // bkz. Faz S / S1g - alınan çek/senet cariyi alacak yazdığı için bakiye düşer; tahsil edilene kadar risk sürer.
        BigDecimal portfolioChecks = BigDecimal.ZERO;
        if (systemParameterService.getBoolean(companyId, "SALES_RISK_INCLUDE_PORTFOLIO_CHECKS", false)) {
            portfolioChecks = nz(checkNoteRepository.sumOpenReceivedByCustomer(companyId, customerId));
        }
        return new RiskProjection(customer.getRiskLimit(), customer.getBalance(), nz(newTotal), openOrders, portfolioChecks);
    }

    /** SALES_CUST_RISK_EXCEEDED_ACTION: ALLOW, WARN_AND_ALLOW, BLOCK. */
    public void validateRiskLimit(Long companyId, Long customerId, BigDecimal newInvoiceGrandTotal) {
        String action = systemParameterService.getString(companyId, "SALES_CUST_RISK_EXCEEDED_ACTION", "ALLOW");
        if ("ALLOW".equals(action) || customerId == null) {
            return;
        }
        RiskProjection p = riskProjection(companyId, customerId, newInvoiceGrandTotal);
        if (p == null || !p.exceeded()) {
            return;
        }
        if ("BLOCK".equals(action)) {
            throw new BusinessRuleViolationException(p.detail());
        }
        // bkz. PROGRESS madde 131 (test.md GAP-06) - WARN_AND_ALLOW: engellenmez ama iz bırakılır.
        warnAndAllowChannelService.warn(companyId, "RISK_LIMIT_EXCEEDED_WARN", p.detail(), "Customer", customerId, null);
    }

    /** bkz. PROGRESS madde 155 FAZ 10 — geriye dönük uyum sarmalayıcısı. */
    public void validateMaxDiscount(Long companyId, BigDecimal discount1, BigDecimal discount2) {
        validateMaxDiscount(companyId, discount1, discount2, null, null, null, null);
    }

    /** bkz. PROGRESS madde 155 FAZ 10 — 3 kademe iskonto imzası. */
    public void validateMaxDiscount(
            Long companyId, BigDecimal discount1, BigDecimal discount2, BigDecimal discountAmount,
            BigDecimal quantity, BigDecimal unitPrice, BigDecimal unitMultiplier) {
        validateMaxDiscount(companyId, discount1, discount2, null, discountAmount, quantity, unitPrice, unitMultiplier);
    }

    /**
     * bkz. PROGRESS madde 155 FAZ 10 (kullanıcı direktifi) — SABİT % TAVAN KALDIRILDI
     * (eski {@code field_definitions.iskonto_1.max_value} / {@code SALES_INV_MAX_DISCOUNT_PERCENT}).
     * Artık TEK kural: 3 kademe yüzde iskonto zinciri ({@code d1→d2→d3}) + TL sabit indirim
     * ({@code discountAmount}) uygulandıktan sonra satır NET tutarı SIFIRIN ALTINA düşemez.
     * Zincirli iskonto matematiksel olarak %100'ü aşamaz; asıl engellenen: tek alanın &gt; 100
     * olması veya TL indirimin brütü aşması.
     */
    public void validateMaxDiscount(
            Long companyId, BigDecimal discount1, BigDecimal discount2, BigDecimal discount3,
            BigDecimal discountAmount, BigDecimal quantity, BigDecimal unitPrice, BigDecimal unitMultiplier) {
        if (quantity == null || unitPrice == null) {
            return;
        }
        BigDecimal mult = unitMultiplier == null || unitMultiplier.signum() <= 0 ? BigDecimal.ONE : unitMultiplier;
        BigDecimal gross = quantity.multiply(unitPrice).multiply(mult);
        if (gross.signum() <= 0) {
            return;
        }
        BigDecimal afterChain = chain(chain(chain(gross, discount1), discount2), discount3);
        BigDecimal net = afterChain.subtract(nz(discountAmount));
        if (net.signum() < 0) {
            throw new BusinessRuleViolationException(
                    "Toplam iskonto satır brüt tutarını aşıyor (net tutar sıfırın altına düşüyor). "
                            + "İskonto oranlarını (%) veya TL sabit indirimi düşürün.");
        }
    }

    /** amount * (1 - pct/100); pct null/0 ise değişmez, pct>100 ise sonuç negatife düşer. */
    private static BigDecimal chain(BigDecimal amount, BigDecimal pct) {
        if (pct == null || pct.signum() == 0) {
            return amount;
        }
        return amount.multiply(java.math.BigDecimal.valueOf(100).subtract(pct))
                .divide(java.math.BigDecimal.valueOf(100), 6, java.math.RoundingMode.HALF_UP);
    }

    /**
     * SALES_INV_OVERDUE_POLICY: ALLOW, REQUIRE_PIN, BLOCK. Faz 1'de PIN
     * dogrulama mekanizmasi modellenmedigi icin REQUIRE_PIN, BLOCK ile ayni
     * sekilde ele alinir (bkz. Faz 2: tam ekran-bazli akislar).
     */
    public void validateOverduePolicy(Long companyId, Long customerId) {
        String policy = systemParameterService.getString(companyId, "SALES_INV_OVERDUE_POLICY", "ALLOW");
        if ("ALLOW".equals(policy) || customerId == null) {
            return;
        }
        boolean hasOverdueInvoice = !invoiceRepository
                .findByCustomerIdAndStatusAndPaymentTypeAndDueDateBefore(
                        customerId, DocumentStatus.APPROVED, PaymentType.CREDIT, LocalDate.now())
                .isEmpty();
        if (hasOverdueInvoice) {
            // bkz. PROGRESS madde 131 (test.md GAP-06) - WARN_AND_ALLOW: engelleme yerine iz bırak.
            if ("WARN_AND_ALLOW".equals(policy)) {
                warnAndAllowChannelService.warn(companyId, "OVERDUE_INVOICE_WARN",
                        "Müşterinin vadesi gecmis odenmemis faturasi var (policy=WARN_AND_ALLOW)",
                        "Customer", customerId, null);
                return;
            }
            throw new BusinessRuleViolationException(
                    "Müşterinin vadesi gecmis odenmemis faturasi var (policy=" + policy + ")");
        }
    }

    /** SALES_DN_DEADLINE_ACTION=BLOCK_NEW_DN ise, SALES_DN_INVOICING_DEADLINE_DAYS'i asan acik irsaliyesi olan taraf icin yeni irsaliye engellenir. */
    public void validateDeliveryNoteDeadline(Long companyId, Long partyId, Direction direction) {
        String action = systemParameterService.getString(companyId, "SALES_DN_DEADLINE_ACTION", "WARN");
        if (partyId == null || (!"BLOCK_NEW_DN".equals(action) && !"WARN".equals(action) && !"WARN_AND_ALLOW".equals(action))) {
            return;
        }
        int deadlineDays = systemParameterService.getInteger(companyId, "SALES_DN_INVOICING_DEADLINE_DAYS", 7);
        LocalDate cutoff = LocalDate.now().minusDays(deadlineDays);
        boolean hasOverdueOpenNote = !deliveryNoteRepository
                .findByPartyIdAndDirectionAndStatusAndDeliveryDateBefore(partyId, direction, DeliveryNoteStatus.OPEN, cutoff)
                .isEmpty();
        if (!hasOverdueOpenNote) {
            return;
        }
        String detail = "Taraf için faturalandirma suresi (" + deadlineDays + " gun) gecmis açık irsaliye var";
        if ("BLOCK_NEW_DN".equals(action)) {
            throw new BusinessRuleViolationException(detail + "; yeni irsaliye engellendi");
        }
        // bkz. PROGRESS madde 131 (test.md GAP-06) - WARN / WARN_AND_ALLOW: iz bırak, engelleme.
        warnAndAllowChannelService.warn(companyId, "DN_INVOICING_DEADLINE_WARN", detail, "Party", partyId, null);
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
