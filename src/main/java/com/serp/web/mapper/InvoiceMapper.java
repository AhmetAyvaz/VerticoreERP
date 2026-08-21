package com.serp.web.mapper;

import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Invoice entity <-> InvoiceDto donusumu (bkz. controller'lar arasi tekrar onlemek icin). */
@Component
public class InvoiceMapper {

    public InvoiceDto toDto(Invoice invoice) {
        InvoiceDto dto = new InvoiceDto();
        dto.setId(invoice.getId());
        dto.setCompanyId(invoice.getCompanyId());
        dto.setInvoiceNumber(invoice.getInvoiceNumber());
        dto.setCustomerId(invoice.getCustomerId());
        dto.setWarehouseId(invoice.getWarehouseId());
        dto.setInvoiceDate(invoice.getInvoiceDate());
        dto.setDueDate(invoice.getDueDate());
        dto.setPaymentType(invoice.getPaymentType() == null ? null : invoice.getPaymentType().name());
        dto.setStatus(invoice.getStatus().name());
        dto.setEfaturaStatus(invoice.getEfaturaStatus() == null ? null : invoice.getEfaturaStatus().name());
        dto.setNetTotal(invoice.getNetTotal());
        dto.setVatTotal(invoice.getVatTotal());
        dto.setGrandTotal(invoice.getGrandTotal());
        dto.setSource(invoice.getSource().name());
        dto.setCarrierCompany(invoice.getCarrierCompany());
        dto.setDriverName(invoice.getDriverName());
        dto.setVehiclePlate(invoice.getVehiclePlate());
        dto.setInvoiceProfile(invoice.getInvoiceProfile());
        dto.setInvoiceType(invoice.getInvoiceType());
        dto.setWaybillNumber(invoice.getWaybillNumber());
        dto.setOrderNumber(invoice.getOrderNumber());
        dto.setContractNumber(invoice.getContractNumber());
        dto.setBillingAddressId(invoice.getBillingAddressId());
        dto.setCurrency(invoice.getCurrency());
        dto.setNotes(invoice.getNotes());
        List<InvoiceItemDto> items = new ArrayList<>();
        for (InvoiceItem item : invoice.getItems()) {
            InvoiceItemDto itemDto = new InvoiceItemDto();
            itemDto.setProductId(item.getProductId());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setDiscount1(item.getDiscount1());
            itemDto.setDiscount2(item.getDiscount2());
            itemDto.setDiscountAmount(item.getDiscountAmount());
            itemDto.setVatRate(item.getVatRate());
            itemDto.setWithholdingRate(item.getWithholdingRate());
            itemDto.setLineTotal(item.getLineTotal());
            itemDto.setUnitMultiplier(item.getUnitMultiplier());
            itemDto.setIsSecondaryUnit(item.getIsSecondaryUnit());
            items.add(itemDto);
        }
        dto.setItems(items);
        return dto;
    }
}
