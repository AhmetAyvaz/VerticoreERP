package com.serp.service;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.PaymentType;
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

    public SalesRuleValidationService(
            SystemParameterService systemParameterService,
            CustomerRepository customerRepository,
            InvoiceRepository invoiceRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            FieldDefinitionRepository fieldDefinitionRepository,
            SalesOrderRepository salesOrderRepository) {
        this.systemParameterService = systemParameterService;
        this.customerRepository = customerRepository;
        this.invoiceRepository = invoiceRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.fieldDefinitionRepository = fieldDefinitionRepository;
        this.salesOrderRepository = salesOrderRepository;
    }

    /** SALES_CUST_RISK_EXCEEDED_ACTION: ALLOW, WARN_AND_ALLOW, BLOCK. */
    public void validateRiskLimit(Long companyId, Long customerId, BigDecimal newInvoiceGrandTotal) {
        String action = systemParameterService.getString(companyId, "SALES_CUST_RISK_EXCEEDED_ACTION", "ALLOW");
        if ("ALLOW".equals(action) || customerId == null) {
            return;
        }
        Customer customer = customerRepository
                .findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Musteri bulunamadi: id=" + customerId));
        if (customer.getRiskLimit() == null || customer.getRiskLimit().signum() <= 0) {
            return;
        }
        // bkz. PROGRESS madde 130 (test.md OBS-C-007) - risk projeksiyonu artık yalnız
        // cari bakiye + yeni belgeyi değil, cari bakiyeye HENÜZ yansımamış taahhütleri de
        // içerir: onaylı ama GİB-onayı beklenen faturalar (daima) + açık onaylı siparişler
        // (SALES_RISK_INCLUDE_OPEN_ORDERS=true ise; siparişten üretilen faturayla çift
        // sayımı önlemek için varsayılan kapalı).
        BigDecimal unconfirmedInvoices = nz(invoiceRepository.sumApprovedNotConfirmedTotal(companyId, customerId));
        BigDecimal openOrders = BigDecimal.ZERO;
        if (systemParameterService.getBoolean(companyId, "SALES_RISK_INCLUDE_OPEN_ORDERS", false)) {
            openOrders = nz(salesOrderRepository.sumOpenOrderTotal(companyId, customerId));
        }
        BigDecimal projectedBalance = customer.getBalance()
                .add(nz(newInvoiceGrandTotal))
                .add(unconfirmedInvoices)
                .add(openOrders);
        if (projectedBalance.compareTo(customer.getRiskLimit()) > 0 && "BLOCK".equals(action)) {
            throw new BusinessRuleViolationException(
                    "Musteri risk limiti asiliyor: limit=" + customer.getRiskLimit()
                            + ", tahmini bakiye=" + projectedBalance
                            + " (cari bakiye " + customer.getBalance()
                            + " + yeni belge " + nz(newInvoiceGrandTotal)
                            + " + acik faturalar " + unconfirmedInvoices
                            + (openOrders.signum() > 0 ? " + acik siparisler " + openOrders : "") + ")");
        }
        // WARN_AND_ALLOW: Faz 1'de ayri bir uyari kanali olmadigindan islem engellenmeden devam eder.
    }

    /**
     * SALES_INV_MAX_DISCOUNT_PERCENT tanimliysa iskonto toplaminin bunu
     * asmadigini dogrular. [GUNCELLENDI - v7] Bu parametre field_definitions'a
     * tasindi (bkz. serp-spec.md SS4.2, migration V8); kaynak artik
     * field_definitions (screen_key=sales.invoices.form, field_key=iskonto_1,
     * max_value) - eski system_parameters okumasi kaldirilirsa bu kontrol
     * sessizce devre disi kalirdi, bu yuzden kaynak degistirildi, kontrolun
     * kendisi (mantigi) aynen korundu.
     */
    public void validateMaxDiscount(Long companyId, BigDecimal discount1, BigDecimal discount2) {
        BigDecimal maxDiscount = fieldDefinitionRepository
                .findByCompanyIdAndScreenKeyAndFieldKeyAndIsDeletedFalse(companyId, "sales.invoices.form", "iskonto_1")
                .map(f -> f.getMaxValue())
                .orElse(null);
        if (maxDiscount == null) {
            return;
        }
        BigDecimal totalDiscount = nz(discount1).add(nz(discount2));
        if (totalDiscount.compareTo(maxDiscount) > 0) {
            throw new BusinessRuleViolationException(
                    "Iskonto orani izin verilen maksimumu asiyor: " + totalDiscount + "% > " + maxDiscount + "%");
        }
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
            throw new BusinessRuleViolationException(
                    "Musterinin vadesi gecmis odenmemis faturasi var (policy=" + policy + ")");
        }
    }

    /** SALES_DN_DEADLINE_ACTION=BLOCK_NEW_DN ise, SALES_DN_INVOICING_DEADLINE_DAYS'i asan acik irsaliyesi olan taraf icin yeni irsaliye engellenir. */
    public void validateDeliveryNoteDeadline(Long companyId, Long partyId, Direction direction) {
        String action = systemParameterService.getString(companyId, "SALES_DN_DEADLINE_ACTION", "WARN");
        if (!"BLOCK_NEW_DN".equals(action) || partyId == null) {
            return;
        }
        int deadlineDays = systemParameterService.getInteger(companyId, "SALES_DN_INVOICING_DEADLINE_DAYS", 7);
        LocalDate cutoff = LocalDate.now().minusDays(deadlineDays);
        boolean hasOverdueOpenNote = !deliveryNoteRepository
                .findByPartyIdAndDirectionAndStatusAndDeliveryDateBefore(partyId, direction, DeliveryNoteStatus.OPEN, cutoff)
                .isEmpty();
        if (hasOverdueOpenNote) {
            throw new BusinessRuleViolationException(
                    "Taraf icin faturalandirma suresi (" + deadlineDays + " gun) gecmis acik irsaliye var; yeni irsaliye engellendi");
        }
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
