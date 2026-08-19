package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.engine.PostingContext;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Satin alma faturasi onay akisi (bkz. serp-spec.md SS2.3, SS2.9 ve SS15
 * madde 3): irsaliyeden gelmiyorsa ve PURCH_INV_AUTO_STOCK_ENTRY aciksa stok
 * artisi, otomatik yevmiye kaydi ve (aciksa) urun alis fiyati guncellemesi.
 */
@Service
public class PurchaseInvoiceService {

    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final SystemParameterService systemParameterService;
    private final ProductRepository productRepository;

    public PurchaseInvoiceService(
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            SystemParameterService systemParameterService,
            ProductRepository productRepository) {
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.systemParameterService = systemParameterService;
        this.productRepository = productRepository;
    }

    @Transactional
    public PurchaseInvoice approve(Long purchaseInvoiceId, Long approvedByUserId) {
        PurchaseInvoice invoice = purchaseInvoiceRepository
                .findById(purchaseInvoiceId)
                .orElseThrow(() -> new IllegalArgumentException("Satin alma faturasi bulunamadi: id=" + purchaseInvoiceId));
        if (invoice.getStatus() != DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura onaylanabilir: id=" + purchaseInvoiceId);
        }

        boolean fromDeliveryNote =
                !purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(purchaseInvoiceId).isEmpty();
        boolean autoStockEntry = systemParameterService.getBoolean(invoice.getCompanyId(), "PURCH_INV_AUTO_STOCK_ENTRY", true);
        boolean updateBuyPrice =
                systemParameterService.getBoolean(invoice.getCompanyId(), "PURCH_INV_UPDATE_PRODUCT_BUY_PRICE", false);

        if (!fromDeliveryNote && autoStockEntry) {
            for (PurchaseInvoiceItem item : invoice.getItems()) {
                stockMovementService.recordIn(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_GIRIS,
                        invoice.getId(),
                        item.getQuantity(),
                        item.getUnitPrice());
                if (updateBuyPrice) {
                    updateProductBuyPrice(item);
                }
            }
        }

        invoice.setStatus(DocumentStatus.APPROVED);
        purchaseInvoiceRepository.save(invoice);

        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.PURCHASE_INVOICE_APPROVED)
                .sourceDocumentId(invoice.getId())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grandTotal(invoice.getGrandTotal())
                .entryDate(invoice.getInvoiceDate())
                .createdBy(approvedByUserId)
                .description("Satin Alma Faturasi No: " + invoice.getInvoiceNumber())
                .build();
        journalPostingService.post(context);

        // Cagiran (controller) transaction/session disinda invoice.getItems()'i okuyacagi icin
        // (orn. irsaliyeden gelen faturada stok dongusu calismadigindan) burada kesin initialize edilir.
        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    private void updateProductBuyPrice(PurchaseInvoiceItem item) {
        Product product = productRepository
                .findById(item.getProductId())
                .orElseThrow(() -> new IllegalStateException("Urun bulunamadi: id=" + item.getProductId()));
        product.setPurchasePrice(item.getUnitPrice());
        productRepository.save(product);
    }
}
