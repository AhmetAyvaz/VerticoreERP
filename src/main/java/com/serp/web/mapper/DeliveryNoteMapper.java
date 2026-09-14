package com.serp.web.mapper;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.web.dto.DeliveryNoteDto;
import com.serp.web.dto.DeliveryNoteItemDto;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** DeliveryNote entity <-> DeliveryNoteDto donusumu. */
@Component
public class DeliveryNoteMapper {

    private final com.serp.service.DocumentChainService documentChainService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    public DeliveryNoteMapper(com.serp.service.DocumentChainService documentChainService,
            com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this.documentChainService = documentChainService;
        this.objectMapper = objectMapper;
    }

    /** bkz. PROGRESS madde 184 - edit-reload için kalemin JSON kit-bileşen seçimini geri çözer. */
    private List<com.serp.web.dto.ComponentSerialSelectionDto> parseComponentSerialSelections(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json,
                    new com.fasterxml.jackson.core.type.TypeReference<List<com.serp.web.dto.ComponentSerialSelectionDto>>() {});
        } catch (Exception e) {
            return null;
        }
    }


    public DeliveryNoteDto toDto(DeliveryNote deliveryNote) {
        DeliveryNoteDto dto = new DeliveryNoteDto();
        dto.setId(deliveryNote.getId());
        dto.setCompanyId(deliveryNote.getCompanyId());
        dto.setDirection(deliveryNote.getDirection().name());
        dto.setDeliveryNoteNumber(deliveryNote.getDeliveryNoteNumber());
        dto.setPartyType(deliveryNote.getPartyType().name());
        dto.setPartyId(deliveryNote.getPartyId());
        dto.setWarehouseId(deliveryNote.getWarehouseId());
        dto.setDeliveryDate(deliveryNote.getDeliveryDate());
        dto.setShippingAddressId(deliveryNote.getShippingAddressId());
        dto.setActualShipDate(deliveryNote.getActualShipDate());
        dto.setVehiclePlate(deliveryNote.getVehiclePlate());
        dto.setCarrierTaxNumber(deliveryNote.getCarrierTaxNumber());
        dto.setDriverName(deliveryNote.getDriverName());
        dto.setCarrierTitle(deliveryNote.getCarrierTitle());
        dto.setDriverId(deliveryNote.getDriverId());
        dto.setDriver2Name(deliveryNote.getDriver2Name());
        dto.setDriver2Tckn(deliveryNote.getDriver2Tckn());
        dto.setTrailerPlate(deliveryNote.getTrailerPlate());
        dto.setPackageCount(deliveryNote.getPackageCount());
        dto.setPackageType(deliveryNote.getPackageType());
        dto.setTransportMode(deliveryNote.getTransportMode());
        dto.setDepartureTime(deliveryNote.getDepartureTime());
        dto.setReceiverName(deliveryNote.getReceiverName());
        dto.setReceiverTckn(deliveryNote.getReceiverTckn());
        dto.setIsConsignment(deliveryNote.getIsConsignment());
        dto.setStatus(deliveryNote.getStatus().name());
        dto.setState(deliveryNote.getState() == null ? null : deliveryNote.getState().name());
        dto.setApprovalRejectionReason(deliveryNote.getApprovalRejectionReason());
        dto.setOriginalDeliveryNoteId(deliveryNote.getOriginalDeliveryNoteId());
        dto.setSource(deliveryNote.getSource().name());
        dto.setEttn(deliveryNote.getEttn());
        dto.setGibErrorMessage(deliveryNote.getGibErrorMessage());
        dto.setIntegratorSentAt(deliveryNote.getIntegratorSentAt());
        List<DeliveryNoteItemDto> items = new ArrayList<>();
        for (DeliveryNoteItem item : deliveryNote.getItems()) {
            DeliveryNoteItemDto itemDto = new DeliveryNoteItemDto();
            itemDto.setId(item.getId());
            itemDto.setProductId(item.getProductId());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setNotes(item.getNotes());
            itemDto.setUnitMultiplier(item.getUnitMultiplier());
            itemDto.setUnitCode(item.getUnitCode());
            itemDto.setCatchWeight(item.getCatchWeight());
            itemDto.setLotNo(item.getLotNo());
            itemDto.setSerialNo(item.getSerialNo());
            itemDto.setExpiryDate(item.getExpiryDate());
            itemDto.setComponentSerialSelections(parseComponentSerialSelections(item.getComponentSerialSelectionsJson()));
            itemDto.setSerialNumbers(item.getSerialNumbers() == null || item.getSerialNumbers().isBlank()
                    ? null : List.of(item.getSerialNumbers().split(",")));
            itemDto.setIsSecondaryUnit(item.getIsSecondaryUnit());
            itemDto.setAcceptedQuantity(item.getAcceptedQuantity());
            itemDto.setRejectedQuantity(item.getRejectedQuantity());
            itemDto.setRejectionReason(item.getRejectionReason());
            // bkz. PROGRESS madde 155 FAZ 1 - irsaliye→fatura kalem izleme
            itemDto.setInvoicedQuantity(item.getInvoicedQuantity());
            itemDto.setInvoiceableQuantity(item.getInvoiceableQuantity());
            itemDto.setRemainingInvoiceQuantity(item.getRemainingInvoiceQuantity());
            itemDto.setInvoiceShortClosed(item.isInvoiceShortClosed());
            itemDto.setSourceOrderItemId(item.getSourceOrderItemId());
            // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - iskonto/KDV/fiyat kaynağı/satır notu
            itemDto.setDiscount1(item.getDiscount1());
            itemDto.setDiscount2(item.getDiscount2());
            itemDto.setDiscount3(item.getDiscount3());
            itemDto.setVatRate(item.getVatRate());
            itemDto.setPriceSource(item.getPriceSource());
            itemDto.setLineNote(item.getNotes());
            items.add(itemDto);
        }
        dto.setItems(items);
        // bkz. PROGRESS madde 155 FAZ 1/6 - FATURA DURUMU toplamları
        java.math.BigDecimal invAble = java.math.BigDecimal.ZERO;
        java.math.BigDecimal invDone = java.math.BigDecimal.ZERO;
        for (com.serp.domain.deliverynote.DeliveryNoteItem it : deliveryNote.getItems()) {
            invAble = invAble.add(it.getInvoiceableQuantity() == null ? java.math.BigDecimal.ZERO : it.getInvoiceableQuantity());
            invDone = invDone.add(it.isInvoiceShortClosed()
                    ? it.getInvoiceableQuantity()
                    : (it.getInvoicedQuantity() == null ? java.math.BigDecimal.ZERO : it.getInvoicedQuantity()));
        }
        dto.setInvoiceableQuantityTotal(invAble);
        dto.setInvoicedQuantityTotal(invDone);
        try {
            dto.setRelatedDocuments(documentChainService.relatedSummary(
                    deliveryNote.getCompanyId(), com.serp.service.DocumentChainService.DELIVERY_NOTE, deliveryNote.getId()));
        } catch (RuntimeException ignored) {
        }
        return dto;
    }
}
