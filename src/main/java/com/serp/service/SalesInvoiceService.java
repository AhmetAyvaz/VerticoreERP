package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.engine.PostingContext;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PaymentRepository;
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

    public SalesInvoiceService(
            InvoiceRepository invoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            CashBankAccountResolverService cashBankAccountResolverService,
            CashBankAccountRepository cashBankAccountRepository,
            PaymentRepository paymentRepository) {
        this.invoiceRepository = invoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.cashBankAccountResolverService = cashBankAccountResolverService;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.paymentRepository = paymentRepository;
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
}
