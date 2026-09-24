package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.vansales.Vehicle;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.VehicleRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sicak satis (arac/rota satisi) kaydi (bkz. serp-spec.md SS1.11 ve SS15
 * madde 4c). SALES_VAN_SALES_DOCUMENT_TYPE parametresine gore satis aninda
 * acik irsaliye ya da dogrudan fatura uretir; her iki durumda da belge
 * source='VAN_SALES' ve aracin kendi warehouse_id'si ile olusur. Faz 1'de
 * online/senkron.
 */
@Service
public class VanSalesService {

    public record VanSaleLine(Long productId, BigDecimal quantity, BigDecimal unitPrice, BigDecimal vatRate) {}

    private final VehicleRepository vehicleRepository;
    private final SystemParameterService systemParameterService;
    private final DeliveryNoteService deliveryNoteService;
    private final SalesInvoiceService salesInvoiceService;
    private final InvoiceRepository invoiceRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final DocumentNumberingService documentNumberingService;

    public VanSalesService(
            VehicleRepository vehicleRepository,
            SystemParameterService systemParameterService,
            DeliveryNoteService deliveryNoteService,
            SalesInvoiceService salesInvoiceService,
            InvoiceRepository invoiceRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            DocumentNumberingService documentNumberingService) {
        this.vehicleRepository = vehicleRepository;
        this.systemParameterService = systemParameterService;
        this.deliveryNoteService = deliveryNoteService;
        this.salesInvoiceService = salesInvoiceService;
        this.invoiceRepository = invoiceRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.documentNumberingService = documentNumberingService;
    }

    @Transactional
    public Object createSale(Long vehicleId, Long customerId, List<VanSaleLine> lines, Long createdByUserId) {
        Vehicle vehicle = vehicleRepository
                .findById(vehicleId)
                .orElseThrow(() -> new IllegalArgumentException("Arac bulunamadı: id=" + vehicleId));

        // bkz. AUDIT_REPORT.md v5 bulgu 2.1 - eskiden SALES_VAN_SALES_ENABLED hiçbir yerde
        // (ne menüde ne API'de) okunmuyordu.
        if (!systemParameterService.getBoolean(vehicle.getCompanyId(), "SALES_VAN_SALES_ENABLED", true)) {
            throw new BusinessRuleViolationException("Araç Üstü Satış (Van Sales) modülü bu şirket için kapalı.");
        }

        String documentType =
                systemParameterService.getString(vehicle.getCompanyId(), "SALES_VAN_SALES_DOCUMENT_TYPE", "OPEN_DELIVERY_NOTE");

        if ("DIRECT_INVOICE".equals(documentType)) {
            return createDirectInvoice(vehicle, customerId, lines, createdByUserId);
        }
        return createOpenDeliveryNote(vehicle, customerId, lines);
    }

    private Invoice createDirectInvoice(Vehicle vehicle, Long customerId, List<VanSaleLine> lines, Long createdByUserId) {
        LocalDate today = LocalDate.now();
        Invoice invoice = new Invoice();
        invoice.setCompanyId(vehicle.getCompanyId());
        invoice.setInvoiceNumber(
                documentNumberingService.generate(
                        vehicle.getCompanyId(), "SALES_INV_NUMBERING_FORMAT", "VANFAT", invoiceRepository.count() + 1));
        invoice.setCustomerId(customerId);
        invoice.setWarehouseId(vehicle.getWarehouseId());
        invoice.setInvoiceDate(today);
        invoice.setPaymentType(PaymentType.CASH);
        invoice.setSource(DocumentSource.VAN_SALES);
        invoice.setCreatedBy(createdByUserId);
        invoice.setCreatedAt(LocalDateTime.now());

        BigDecimal netTotal = BigDecimal.ZERO;
        BigDecimal vatTotal = BigDecimal.ZERO;
        for (VanSaleLine line : lines) {
            InvoiceItem item = new InvoiceItem();
            item.setProductId(line.productId());
            item.setQuantity(line.quantity());
            item.setUnitPrice(line.unitPrice());
            item.setVatRate(line.vatRate());
            BigDecimal lineNet = line.unitPrice().multiply(line.quantity());
            BigDecimal lineVat = lineNet.multiply(line.vatRate()).divide(new BigDecimal("100"));
            item.setLineTotal(lineNet.add(lineVat));
            item.setInvoice(invoice);
            invoice.getItems().add(item);
            netTotal = netTotal.add(lineNet);
            vatTotal = vatTotal.add(lineVat);
        }
        invoice.setNetTotal(netTotal);
        invoice.setVatTotal(vatTotal);
        invoice.setGrandTotal(netTotal.add(vatTotal));

        Invoice saved = invoiceRepository.save(invoice);
        salesInvoiceService.approve(saved.getId(), createdByUserId);
        return saved;
    }

    private DeliveryNote createOpenDeliveryNote(Vehicle vehicle, Long customerId, List<VanSaleLine> lines) {
        DeliveryNote deliveryNote = new DeliveryNote();
        deliveryNote.setCompanyId(vehicle.getCompanyId());
        deliveryNote.setDirection(Direction.SALES);
        deliveryNote.setDeliveryNoteNumber(
                documentNumberingService.generate(
                        vehicle.getCompanyId(), "SALES_DN_NUMBERING_FORMAT", "VANIRS", deliveryNoteRepository.count() + 1));
        deliveryNote.setPartyType(PartyType.CUSTOMER);
        deliveryNote.setPartyId(customerId);
        deliveryNote.setWarehouseId(vehicle.getWarehouseId());
        deliveryNote.setDeliveryDate(LocalDate.now());
        deliveryNote.setSource(DocumentSource.VAN_SALES);

        for (VanSaleLine line : lines) {
            DeliveryNoteItem item = new DeliveryNoteItem();
            item.setProductId(line.productId());
            item.setQuantity(line.quantity());
            item.setUnitPrice(line.unitPrice());
            item.setDeliveryNote(deliveryNote);
            deliveryNote.getItems().add(item);
        }

        return deliveryNoteService.create(deliveryNote);
    }
}
