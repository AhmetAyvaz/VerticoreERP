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

    private final com.serp.service.DocumentChainService documentChainService;
    private final com.serp.service.edocument.EDocumentDetailService eDocumentDetailService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    public InvoiceMapper(com.serp.service.DocumentChainService documentChainService,
            com.serp.service.edocument.EDocumentDetailService eDocumentDetailService,
            com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this.documentChainService = documentChainService;
        this.eDocumentDetailService = eDocumentDetailService;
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
        dto.setApprovalRejectionReason(invoice.getApprovalRejectionReason());
        dto.setNetTotal(invoice.getNetTotal());
        dto.setVatTotal(invoice.getVatTotal());
        dto.setGrandTotal(invoice.getGrandTotal());
        // bkz. PROGRESS madde 132 FAZ A - tevkifat / istisna / döviz / dip iskonto / e-Arşiv
        dto.setWithholdingTaxTotal(invoice.getWithholdingTaxTotal());
        dto.setPayableTotal(nz(invoice.getGrandTotal()).subtract(nz(invoice.getWithholdingTaxTotal())));
        dto.setTaxExemptionReasonCode(invoice.getTaxExemptionReasonCode());
        dto.setTaxExemptionReason(invoice.getTaxExemptionReason());
        dto.setExchangeRate(invoice.getExchangeRate());
        dto.setHeaderDiscountAmount(invoice.getHeaderDiscountAmount());
        dto.setBasketCampaignId(invoice.getBasketCampaignId());
        dto.setBasketCampaignDiscountAmount(invoice.getBasketCampaignDiscountAmount());
        dto.setSpecialTaxTotal(invoice.getSpecialTaxTotal());
        dto.setAccommodationTaxRate(invoice.getAccommodationTaxRate());
        dto.setAccommodationTaxAmount(invoice.getAccommodationTaxAmount());
        dto.setDeliveryTerms(invoice.getDeliveryTerms());
        dto.setPaymentMeansCode(invoice.getPaymentMeansCode());
        dto.setEarsivSiteUrl(invoice.getEarsivSiteUrl());
        dto.setEarsivPaymentMethod(invoice.getEarsivPaymentMethod());
        dto.setEarsivPaymentAgent(invoice.getEarsivPaymentAgent());
        dto.setEarsivPaymentDate(invoice.getEarsivPaymentDate());
        dto.setEarsivCarrierVkn(invoice.getEarsivCarrierVkn());
        dto.setEarsivCarrierName(invoice.getEarsivCarrierName());
        dto.setEarsivShipmentDate(invoice.getEarsivShipmentDate());
        dto.setSource(invoice.getSource().name());
        dto.setCarrierCompany(invoice.getCarrierCompany());
        dto.setDriverName(invoice.getDriverName());
        dto.setVehiclePlate(invoice.getVehiclePlate());
        dto.setInvoiceProfile(invoice.getInvoiceProfile());
        dto.setInvoiceType(invoice.getInvoiceType());
        dto.setInvoiceTypeId(invoice.getInvoiceTypeId());
        dto.setWaybillNumber(invoice.getWaybillNumber());
        dto.setWaybillDate(invoice.getWaybillDate());
        dto.setOrderNumber(invoice.getOrderNumber());
        dto.setContractNumber(invoice.getContractNumber());
        dto.setBillingAddressId(invoice.getBillingAddressId());
        dto.setCurrency(invoice.getCurrency());
        dto.setCurrencyId(invoice.getCurrencyId());
        dto.setNotes(invoice.getNotes());
        dto.setGibEttn(invoice.getEfaturaUuid());
        dto.setGibInvoiceNumber(invoice.getGibInvoiceNumber());
        dto.setOriginalInvoiceId(invoice.getOriginalInvoiceId());
        dto.setPaymentStatus(invoice.getPaymentStatus());
        dto.setRemainingBalance(invoice.getRemainingBalance());
        dto.setEfaturaSendError(invoice.getEfaturaSendError());
        dto.setJournalWarning(invoice.getJournalWarning());
        dto.setEfaturaSentAt(invoice.getEfaturaSentAt());
        // bkz. PROGRESS madde 163 - yalnızca Cevap Bekleniyor'da anlamlı; başka durumda göstermeye
        // gerek yok (eski bir sorgu sonucu kafa karıştırmasın).
        if (invoice.getEfaturaStatus() == com.serp.domain.common.EfaturaStatus.PENDING) {
            eDocumentDetailService.find(invoice.getCompanyId(), com.serp.domain.edocument.EDocumentType.SALES_INVOICE, invoice.getId())
                    .map(com.serp.domain.edocument.EDocumentIntegrationDetail::getGibStatusMessage)
                    .ifPresent(msg -> dto.setGibStatusMessage(
                            com.serp.service.einvoice.GibStatusMapper.toDisplayLabel(msg)));
        }
        dto.setEInvoiceState(com.serp.domain.common.EInvoiceStateResolver.resolve(invoice.getStatus(), invoice.getEfaturaStatus()));
        dto.setIsLocked(com.serp.domain.common.EInvoiceStateResolver.isLocked(invoice.getStatus(), invoice.getEfaturaStatus()));
        List<InvoiceItemDto> items = new ArrayList<>();
        for (InvoiceItem item : invoice.getItems()) {
            InvoiceItemDto itemDto = new InvoiceItemDto();
            itemDto.setProductId(item.getProductId());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setUnitCost(item.getUnitCost());
            itemDto.setDiscount1(item.getDiscount1());
            itemDto.setDiscount2(item.getDiscount2());
            itemDto.setDiscount3(item.getDiscount3());
            itemDto.setDiscount4(item.getDiscount4());
            itemDto.setDiscountAmount(item.getDiscountAmount());
            itemDto.setVatRate(item.getVatRate());
            itemDto.setVatRateId(item.getVatRateId());
            itemDto.setWithholdingRate(item.getWithholdingRate());
            itemDto.setWithholdingCode(item.getWithholdingCode());
            itemDto.setWithholdingNumerator(item.getWithholdingNumerator());
            itemDto.setWithholdingDenominator(item.getWithholdingDenominator());
            itemDto.setWithholdingTaxAmount(item.getWithholdingTaxAmount());
            itemDto.setTaxExemptionReasonCode(item.getTaxExemptionReasonCode());
            itemDto.setGtipCode(item.getGtipCode());
            itemDto.setOriginCountry(item.getOriginCountry());
            itemDto.setLotNo(item.getLotNo());
            itemDto.setSerialNo(item.getSerialNo());
            itemDto.setExpiryDate(item.getExpiryDate());
            itemDto.setComponentSerialSelections(parseComponentSerialSelections(item.getComponentSerialSelectionsJson()));
            itemDto.setSerialNumbers(item.getSerialNumbers() == null || item.getSerialNumbers().isBlank()
                    ? null : List.of(item.getSerialNumbers().split(",")));
            itemDto.setLineTotal(item.getLineTotal());
            itemDto.setSpecialTaxAmount(item.getSpecialTaxAmount());
            itemDto.setUnitMultiplier(item.getUnitMultiplier());
            itemDto.setUnitCode(item.getUnitCode());
            itemDto.setCatchWeight(item.getCatchWeight());
            itemDto.setIsSecondaryUnit(item.getIsSecondaryUnit());
            itemDto.setSourceDespatchId(item.getSourceDespatchId());
            itemDto.setSourceOrderItemId(item.getSourceOrderItemId());
            itemDto.setSourceDeliveryNoteItemId(item.getSourceDeliveryNoteItemId());
            itemDto.setLineNote(item.getLineNote());
            itemDto.setIsConsignmentSettlement(item.getIsConsignmentSettlement());
            // bkz. GÖREV bölüm 4 (madde 48) - kalıcı olarak saklanmayan KDV Tutarı, kayıt
            // anında kullanılan AYNI formülle (bkz. SalesInvoiceController.applyRequestToInvoice)
            // görüntüleme amaçlı yeniden hesaplanır.
            com.serp.service.PricingCalculator.LineTotals totals = com.serp.service.PricingCalculator.computeLine(
                    item.getQuantity(), item.getUnitPrice(), item.getDiscount1(), item.getDiscount2(),
                    item.getDiscount3(), item.getDiscount4(),
                    item.getDiscountAmount(), item.getVatRate(),
                    item.getUnitMultiplier() == null ? java.math.BigDecimal.ONE : item.getUnitMultiplier());
            itemDto.setVatAmount(totals.vat());
            // bkz. PROGRESS madde 126 FAZ 5 - Pricing snapshot alanları (salt-okunur görüntüleme).
            itemDto.setBaseUnitPrice(item.getBaseUnitPrice());
            itemDto.setNetUnitPrice(item.getNetUnitPrice());
            itemDto.setPricingCurrency(item.getPricingCurrency());
            itemDto.setExchangeRate(item.getExchangeRate());
            itemDto.setPriceSourceType(item.getPriceSourceType());
            itemDto.setPriceSourceId(item.getPriceSourceId());
            itemDto.setPriceRuleId(item.getPriceRuleId());
            itemDto.setAgreementId(item.getAgreementId());
            itemDto.setAgreementVersion(item.getAgreementVersion());
            itemDto.setIsPriceOverridden(item.getIsPriceOverridden());
            itemDto.setOverrideReason(item.getOverrideReason());
            itemDto.setOverrideUserId(item.getOverrideUserId());
            itemDto.setPricingSnapshot(item.getPricingSnapshot());
            items.add(itemDto);
        }
        dto.setItems(items);
        // bkz. PROGRESS madde 118 - "BAĞLI BELGELER" rozeti (doğrudan bağlı İrsaliye/Sipariş).
        try {
            dto.setRelatedDocuments(documentChainService.relatedSummary(
                    invoice.getCompanyId(), com.serp.service.DocumentChainService.SALES_INVOICE, invoice.getId()));
        } catch (RuntimeException ignored) {
            // hata durumunda rozet boş kalır - liste render'ını bloke etmez
        }
        return dto;
    }

    private static java.math.BigDecimal nz(java.math.BigDecimal v) {
        return v == null ? java.math.BigDecimal.ZERO : v;
    }
}
