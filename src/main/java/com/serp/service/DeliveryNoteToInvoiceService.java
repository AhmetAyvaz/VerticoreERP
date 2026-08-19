package com.serp.service;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.deliverynote.InvoiceDeliveryNote;
import com.serp.domain.deliverynote.PurchaseInvoiceDeliveryNote;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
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
 */
@Service
public class DeliveryNoteToInvoiceService {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final DocumentNumberingService documentNumberingService;

    public DeliveryNoteToInvoiceService(
            DeliveryNoteRepository deliveryNoteRepository,
            InvoiceRepository invoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            DocumentNumberingService documentNumberingService) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.documentNumberingService = documentNumberingService;
    }

    @Transactional
    public Invoice convertToSalesInvoice(List<Long> deliveryNoteIds, LocalDate invoiceDate) {
        List<DeliveryNote> deliveryNotes = loadOpenDeliveryNotes(deliveryNoteIds);
        DeliveryNote first = deliveryNotes.get(0);

        Invoice invoice = new Invoice();
        invoice.setCompanyId(first.getCompanyId());
        invoice.setInvoiceNumber(documentNumberingService.next("FAT", invoiceDate.getYear(), invoiceRepository.count() + 1));
        invoice.setCustomerId(first.getPartyId());
        invoice.setWarehouseId(first.getWarehouseId());
        invoice.setInvoiceDate(invoiceDate);
        invoice.setSource(first.getSource());

        for (DeliveryNote deliveryNote : deliveryNotes) {
            for (DeliveryNoteItem dnItem : deliveryNote.getItems()) {
                InvoiceItem invoiceItem = new InvoiceItem();
                invoiceItem.setProductId(dnItem.getProductId());
                invoiceItem.setQuantity(dnItem.getQuantity());
                invoiceItem.setUnitPrice(dnItem.getUnitPrice());
                invoiceItem.setInvoice(invoice);
                invoice.getItems().add(invoiceItem);
            }
        }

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

        for (DeliveryNote deliveryNote : deliveryNotes) {
            for (DeliveryNoteItem dnItem : deliveryNote.getItems()) {
                PurchaseInvoiceItem invoiceItem = new PurchaseInvoiceItem();
                invoiceItem.setProductId(dnItem.getProductId());
                invoiceItem.setQuantity(dnItem.getQuantity());
                invoiceItem.setUnitPrice(dnItem.getUnitPrice());
                invoiceItem.setPurchaseInvoice(invoice);
                invoice.getItems().add(invoiceItem);
            }
        }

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
        return deliveryNotes;
    }
}
