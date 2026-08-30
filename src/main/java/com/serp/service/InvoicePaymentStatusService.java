package com.serp.service;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.Payment;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.sales.Invoice;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PaymentRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "PERSONEL FORMU VE FATURA YÖNETİMİ HATA DÜZELTME & REFACTORING" master prompt bölüm 3
 * (Fatura Ödeme Statüsü - Açık/Kapalı Mimarisi, V48). {@link AgingAnalysisService}/{@link
 * SupplierAgingAnalysisService}'in FIFO algoritmasının (bkz. o sınıfların javadoc'u) BİREBİR
 * aynısını, İKİ farkla genelleştirir:
 * <ol>
 *   <li>"aging raporu"na özgü CREDIT+dueDate filtresi yerine bir partinin TÜM onaylı
 *   (APPROVED) faturaları kapsanır - PEŞİN (CASH) satış faturaları da DAHİLDİR, çünkü
 *   {@code SalesInvoiceService#recordCashCollection} onay ANINDA zaten faturaya doğrudan
 *   eşlenmiş (matchedInvoiceId) bir Payment yaratır; aşağıdaki STEP 1 bu tahsilatı otomatik
 *   düşüp faturayı KAPALI'ya çeker - ayrı bir "CASH ise doğrudan kapat" özel-durumuna GEREK
 *   YOKTUR. {@code PurchaseInvoice}'ta (satış tarafının aksine) bir paymentType/CASH ayrımı
 *   hiç yok (bkz. PurchaseInvoiceRepository#findOpenApprovedForAging javadoc'u) - TÜM alış
 *   faturaları zaten aynı, tek yoldan (bir Tahsilat/Ödeme kaydıyla eşleşerek) kapanır.</li>
 *   <li>Sonuç, rapor DTO'suna değil doğrudan {@code Invoice.paymentStatus}/{@code
 *   remainingBalance} (ve PurchaseInvoice eşdeğerleri) alanlarına YAZILIR (persist edilir) -
 *   fatura listesi her sayfa yüklemesinde FIFO'yu YENİDEN HESAPLAMAZ, yalnızca bu servisin
 *   tetiklendiği ANLARDA (fatura onayı, tahsilat/ödeme oluşturma, tahsilat/ödeme iptali - bkz.
 *   SalesInvoiceService#approve, PurchaseInvoiceService#approve, PaymentController#create/
 *   #cancel) güncellenir.</li>
 * </ol>
 * Alan KULLANICI TARAFINDAN DOĞRUDAN DEĞİŞTİRİLEMEZ (bkz. GÖREV bölüm 3.B "İş Mantığı Guard") -
 * hiçbir controller endpoint'i bu alanları request body'den KABUL ETMEZ, yalnızca bu servis
 * yazar.
 */
@Service
public class InvoicePaymentStatusService {

    public static final String ACIK = "ACIK";
    public static final String KAPALI = "KAPALI";

    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PaymentRepository paymentRepository;

    public InvoicePaymentStatusService(
            InvoiceRepository invoiceRepository, PurchaseInvoiceRepository purchaseInvoiceRepository, PaymentRepository paymentRepository) {
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public void recomputeForCustomer(Long companyId, Long customerId) {
        if (customerId == null) {
            return;
        }
        List<Invoice> invoices = invoiceRepository.findByCompanyIdAndCustomerIdAndStatusOrderByInvoiceDateAsc(
                companyId, customerId, DocumentStatus.APPROVED);
        if (invoices.isEmpty()) {
            return;
        }

        Map<Long, BigDecimal> remaining = new LinkedHashMap<>();
        for (Invoice inv : invoices) {
            remaining.put(inv.getId(), nz(inv.getGrandTotal()));
        }

        Map<Long, List<Payment>> matchedByInvoice = new LinkedHashMap<>();
        for (Payment p : paymentRepository.findByCompanyIdAndPartyTypeAndStatusOrderByPartyIdAscPaymentDateAsc(
                companyId, PartyType.CUSTOMER, "ACTIVE")) {
            if (!customerId.equals(p.getPartyId())) {
                continue;
            }
            // bkz. PROGRESS madde 114 bölüm 3 - "Fatura onayı artık cariyi OTOMATİK kapatmaz":
            // yalnızca DOĞRUDAN eşlenmiş (matchedInvoiceId) ödemeler VE Cari Bakiye Mahsup
            // kayıtları faturayı kapatır. Eşlenmemiş "serbest avans havuzu" ARTIK bir faturaya
            // kendiliğinden yapışmaz - kullanıcı bunu açıkça "Bakiyeden Öde (Mahsup Et)"
            // aksiyonuyla (BalanceOffsetController) bir eşlenmiş kayda dönüştürmelidir.
            if (p.getMatchedInvoiceId() != null) {
                matchedByInvoice.computeIfAbsent(p.getMatchedInvoiceId(), k -> new ArrayList<>()).add(p);
            }
        }

        applyFifo(invoices, remaining, matchedByInvoice, BigDecimal.ZERO, Invoice::getId);

        for (Invoice inv : invoices) {
            BigDecimal rem = remaining.get(inv.getId()).setScale(2, RoundingMode.HALF_UP);
            inv.setRemainingBalance(rem);
            inv.setPaymentStatus(rem.compareTo(BigDecimal.ZERO) <= 0 ? KAPALI : ACIK);
        }
        invoiceRepository.saveAll(invoices);
    }

    @Transactional
    public void recomputeForSupplier(Long companyId, Long supplierId) {
        if (supplierId == null) {
            return;
        }
        List<PurchaseInvoice> invoices = purchaseInvoiceRepository.findByCompanyIdAndSupplierIdAndStatusOrderByInvoiceDateAsc(
                companyId, supplierId, DocumentStatus.APPROVED);
        if (invoices.isEmpty()) {
            return;
        }

        Map<Long, BigDecimal> remaining = new LinkedHashMap<>();
        for (PurchaseInvoice inv : invoices) {
            remaining.put(inv.getId(), nz(inv.getGrandTotal()));
        }

        Map<Long, List<Payment>> matchedByInvoice = new LinkedHashMap<>();
        for (Payment p : paymentRepository.findByCompanyIdAndPartyTypeAndStatusOrderByPartyIdAscPaymentDateAsc(
                companyId, PartyType.SUPPLIER, "ACTIVE")) {
            if (!supplierId.equals(p.getPartyId())) {
                continue;
            }
            // bkz. PROGRESS madde 114 bölüm 3 - bkz. recomputeForCustomer AYNI yorum.
            if (p.getMatchedInvoiceId() != null) {
                matchedByInvoice.computeIfAbsent(p.getMatchedInvoiceId(), k -> new ArrayList<>()).add(p);
            }
        }

        applyFifo(invoices, remaining, matchedByInvoice, BigDecimal.ZERO, PurchaseInvoice::getId);

        for (PurchaseInvoice inv : invoices) {
            BigDecimal rem = remaining.get(inv.getId()).setScale(2, RoundingMode.HALF_UP);
            inv.setRemainingBalance(rem);
            inv.setPaymentStatus(rem.compareTo(BigDecimal.ZERO) <= 0 ? KAPALI : ACIK);
        }
        purchaseInvoiceRepository.saveAll(invoices);
    }

    /** bkz. AgingAnalysisService#computeOpenInvoicesByCustomer - AYNI iki adımlı FIFO: (1)
     * doğrudan eşlenmiş ödemeler kendi faturasından düşülür, (2) eşlenmemiş havuz en eski
     * (liste zaten invoiceDate ASC) faturadan başlanarak dağıtılır. */
    private <T> void applyFifo(
            List<T> invoices, Map<Long, BigDecimal> remaining, Map<Long, List<Payment>> matchedByInvoice, BigDecimal pool, java.util.function.Function<T, Long> idOf) {
        for (T inv : invoices) {
            Long id = idOf.apply(inv);
            BigDecimal rem = remaining.get(id);
            for (Payment p : matchedByInvoice.getOrDefault(id, List.of())) {
                rem = rem.subtract(nz(p.getAmount()));
            }
            if (rem.compareTo(BigDecimal.ZERO) < 0) {
                rem = BigDecimal.ZERO;
            }
            remaining.put(id, rem);
        }

        BigDecimal remainingPool = pool;
        for (T inv : invoices) {
            if (remainingPool.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            Long id = idOf.apply(inv);
            BigDecimal rem = remaining.get(id);
            if (rem.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal applied = remainingPool.min(rem);
            remaining.put(id, rem.subtract(applied));
            remainingPool = remainingPool.subtract(applied);
        }
    }

    /** bkz. sınıf yorumu - V48 migration'ı ESKİ faturaları literal olarak "AÇIK" varsayılan
     * bırakır; gerçek/demo verideki tutarlılık için bir kerelik, TÜM şirket için o an var olan
     * gerçek Payment kayıtlarına göre doğru statüyü/kalan bakiyeyi YENİDEN hesaplayan idempotent
     * bir "reconciliation" - bkz. PaymentController#recomputeInvoiceStatuses (deploy sonrası
     * bir kez, elle tetiklenir). */
    @Transactional
    public void recomputeAllForCompany(Long companyId) {
        Set<Long> customerIds = new LinkedHashSet<>();
        for (Invoice inv : invoiceRepository.findByCompanyIdAndStatus(companyId, DocumentStatus.APPROVED)) {
            if (inv.getCustomerId() != null) {
                customerIds.add(inv.getCustomerId());
            }
        }
        for (Long customerId : customerIds) {
            recomputeForCustomer(companyId, customerId);
        }

        Set<Long> supplierIds = new LinkedHashSet<>();
        for (PurchaseInvoice inv : purchaseInvoiceRepository.findByCompanyIdAndStatus(companyId, DocumentStatus.APPROVED)) {
            if (inv.getSupplierId() != null) {
                supplierIds.add(inv.getSupplierId());
            }
        }
        for (Long supplierId : supplierIds) {
            recomputeForSupplier(companyId, supplierId);
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
