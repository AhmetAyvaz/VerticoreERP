package com.serp.service;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.deliverynote.InvoiceDeliveryNote;
import com.serp.domain.deliverynote.PurchaseInvoiceDeliveryNote;
import com.serp.domain.inventory.Product;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.service.PricingCalculator.LineTotals;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Acik irsaliye -&gt; fatura donusturme akisi (bkz. serp-spec.md SS1.3, SS2.3
 * ve SS15 madde 4a). Uretilen fatura stok hareketi tekrar olusturmaz - stok
 * zaten irsaliye olusturulurken dusurulmustur/artirilmistir; bu iliski
 * invoice_delivery_notes / purchase_invoice_delivery_notes ile isaretlenir
 * ve SalesInvoiceService/PurchaseInvoiceService onay aninda bu iliskiyi
 * kontrol ederek stok hareketini atlar.
 *
 * <p>delivery_note_items'ta KDV orani tutulmadigindan (bkz. SS13), donusum
 * sirasinda urun bazinda varsayilan KDV orani (%20, invoice_items'in kendi
 * varsayilanina esit) kullanilir. Acik irsaliyeden faturalandirma dogasi
 * geregi vadeli oldugundan payment_type=CREDIT atanir.
 */
@Service
public class DeliveryNoteToInvoiceService {

    private static final BigDecimal DEFAULT_VAT_RATE = new BigDecimal("20");

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final DocumentNumberingService documentNumberingService;
    private final ProductRepository productRepository;

    public DeliveryNoteToInvoiceService(
            DeliveryNoteRepository deliveryNoteRepository,
            InvoiceRepository invoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            DocumentNumberingService documentNumberingService,
            ProductRepository productRepository) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.documentNumberingService = documentNumberingService;
        this.productRepository = productRepository;
    }

    /**
     * bkz. PROGRESS.md madde 39 (3.A) - Irsaliye kaleminde Birim Fiyat artik OPSIYONEL
     * (irsaliye tutar/KDV icermez, salt bilgi amaclidir); faturaya donusturulurken null ise
     * urunun GUNCEL satis/alis fiyatina dusulur (0 TL'lik sahte bir fatura kalemi uretilmez).
     */
    private BigDecimal resolveUnitPrice(DeliveryNoteItem item, boolean forSales) {
        if (item.getUnitPrice() != null) {
            return item.getUnitPrice();
        }
        Product product = productRepository
                .findById(item.getProductId())
                .orElseThrow(() -> new IllegalStateException("Urun bulunamadi: id=" + item.getProductId()));
        BigDecimal fallback = forSales ? product.getSalesPrice() : product.getPurchasePrice();
        return fallback == null ? BigDecimal.ZERO : fallback;
    }

    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 12 - "Miktar Geçiş Kuralı": Kısmi Kabul edilmiş bir irsaliye
     * faturalaştırılırken satır miktarı "Giden Miktar - Eksik Miktar" olarak otomatik
     * netleştirilir (fark zaten {@link DeliveryNoteService#respondPartiallyAccepted}'te
     * Karantina stoğuna yazılmıştı - burada yalnızca FATURA tutarının doğru netleşmesi
     * sağlanır). {@code acceptedQuantity} doldurulmamışsa (normal/Tam Kabul akışı) satırın
     * kendi miktarı DEĞİŞMEDEN kullanılır. */
    private BigDecimal effectiveQuantity(DeliveryNoteItem item) {
        return item.getAcceptedQuantity() != null ? item.getAcceptedQuantity() : item.getQuantity();
    }

    @Transactional
    public Invoice convertToSalesInvoice(List<Long> deliveryNoteIds, LocalDate invoiceDate) {
        List<DeliveryNote> deliveryNotes = loadOpenDeliveryNotes(deliveryNoteIds);
        DeliveryNote first = deliveryNotes.get(0);

        Invoice invoice = new Invoice();
        invoice.setCompanyId(first.getCompanyId());
        invoice.setInvoiceNumber(
                documentNumberingService.generate(
                        first.getCompanyId(), "SALES_INV_NUMBERING_FORMAT", "FAT", invoiceRepository.count() + 1));
        invoice.setCustomerId(first.getPartyId());
        invoice.setWarehouseId(first.getWarehouseId());
        invoice.setInvoiceDate(invoiceDate);
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(first.getSource());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (DeliveryNote deliveryNote : deliveryNotes) {
            for (DeliveryNoteItem dnItem : deliveryNote.getItems()) {
                BigDecimal unitPrice = resolveUnitPrice(dnItem, true);
                LineTotals totals = PricingCalculator.computeLine(effectiveQuantity(dnItem), unitPrice, null, null, DEFAULT_VAT_RATE);
                InvoiceItem invoiceItem = new InvoiceItem();
                invoiceItem.setProductId(dnItem.getProductId());
                invoiceItem.setQuantity(effectiveQuantity(dnItem));
                invoiceItem.setUnitPrice(unitPrice);
                invoiceItem.setVatRate(DEFAULT_VAT_RATE);
                invoiceItem.setLineTotal(totals.grand());
                invoiceItem.setInvoice(invoice);
                invoice.getItems().add(invoiceItem);
                net = net.add(totals.net());
                vat = vat.add(totals.vat());
            }
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        Invoice savedInvoice = invoiceRepository.save(invoice);

        for (DeliveryNote deliveryNote : deliveryNotes) {
            deliveryNote.setStatus(DeliveryNoteStatus.INVOICED);
            deliveryNoteRepository.save(deliveryNote);
            invoiceDeliveryNoteRepository.save(new InvoiceDeliveryNote(savedInvoice.getId(), deliveryNote.getId()));
        }

        return savedInvoice;
    }

    @Transactional
    public PurchaseInvoice convertToPurchaseInvoice(List<Long> deliveryNoteIds, LocalDate invoiceDate) {
        List<DeliveryNote> deliveryNotes = loadOpenDeliveryNotes(deliveryNoteIds);
        DeliveryNote first = deliveryNotes.get(0);

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(first.getCompanyId());
        invoice.setInvoiceNumber(
                documentNumberingService.next("AFAT", invoiceDate.getYear(), purchaseInvoiceRepository.count() + 1));
        invoice.setSupplierId(first.getPartyId());
        invoice.setWarehouseId(first.getWarehouseId());
        invoice.setInvoiceDate(invoiceDate);

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (DeliveryNote deliveryNote : deliveryNotes) {
            for (DeliveryNoteItem dnItem : deliveryNote.getItems()) {
                BigDecimal unitPrice = resolveUnitPrice(dnItem, false);
                LineTotals totals = PricingCalculator.computeLine(effectiveQuantity(dnItem), unitPrice, null, null, DEFAULT_VAT_RATE);
                PurchaseInvoiceItem invoiceItem = new PurchaseInvoiceItem();
                invoiceItem.setProductId(dnItem.getProductId());
                invoiceItem.setQuantity(effectiveQuantity(dnItem));
                invoiceItem.setUnitPrice(unitPrice);
                invoiceItem.setVatRate(DEFAULT_VAT_RATE);
                invoiceItem.setLineTotal(totals.grand());
                invoiceItem.setPurchaseInvoice(invoice);
                invoice.getItems().add(invoiceItem);
                net = net.add(totals.net());
                vat = vat.add(totals.vat());
            }
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        PurchaseInvoice savedInvoice = purchaseInvoiceRepository.save(invoice);

        for (DeliveryNote deliveryNote : deliveryNotes) {
            deliveryNote.setStatus(DeliveryNoteStatus.INVOICED);
            deliveryNoteRepository.save(deliveryNote);
            purchaseInvoiceDeliveryNoteRepository.save(
                    new PurchaseInvoiceDeliveryNote(savedInvoice.getId(), deliveryNote.getId()));
        }

        return savedInvoice;
    }

    private List<DeliveryNote> loadOpenDeliveryNotes(List<Long> deliveryNoteIds) {
        List<DeliveryNote> deliveryNotes = deliveryNoteRepository.findAllById(deliveryNoteIds);
        if (deliveryNotes.size() != deliveryNoteIds.size()) {
            throw new IllegalArgumentException("Bir veya daha fazla irsaliye bulunamadi");
        }
        deliveryNotes.forEach(dn -> {
            if (dn.getStatus() != DeliveryNoteStatus.OPEN) {
                throw new IllegalStateException("Sadece OPEN durumundaki irsaliyeler faturaya donusturulebilir: id=" + dn.getId());
            }
        });
        // bkz. PROGRESS.md madde 39 - "Coklu Irsaliye Birlestirme": birlestirilen tum
        // irsaliyeler AYNI cariye ait olmak zorundadir, aksi halde uretilen tek fatura
        // yanlis cariye (ilk irsaliyenin carisine) atfedilir. Frontend zaten yalnizca
        // ayni cariye ait secimlere izin verir - burasi sinir/API seviyesinde ayni
        // kontrolu tekrarlayan bir savunma katmanidir (bkz. FieldDefinitionValidationService
        // ile ayni "frontend + backend ikisi de dogrular" ilkesi).
        long distinctParties = deliveryNotes.stream().map(DeliveryNote::getPartyId).distinct().count();
        if (distinctParties > 1) {
            throw new IllegalArgumentException("Birlestirilen irsaliyelerin tumu ayni cariye ait olmalidir");
        }
        return deliveryNotes;
    }
}
