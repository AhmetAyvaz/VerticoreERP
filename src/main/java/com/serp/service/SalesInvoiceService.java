package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.engine.PostingContext;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PaymentRepository;
import com.serp.repository.ProductRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Satis faturasi onay akisi (bkz. serp-spec.md SS1.3 ve SS15 madde 3): stok
 * dususu (irsaliyeden gelmemisse), otomatik yevmiye kaydi ve pesin
 * faturalarda tahsilat kaydi.
 */
@Service
public class SalesInvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final CashBankAccountResolverService cashBankAccountResolverService;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final PaymentRepository paymentRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final SystemParameterService systemParameterService;

    public SalesInvoiceService(
            InvoiceRepository invoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            CashBankAccountResolverService cashBankAccountResolverService,
            CashBankAccountRepository cashBankAccountRepository,
            PaymentRepository paymentRepository,
            ProductRepository productRepository,
            CustomerRepository customerRepository,
            SystemParameterService systemParameterService) {
        this.invoiceRepository = invoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.cashBankAccountResolverService = cashBankAccountResolverService;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.paymentRepository = paymentRepository;
        this.productRepository = productRepository;
        this.customerRepository = customerRepository;
        this.systemParameterService = systemParameterService;
    }

    @Transactional
    public Invoice approve(Long invoiceId, Long approvedByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadi: id=" + invoiceId));
        if (invoice.getStatus() != DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura onaylanabilir: id=" + invoiceId);
        }

        // Irsaliyeden uretilen faturalar stok hareketi tekrar olusturmaz (bkz. SS1.3).
        boolean fromDeliveryNote = !invoiceDeliveryNoteRepository.findByIdInvoiceId(invoiceId).isEmpty();
        if (!fromDeliveryNote) {
            // bkz. PROGRESS.md madde 40 - GÖREV bölüm 3.B.2 "izin verilmiyorsa... engellensin":
            // bu on-kontrol artik INV_ALLOW_NEGATIVE_STOCK parametresini okur; yalnizca BLOCK
            // politikasinda calisir (ALLOW/WARN_AND_ALLOW'da atlanir, StockMovementService.recordOut
            // zaten ayni parametreyi kendi icinde tekrar uygular - DeliveryNoteService'teki davranisla
            // simetrik hale getirildi). BLOCK'ta ise Taslakta stok dusmez; onaya/GiB'e Gonder
            // asamasinda dusurulmeden ONCE tum kalemler icin yeterlilik TEK GECISTE kontrol edilir
            // (tum kalemler basarili olmadan HICBIRI dusurulmez - kismi/tutarsiz stok hareketi
            // olusmasi engellenir).
            String stockPolicy = systemParameterService.getString(invoice.getCompanyId(), "INV_ALLOW_NEGATIVE_STOCK", "ALLOW");
            if ("BLOCK".equals(stockPolicy)) {
                for (InvoiceItem item : invoice.getItems()) {
                    Product product = productRepository
                            .findById(item.getProductId())
                            .orElseThrow(() -> new IllegalArgumentException("Urun bulunamadi: id=" + item.getProductId()));
                    if (product.getCurrentStock().compareTo(item.getQuantity()) < 0) {
                        throw new BusinessRuleViolationException(
                                product.getProductName() + " icin stok yetersiz (mevcut: " + product.getCurrentStock()
                                        + ", istenen: " + item.getQuantity() + "). Fatura onaylanamadi.");
                    }
                }
            }
            for (InvoiceItem item : invoice.getItems()) {
                stockMovementService.recordOut(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_CIKIS,
                        invoice.getId(),
                        item.getQuantity(),
                        item.getUnitPrice());
            }
        }

        invoice.setStatus(DocumentStatus.APPROVED);
        invoiceRepository.save(invoice);

        // bkz. PROGRESS.md madde 39 - musteri cari bakiyesi (Customer.balance) daha once HICBIR
        // yerde guncellenmiyordu (denetimde bulundu - her zaman 0 kaliyordu); fatura iptalinde
        // "cari borc dusmeli" gereksinimi ancak onayda ONCE dogru sekilde ARTIRILIRSA anlamli olur.
        if (invoice.getCustomerId() != null) {
            Customer customer = customerRepository.findById(invoice.getCustomerId()).orElse(null);
            if (customer != null) {
                customer.setBalance(nz(customer.getBalance()).add(invoice.getGrandTotal()));
                customerRepository.save(customer);
            }
        }

        Map<String, Object> extraFields = new HashMap<>();
        if (invoice.getPaymentType() != null) {
            extraFields.put("payment_type", invoice.getPaymentType().name());
        }
        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.SALES_INVOICE_APPROVED)
                .source(invoice.getSource())
                .sourceDocumentId(invoice.getId())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grandTotal(invoice.getGrandTotal())
                .entryDate(invoice.getInvoiceDate())
                .createdBy(approvedByUserId)
                .description("Satis Faturasi No: " + invoice.getInvoiceNumber())
                .extraFields(extraFields)
                .build();
        journalPostingService.post(context);

        if (invoice.getPaymentType() == PaymentType.CASH) {
            recordCashCollection(invoice, approvedByUserId);
        }

        // Cagiran (controller) transaction/session disinda invoice.getItems()'i okuyacagi icin
        // (orn. irsaliyeden gelen faturada stok dongusu calismadigindan) burada kesin initialize edilir.
        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    private void recordCashCollection(Invoice invoice, Long approvedByUserId) {
        CashBankAccount account =
                cashBankAccountResolverService.resolveSalesCashAccount(invoice.getCompanyId(), invoice.getSource());

        Payment payment = new Payment();
        payment.setCompanyId(invoice.getCompanyId());
        payment.setPaymentType(FinancePaymentType.TAHSILAT);
        payment.setPartyType(PartyType.CUSTOMER);
        payment.setPartyId(invoice.getCustomerId());
        payment.setCashBankAccountId(account.getId());
        payment.setAmount(invoice.getGrandTotal());
        payment.setPaymentDate(invoice.getInvoiceDate());
        payment.setMatchedInvoiceId(invoice.getId());
        payment.setCreatedBy(approvedByUserId);
        payment.setCreatedAt(LocalDateTime.now());
        paymentRepository.save(payment);

        account.setCurrentBalance(account.getCurrentBalance().add(invoice.getGrandTotal()));
        cashBankAccountRepository.save(account);
    }

    /**
     * bkz. PROGRESS.md madde 39 - Onaylanmis (resmi) bir faturanin GiB Iptal/Itiraz akisi:
     * stok otomatik olarak ters kayitla (FATURA_IPTAL) geri deponaya eklenir, musteri cari
     * bakiyesi dusurulur ve orijinal yevmiye kaydinin BIREBIR tersi (SALES_INVOICE_CANCELLED
     * posting_rule'i, bkz. V18) islenir - DeliveryNoteService.cancel() ile ayni "otomatik ters
     * kayit, manuel duzeltme gerekmez" desenini izler (serp-spec.md ilke #10).
     */
    @Transactional
    public Invoice cancelApproved(Long invoiceId, Long cancelledByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadi: id=" + invoiceId));
        if (invoice.getStatus() != DocumentStatus.APPROVED) {
            throw new IllegalStateException("Sadece APPROVED durumundaki fatura iptal edilebilir: id=" + invoiceId);
        }

        boolean fromDeliveryNote = !invoiceDeliveryNoteRepository.findByIdInvoiceId(invoiceId).isEmpty();
        if (!fromDeliveryNote) {
            for (InvoiceItem item : invoice.getItems()) {
                stockMovementService.recordIn(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_IPTAL,
                        invoice.getId(),
                        item.getQuantity(),
                        item.getUnitPrice());
            }
        }

        if (invoice.getCustomerId() != null) {
            Customer customer = customerRepository.findById(invoice.getCustomerId()).orElse(null);
            if (customer != null) {
                customer.setBalance(nz(customer.getBalance()).subtract(invoice.getGrandTotal()));
                customerRepository.save(customer);
            }
        }

        if (invoice.getPaymentType() == PaymentType.CASH) {
            CashBankAccount account =
                    cashBankAccountResolverService.resolveSalesCashAccount(invoice.getCompanyId(), invoice.getSource());
            account.setCurrentBalance(account.getCurrentBalance().subtract(invoice.getGrandTotal()));
            cashBankAccountRepository.save(account);
        }

        invoice.setStatus(DocumentStatus.CANCELLED);
        invoiceRepository.save(invoice);

        Map<String, Object> extraFields = new HashMap<>();
        if (invoice.getPaymentType() != null) {
            extraFields.put("payment_type", invoice.getPaymentType().name());
        }
        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.SALES_INVOICE_CANCELLED)
                .source(invoice.getSource())
                .sourceDocumentId(invoice.getId())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grandTotal(invoice.getGrandTotal())
                .entryDate(java.time.LocalDate.now())
                .createdBy(cancelledByUserId)
                .description("Fatura Iptali No: " + invoice.getInvoiceNumber())
                .extraFields(extraFields)
                .build();
        journalPostingService.post(context);

        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
