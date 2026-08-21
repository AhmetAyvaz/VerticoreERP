package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.engine.PostingContext;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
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
    private final SupplierRepository supplierRepository;

    public PurchaseInvoiceService(
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            SystemParameterService systemParameterService,
            ProductRepository productRepository,
            SupplierRepository supplierRepository) {
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.systemParameterService = systemParameterService;
        this.productRepository = productRepository;
        this.supplierRepository = supplierRepository;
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

        // bkz. PROGRESS.md madde 39 - Supplier.balance daha once hicbir yerde guncellenmiyordu
        // (SalesInvoiceService.approve() ile ayni denetimde bulundu); onayda ARTIRILMASI, iptalde
        // "cari borc dusmeli" gereksiniminin dogru calismasi icin gereklidir.
        if (invoice.getSupplierId() != null) {
            Supplier supplier = supplierRepository.findById(invoice.getSupplierId()).orElse(null);
            if (supplier != null) {
                supplier.setBalance(nz(supplier.getBalance()).add(invoice.getGrandTotal()));
                supplierRepository.save(supplier);
            }
        }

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

    /**
     * bkz. PROGRESS.md madde 39 - Onaylanmis satin alma faturasinin iptali: stok ters kayitla
     * (FATURA_IPTAL) geri dusurulur, tedarikci cari bakiyesi dusurulur, orijinal yevmiye kaydinin
     * tersi (PURCHASE_INVOICE_CANCELLED posting_rule'i, bkz. V18) islenir.
     */
    @Transactional
    public PurchaseInvoice cancelApproved(Long purchaseInvoiceId, Long cancelledByUserId) {
        PurchaseInvoice invoice = purchaseInvoiceRepository
                .findById(purchaseInvoiceId)
                .orElseThrow(() -> new IllegalArgumentException("Satin alma faturasi bulunamadi: id=" + purchaseInvoiceId));
        if (invoice.getStatus() != DocumentStatus.APPROVED) {
            throw new IllegalStateException("Sadece APPROVED durumundaki fatura iptal edilebilir: id=" + purchaseInvoiceId);
        }

        boolean fromDeliveryNote =
                !purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(purchaseInvoiceId).isEmpty();
        boolean autoStockEntry = systemParameterService.getBoolean(invoice.getCompanyId(), "PURCH_INV_AUTO_STOCK_ENTRY", true);
        if (!fromDeliveryNote && autoStockEntry) {
            for (PurchaseInvoiceItem item : invoice.getItems()) {
                stockMovementService.recordOut(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_IPTAL,
                        invoice.getId(),
                        item.getQuantity(),
                        item.getUnitPrice());
            }
        }

        if (invoice.getSupplierId() != null) {
            Supplier supplier = supplierRepository.findById(invoice.getSupplierId()).orElse(null);
            if (supplier != null) {
                supplier.setBalance(nz(supplier.getBalance()).subtract(invoice.getGrandTotal()));
                supplierRepository.save(supplier);
            }
        }

        invoice.setStatus(DocumentStatus.CANCELLED);
        purchaseInvoiceRepository.save(invoice);

        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.PURCHASE_INVOICE_CANCELLED)
                .sourceDocumentId(invoice.getId())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grandTotal(invoice.getGrandTotal())
                .entryDate(java.time.LocalDate.now())
                .createdBy(cancelledByUserId)
                .description("Satin Alma Faturasi Iptali No: " + invoice.getInvoiceNumber())
                .build();
        journalPostingService.post(context);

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

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
