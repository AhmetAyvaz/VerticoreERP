package com.serp.service;

import com.serp.domain.order.PurchaseOrderInvoice;
import com.serp.domain.order.SalesOrderInvoice;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.PurchaseOrderInvoiceRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOrderInvoiceRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.security.CurrentUser;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 162 FAZ 1 - {@link OfferOrderLinkService} ile AYNI "stateless resync"
 * deseni, aşağı yönde (Sipariş → doğrudan/irsaliyesiz Fatura). {@code Invoice}/{@code
 * PurchaseInvoice} ilişkisiz tipler olduğundan iki ayrı public overload olarak sağlanır (tek bir
 * ortak arayüz/generic'e zorlamak yapay bir soyutlama olurdu - bkz. plan notu).
 *
 * <p>Madde 162 Karar 1 gereği yalnızca DRAFT faturada çağrılır - o aşamada sipariş kalemi
 * {@code invoicedQuantity}'si henüz artırılmamıştır (bu yalnızca fatura ONAYINDA,
 * {@code OrderFulfillmentService} tarafından yapılır), bu yüzden bağlantı kurma/kaldırma salt
 * ilişkiseldir.
 */
@Service
public class OrderInvoiceLinkService {

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderInvoiceRepository salesOrderInvoiceRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository;
    private final AuditLogService auditLogService;

    public OrderInvoiceLinkService(
            SalesOrderRepository salesOrderRepository,
            SalesOrderInvoiceRepository salesOrderInvoiceRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository,
            AuditLogService auditLogService) {
        this.salesOrderRepository = salesOrderRepository;
        this.salesOrderInvoiceRepository = salesOrderInvoiceRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.purchaseOrderInvoiceRepository = purchaseOrderInvoiceRepository;
        this.auditLogService = auditLogService;
    }

    /** bkz. PROGRESS madde 162 FAZ 5 - bağlantı kopuşu/kuruluşu audit izi. */
    private void audit(String eventType, String invoiceEntity, Long companyId, Long invoiceId, Long orderId) {
        String verb = "SOURCE_DOCUMENT_LINKED".equals(eventType) ? "kuruldu" : "kaldırıldı";
        auditLogService.info(
                companyId, eventType,
                "Fatura #" + invoiceId + " bağlantısı Sipariş #" + orderId + " ile " + verb + ".",
                invoiceEntity, invoiceId, CurrentUser.get().userId());
    }

    @Transactional
    public void sync(Invoice invoice) {
        List<Long> srcItemIds = invoice.getItems().stream()
                .map(InvoiceItem::getSourceOrderItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Set<Long> nowIds =
                srcItemIds.isEmpty() ? Set.of() : new HashSet<>(salesOrderRepository.findOrderIdsByItemIds(srcItemIds));
        List<SalesOrderInvoice> existingJoins = salesOrderInvoiceRepository.findByIdInvoiceId(invoice.getId());
        Set<Long> wasIds = new HashSet<>();
        for (SalesOrderInvoice j : existingJoins) {
            wasIds.add(j.getId().getOrderId());
        }
        for (Long orderId : nowIds) {
            if (!wasIds.contains(orderId)) {
                salesOrderInvoiceRepository.save(new SalesOrderInvoice(orderId, invoice.getId()));
                audit("SOURCE_DOCUMENT_LINKED", DocumentChainService.SALES_INVOICE, invoice.getCompanyId(), invoice.getId(), orderId);
            }
        }
        for (SalesOrderInvoice j : existingJoins) {
            if (!nowIds.contains(j.getId().getOrderId())) {
                salesOrderInvoiceRepository.delete(j);
                audit("SOURCE_DOCUMENT_UNLINKED", DocumentChainService.SALES_INVOICE, invoice.getCompanyId(), invoice.getId(), j.getId().getOrderId());
            }
        }
    }

    @Transactional
    public void revertAll(Invoice invoice) {
        salesOrderInvoiceRepository.findByIdInvoiceId(invoice.getId()).forEach(j -> {
            salesOrderInvoiceRepository.delete(j);
            audit("SOURCE_DOCUMENT_UNLINKED", DocumentChainService.SALES_INVOICE, invoice.getCompanyId(), invoice.getId(), j.getId().getOrderId());
        });
    }

    @Transactional
    public void sync(PurchaseInvoice invoice) {
        List<Long> srcItemIds = invoice.getItems().stream()
                .map(PurchaseInvoiceItem::getSourceOrderItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Set<Long> nowIds =
                srcItemIds.isEmpty() ? Set.of() : new HashSet<>(purchaseOrderRepository.findOrderIdsByItemIds(srcItemIds));
        List<PurchaseOrderInvoice> existingJoins = purchaseOrderInvoiceRepository.findByIdPurchaseInvoiceId(invoice.getId());
        Set<Long> wasIds = new HashSet<>();
        for (PurchaseOrderInvoice j : existingJoins) {
            wasIds.add(j.getId().getOrderId());
        }
        for (Long orderId : nowIds) {
            if (!wasIds.contains(orderId)) {
                purchaseOrderInvoiceRepository.save(new PurchaseOrderInvoice(orderId, invoice.getId()));
                audit("SOURCE_DOCUMENT_LINKED", DocumentChainService.PURCHASE_INVOICE, invoice.getCompanyId(), invoice.getId(), orderId);
            }
        }
        for (PurchaseOrderInvoice j : existingJoins) {
            if (!nowIds.contains(j.getId().getOrderId())) {
                purchaseOrderInvoiceRepository.delete(j);
                audit("SOURCE_DOCUMENT_UNLINKED", DocumentChainService.PURCHASE_INVOICE, invoice.getCompanyId(), invoice.getId(), j.getId().getOrderId());
            }
        }
    }

    @Transactional
    public void revertAll(PurchaseInvoice invoice) {
        purchaseOrderInvoiceRepository.findByIdPurchaseInvoiceId(invoice.getId()).forEach(j -> {
            purchaseOrderInvoiceRepository.delete(j);
            audit("SOURCE_DOCUMENT_UNLINKED", DocumentChainService.PURCHASE_INVOICE, invoice.getCompanyId(), invoice.getId(), j.getId().getOrderId());
        });
    }
}
