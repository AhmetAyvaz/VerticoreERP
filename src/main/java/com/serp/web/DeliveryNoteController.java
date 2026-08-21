package com.serp.web;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DeliveryNoteService;
import com.serp.service.DeliveryNoteToInvoiceService;
import com.serp.service.DocumentNumberingService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.ConvertDeliveryNotesRequest;
import com.serp.web.dto.DeliveryNoteDto;
import com.serp.web.dto.DeliveryNoteItemDto;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.PurchaseInvoiceDto;
import com.serp.web.mapper.DeliveryNoteMapper;
import com.serp.web.mapper.InvoiceMapper;
import com.serp.web.mapper.PurchaseInvoiceMapper;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. serp-spec.md SS1.7/SS1.8 (Satis Acik Irsaliye) ve SS2.6/SS2.7
 * (Satin Alma Acik Irsaliye), SS15 madde 4a/4b.
 */
@RestController
@RequestMapping("/api/delivery-notes")
public class DeliveryNoteController {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final DeliveryNoteService deliveryNoteService;
    private final DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;
    private final DocumentNumberingService documentNumberingService;
    private final DeliveryNoteMapper deliveryNoteMapper;
    private final InvoiceMapper invoiceMapper;
    private final PurchaseInvoiceMapper purchaseInvoiceMapper;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;

    public DeliveryNoteController(
            DeliveryNoteRepository deliveryNoteRepository,
            DeliveryNoteService deliveryNoteService,
            DeliveryNoteToInvoiceService deliveryNoteToInvoiceService,
            DocumentNumberingService documentNumberingService,
            DeliveryNoteMapper deliveryNoteMapper,
            InvoiceMapper invoiceMapper,
            PurchaseInvoiceMapper purchaseInvoiceMapper,
            FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.deliveryNoteService = deliveryNoteService;
        this.deliveryNoteToInvoiceService = deliveryNoteToInvoiceService;
        this.documentNumberingService = documentNumberingService;
        this.deliveryNoteMapper = deliveryNoteMapper;
        this.invoiceMapper = invoiceMapper;
        this.purchaseInvoiceMapper = purchaseInvoiceMapper;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<DeliveryNoteDto> list(@RequestParam(required = false) String direction) {
        Long companyId = CurrentUser.get().companyId();
        return deliveryNoteRepository.findAll().stream()
                .filter(dn -> companyId.equals(dn.getCompanyId()) && !Boolean.TRUE.equals(dn.getIsDeleted()))
                .filter(dn -> direction == null || dn.getDirection().name().equals(direction))
                .map(deliveryNoteMapper::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<DeliveryNoteDto> get(@PathVariable Long id) {
        return deliveryNoteRepository
                .findById(id)
                .map(dn -> ResponseEntity.ok(deliveryNoteMapper.toDto(dn)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public DeliveryNoteDto create(@RequestBody DeliveryNoteDto request) {
        Long companyId = CurrentUser.get().companyId();
        Direction direction = Direction.valueOf(request.getDirection());
        // bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - yalnizca SALES yonu (sales.delivery_notes.form) icin
        // alan kurallari tanimli; PURCHASE yonunde (purchases.delivery_notes.form) henuz hic satir
        // yok, bu yuzden validasyon bir no-op olur (davranis degismez).
        String screenKey = direction == Direction.SALES ? "sales.delivery_notes.form" : "purchases.delivery_notes.form";
        fieldDefinitionValidationService.validateCreate(
                companyId,
                screenKey,
                Map.of(
                        "party_id", request.getPartyId() == null ? "" : request.getPartyId(),
                        "warehouse_id", request.getWarehouseId() == null ? "" : request.getWarehouseId(),
                        "delivery_date", request.getDeliveryDate() == null ? "" : request.getDeliveryDate(),
                        "actual_ship_date", request.getActualShipDate() == null ? "" : request.getActualShipDate(),
                        "vehicle_plate", request.getVehiclePlate() == null ? "" : request.getVehiclePlate(),
                        "carrier_tax_number", request.getCarrierTaxNumber() == null ? "" : request.getCarrierTaxNumber()));

        DeliveryNote deliveryNote = new DeliveryNote();
        deliveryNote.setCompanyId(companyId);
        deliveryNote.setDirection(direction);
        String numberingFormatKey = direction == Direction.SALES ? "SALES_DN_NUMBERING_FORMAT" : "PURCH_DN_NUMBERING_FORMAT";
        deliveryNote.setDeliveryNoteNumber(
                request.getDeliveryNoteNumber() != null
                        ? request.getDeliveryNoteNumber()
                        : documentNumberingService.generate(companyId, numberingFormatKey, "IRS", deliveryNoteRepository.count() + 1));
        deliveryNote.setSource(request.getSource() == null ? DocumentSource.STANDARD : DocumentSource.valueOf(request.getSource()));
        applyRequestToDeliveryNote(deliveryNote, request, companyId, screenKey);

        return deliveryNoteMapper.toDto(deliveryNoteService.create(deliveryNote));
    }

    /** bkz. PROGRESS.md madde 39 - Irsaliye Listesi "Duzenle" aksiyonu: yalnizca OPEN icin. */
    @PutMapping("/{id}")
    public DeliveryNoteDto update(@PathVariable Long id, @RequestBody DeliveryNoteDto request) {
        Long companyId = CurrentUser.get().companyId();
        DeliveryNote existing = deliveryNoteRepository
                .findById(id)
                .filter(dn -> companyId.equals(dn.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadi: id=" + id));
        String screenKey = existing.getDirection() == Direction.SALES ? "sales.delivery_notes.form" : "purchases.delivery_notes.form";

        DeliveryNote patch = new DeliveryNote();
        applyRequestToDeliveryNote(patch, request, companyId, screenKey);

        return deliveryNoteMapper.toDto(deliveryNoteService.update(id, patch));
    }

    private void applyRequestToDeliveryNote(DeliveryNote deliveryNote, DeliveryNoteDto request, Long companyId, String screenKey) {
        fieldDefinitionValidationService.validateCreate(
                companyId,
                screenKey,
                Map.of(
                        "party_id", request.getPartyId() == null ? "" : request.getPartyId(),
                        "warehouse_id", request.getWarehouseId() == null ? "" : request.getWarehouseId(),
                        "delivery_date", request.getDeliveryDate() == null ? "" : request.getDeliveryDate(),
                        "actual_ship_date", request.getActualShipDate() == null ? "" : request.getActualShipDate(),
                        "vehicle_plate", request.getVehiclePlate() == null ? "" : request.getVehiclePlate(),
                        "carrier_tax_number", request.getCarrierTaxNumber() == null ? "" : request.getCarrierTaxNumber()));

        deliveryNote.setPartyType(PartyType.valueOf(request.getPartyType()));
        deliveryNote.setPartyId(request.getPartyId());
        deliveryNote.setWarehouseId(request.getWarehouseId());
        deliveryNote.setDeliveryDate(request.getDeliveryDate());
        deliveryNote.setShippingAddressId(request.getShippingAddressId());
        deliveryNote.setActualShipDate(request.getActualShipDate());
        deliveryNote.setVehiclePlate(request.getVehiclePlate());
        deliveryNote.setCarrierTaxNumber(request.getCarrierTaxNumber());

        for (DeliveryNoteItemDto itemDto : request.getItems()) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    screenKey,
                    Map.of(
                            "product_id", itemDto.getProductId() == null ? "" : itemDto.getProductId(),
                            "quantity", itemDto.getQuantity() == null ? "" : itemDto.getQuantity(),
                            "unit_price", itemDto.getUnitPrice() == null ? "" : itemDto.getUnitPrice()));
            DeliveryNoteItem item = new DeliveryNoteItem();
            item.setProductId(itemDto.getProductId());
            item.setQuantity(itemDto.getQuantity());
            item.setUnitPrice(itemDto.getUnitPrice());
            item.setNotes(itemDto.getNotes());
            item.setUnitMultiplier(itemDto.getUnitMultiplier() == null ? java.math.BigDecimal.ONE : itemDto.getUnitMultiplier());
            item.setIsSecondaryUnit(Boolean.TRUE.equals(itemDto.getIsSecondaryUnit()));
            item.setDeliveryNote(deliveryNote);
            deliveryNote.getItems().add(item);
        }
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<DeliveryNoteDto> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(deliveryNoteMapper.toDto(deliveryNoteService.cancel(id)));
    }

    @PostMapping("/convert-to-sales-invoice")
    public InvoiceDto convertToSalesInvoice(@RequestBody ConvertDeliveryNotesRequest request) {
        return invoiceMapper.toDto(
                deliveryNoteToInvoiceService.convertToSalesInvoice(request.getDeliveryNoteIds(), request.getInvoiceDate()));
    }

    @PostMapping("/convert-to-purchase-invoice")
    public PurchaseInvoiceDto convertToPurchaseInvoice(@RequestBody ConvertDeliveryNotesRequest request) {
        return purchaseInvoiceMapper.toDto(
                deliveryNoteToInvoiceService.convertToPurchaseInvoice(request.getDeliveryNoteIds(), request.getInvoiceDate()));
    }
}
