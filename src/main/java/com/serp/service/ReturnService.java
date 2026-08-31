package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.InvoiceItem;
import com.serp.engine.PostingContext;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Satis/alis iadesi onay akisi (bkz. serp-spec.md SS1.13, SS2.8 ve SS15
 * madde 4d): stok hareketi (IADE_GIRIS/IADE_CIKIS) + otomatik yevmiye
 * kaydi. Bu servis yalnizca SALES_RETURN_DOCUMENT_MODE / PURCH_RETURN_
 * DOCUMENT_MODE = CREDIT_NOTE iken kullanilir; NEGATIVE_INVOICE modunda
 * iade ayri bir belge uretmez, mevcut Sales/PurchaseInvoiceService.approve()
 * negatif miktar/tutarla tekrar calisarak dogal bir ters kayit olusturur
 * (bkz. SS9.3 "Not").
 *
 * <p>bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
 * EKRANLARI REFACTORING" master prompt bölüm 2/3/4 - bu görevden ÖNCE {@link #approve} yalnızca
 * stok hareketi + yevmiye postalıyordu; Cari Bakiye entegrasyonu HİÇ yoktu ve stok hareketine
 * (satış iadesinde) YANLIŞLIKLA iadenin FATURA/satış fiyatı "maliyet" olarak yazılıyordu (bkz.
 * GÖREV bölüm 2 "Faturadaki satış fiyatı stok maliyeti olarak yazılmamalıdır" - gerçek bir hata,
 * kod okunarak doğrulandı). Bu görevle: (a) satış iadesinde stok girişi artık ürünün GERÇEK
 * maliyetiyle (orijinal faturanın satır-snapshot'ı varsa ONUNLA, yoksa ürünün güncel
 * `purchasePrice`siyle) kayıtlanır, (b) Cari Hesap bakiyesi SalesInvoiceService/
 * PurchaseInvoiceService'teki AYNI doğrudan `customer.setBalance()`/`supplier.setBalance()`
 * deseniyle güncellenir, (c) STMM ters kaydı (153/621, V44 - {@link
 * com.serp.domain.accounting.AmountBasis#COST_TOTAL}) otomatik yevmiye fişine eklenir. TÜM bu
 * adımlar (stok + cari + yevmiye) HALEN TEK bir {@code @Transactional} metod içindedir (ACID) -
 * herhangi bir adımda hata olursa TÜMÜ rollback olur.
 */
@Service
public class ReturnService {

    private final CreditNoteRepository creditNoteRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final DomainEventDispatcher domainEventDispatcher;
    private final InvoiceRepository invoiceRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;

    public ReturnService(
            CreditNoteRepository creditNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            DomainEventDispatcher domainEventDispatcher,
            InvoiceRepository invoiceRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository) {
        this.creditNoteRepository = creditNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.domainEventDispatcher = domainEventDispatcher;
        this.invoiceRepository = invoiceRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public CreditNote approve(Long creditNoteId, Long approvedByUserId) {
        CreditNote creditNote = creditNoteRepository
                .findById(creditNoteId)
                .orElseThrow(() -> new IllegalArgumentException("Iade belgesi bulunamadi: id=" + creditNoteId));
        if (creditNote.getStatus() != DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki iade onaylanabilir: id=" + creditNoteId);
        }

        // bkz. sınıf yorumu (a) - satış iadesinde orijinal faturanın satır-bazlı maliyet
        // snapshot'ı (varsa) önceden yüklenir; ürün başına tek sorgu (N+1 önleyici).
        Map<Long, BigDecimal> originalUnitCostByProduct = creditNote.getDirection() == Direction.SALES
                ? originalSalesUnitCostByProduct(creditNote.getOriginalInvoiceId())
                : Map.of();

        StockMovementType movementType =
                creditNote.getDirection() == Direction.SALES ? StockMovementType.IADE_GIRIS : StockMovementType.IADE_CIKIS;
        BigDecimal costTotal = BigDecimal.ZERO;
        // bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - iade kalemlerini KDV oranına göre
        // gruplayıp matrah/KDV/maliyet kırılımı üretilir (VatRateAccountRouter: 610.xx / 391.xx /
        // 153.xx satırları doğru KDV alt hesabına bölünür). Satış ve alış iadesi AYNI yardımcı.
        java.util.List<VatBreakdownFactory.Line> breakdownLines = new java.util.ArrayList<>();
        for (CreditNoteItem item : creditNote.getItems()) {
            PricingCalculator.LineTotals lineTotals = PricingCalculator.computeLine(
                    item.getQuantity(), item.getUnitPrice(), null, null, item.getVatRate());
            BigDecimal lineCost = BigDecimal.ZERO;
            if (creditNote.getDirection() == Direction.SALES) {
                // bkz. GÖREV bölüm 2 "Envanter Giriş Maliyeti Kuralları" - stoğa DÖNEN malın
                // maliyeti, iadenin (satış/kredi) fiyatı DEĞİL, ürünün GERÇEK maliyetidir.
                BigDecimal unitCost = resolveSalesReturnUnitCost(item.getProductId(), originalUnitCostByProduct);
                stockMovementService.recordIn(
                        creditNote.getCompanyId(), item.getProductId(), creditNote.getWarehouseId(), movementType,
                        creditNote.getId(), item.getQuantity(), unitCost);
                lineCost = item.getQuantity().multiply(unitCost);
                costTotal = costTotal.add(lineCost);
            } else {
                stockMovementService.recordOut(
                        creditNote.getCompanyId(), item.getProductId(), creditNote.getWarehouseId(), movementType,
                        creditNote.getId(), item.getQuantity(), item.getUnitPrice());
            }
            breakdownLines.add(new VatBreakdownFactory.Line(
                    item.getVatRate(), lineTotals.net(), lineTotals.vat(), lineCost));
        }

        creditNote.setStatus(DocumentStatus.APPROVED);
        creditNoteRepository.save(creditNote);

        // bkz. sınıf yorumu (b) - GÖREV bölüm 3 "Cari Bakiye Entegrasyonu": SalesInvoiceService/
        // PurchaseInvoiceService'teki AYNI doğrudan `setBalance()` deseni (bkz. o servislerdeki
        // iptal/ters-kayıt yolları) - CariMovementService BİLİNÇLİ olarak KULLANILMADI (o servis
        // yalnızca MANUEL yevmiye fişleri için, bkz. JournalEntryController; otomatik postalanan
        // fatura/iade akışları HER ZAMAN carinin `balance` alanını DOĞRUDAN günceller).
        applyCariBalanceDelta(creditNote);

        PostingEventType eventType = creditNote.getDirection() == Direction.SALES
                ? PostingEventType.SALES_RETURN_APPROVED
                : PostingEventType.PURCHASE_RETURN_APPROVED;

        PostingContext context = PostingContext.builder()
                .companyId(creditNote.getCompanyId())
                .eventType(eventType)
                .sourceDocumentId(creditNote.getId())
                .netTotal(creditNote.getNetTotal())
                .vatTotal(creditNote.getVatTotal())
                .grandTotal(creditNote.getGrandTotal())
                .vatBreakdown(VatBreakdownFactory.from(breakdownLines))
                // bkz. sınıf yorumu (c) - yalnızca SALES_RETURN_APPROVED'ın posting_rule'ı
                // (id=3, V44) bu bazı kullanır; PURCHASE_RETURN_APPROVED (id=5) hiç referans
                // etmez, 0 gönderilmesi ZARARSIZDIR.
                .costTotal(costTotal)
                .entryDate(creditNote.getCreditNoteDate())
                .createdBy(approvedByUserId)
                // bkz. AUDIT_REPORT.md v5 - JournalPostingService'in 120/320 satırına parti
                // damgalaması için (Muavin Defter/Cari Ekstre filtresi).
                .partyType(creditNote.getPartyType())
                .partyId(creditNote.getPartyId())
                .description("Iade No: " + creditNote.getCreditNoteNumber())
                .build();
        journalPostingService.post(context);

        domainEventDispatcher.publish(DomainEvent.of(
                DomainEventType.RETURN_APPROVED,
                creditNote.getCompanyId(),
                Map.of(
                        "creditNoteId", creditNote.getId(),
                        "creditNoteNumber", creditNote.getCreditNoteNumber(),
                        "direction", creditNote.getDirection().name(),
                        "grandTotal", creditNote.getGrandTotal())));

        return creditNote;
    }

    /** bkz. GÖREV bölüm 2 - `source_invoice_id` varsa orijinal satış faturasındaki maliyet
     * bedeli (satır-bazlı {@code unit_cost} snapshot'ı, V44) kullanılır; snapshot NULL ise
     * (migration'dan önceki eski satırlar) VEYA sıfırdan (orijinal faturasız) bir iade
     * kesiliyorsa, ürünün GÜNCEL `purchasePrice`sine (bu ERP'nin "Stok Ağırlıklı Ortalama
     * Maliyeti"ne en yakın gerçek karşılığı, bkz. V44 migration yorumu) geri düşülür. */
    private BigDecimal resolveSalesReturnUnitCost(Long productId, Map<Long, BigDecimal> originalUnitCostByProduct) {
        BigDecimal fromOriginalInvoice = originalUnitCostByProduct.get(productId);
        if (fromOriginalInvoice != null) {
            return fromOriginalInvoice;
        }
        return productRepository.findById(productId).map(Product::getPurchasePrice).orElse(BigDecimal.ZERO);
    }

    private Map<Long, BigDecimal> originalSalesUnitCostByProduct(Long originalInvoiceId) {
        if (originalInvoiceId == null) {
            return Map.of();
        }
        return invoiceRepository
                .findById(originalInvoiceId)
                .map(inv -> inv.getItems().stream()
                        .filter(it -> it.getUnitCost() != null)
                        .collect(java.util.stream.Collectors.toMap(
                                InvoiceItem::getProductId, InvoiceItem::getUnitCost, (a, b) -> a)))
                .orElse(Map.of());
    }

    /** bkz. sınıf yorumu (b). Yön kuralı GÖREV bölüm 3 ile BİREBİR: Satış İadesi müşterinin
     * bize olan borcunu AZALTIR (customer.balance -= grandTotal - SalesInvoiceService'in
     * iptal/ters-kayıt yolundaki AYNI yön); Satın Alma İadesi tedarikçiye olan borcumuzu
     * AZALTIR (supplier.balance -= grandTotal - PurchaseInvoiceService'teki AYNI yön). */
    private void applyCariBalanceDelta(CreditNote creditNote) {
        if (creditNote.getDirection() == Direction.SALES) {
            if (creditNote.getPartyId() == null) {
                return;
            }
            Customer customer = customerRepository.findById(creditNote.getPartyId()).orElse(null);
            if (customer != null) {
                customer.setBalance(nz(customer.getBalance()).subtract(creditNote.getGrandTotal()));
                customerRepository.save(customer);
            }
        } else {
            Supplier supplier = supplierRepository.findById(creditNote.getPartyId()).orElse(null);
            if (supplier != null) {
                supplier.setBalance(nz(supplier.getBalance()).subtract(creditNote.getGrandTotal()));
                supplierRepository.save(supplier);
            }
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
