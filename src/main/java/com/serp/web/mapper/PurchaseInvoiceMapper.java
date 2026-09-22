package com.serp.web.mapper;

import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.web.dto.PurchaseInvoiceDto;
import com.serp.web.dto.PurchaseInvoiceItemDto;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** PurchaseInvoice entity <-> PurchaseInvoiceDto donusumu. */
@Component
public class PurchaseInvoiceMapper {

    private final com.serp.service.DocumentChainService documentChainService;
    private final com.serp.service.edocument.EDocumentDetailService eDocumentDetailService;

    public PurchaseInvoiceMapper(com.serp.service.DocumentChainService documentChainService,
            com.serp.service.edocument.EDocumentDetailService eDocumentDetailService) {
        this.documentChainService = documentChainService;
        this.eDocumentDetailService = eDocumentDetailService;
    }


    public PurchaseInvoiceDto toDto(PurchaseInvoice invoice) {
        PurchaseInvoiceDto dto = new PurchaseInvoiceDto();
        dto.setId(invoice.getId());
        dto.setCompanyId(invoice.getCompanyId());
        dto.setInvoiceNumber(invoice.getInvoiceNumber());
        dto.setSupplierId(invoice.getSupplierId());
        dto.setWarehouseId(invoice.getWarehouseId());
        dto.setInvoiceDate(invoice.getInvoiceDate());
        dto.setDueDate(invoice.getDueDate());
        dto.setStatus(invoice.getStatus().name());
        dto.setEfaturaStatus(invoice.getEfaturaStatus() == null ? null : invoice.getEfaturaStatus().name());
        dto.setApprovalRejectionReason(invoice.getApprovalRejectionReason());
        dto.setNetTotal(invoice.getNetTotal());
        dto.setVatTotal(invoice.getVatTotal());
        dto.setGrandTotal(invoice.getGrandTotal());
        dto.setWithholdingTaxTotal(invoice.getWithholdingTaxTotal());
        dto.setSpecialTaxTotal(invoice.getSpecialTaxTotal());
        dto.setInvoiceProfile(invoice.getInvoiceProfile());
        dto.setInvoiceType(invoice.getInvoiceType());
        dto.setInvoiceTypeId(invoice.getInvoiceTypeId());
        dto.setWaybillNumber(invoice.getWaybillNumber());
        dto.setWaybillDate(invoice.getWaybillDate());
        dto.setOrderNumber(invoice.getOrderNumber());
        dto.setContractNumber(invoice.getContractNumber());
        dto.setCurrency(invoice.getCurrency());
        dto.setCurrencyId(invoice.getCurrencyId());
        dto.setExchangeRate(invoice.getExchangeRate());
        dto.setNotes(invoice.getNotes());
        dto.setPaymentStatus(invoice.getPaymentStatus());
        dto.setRemainingBalance(invoice.getRemainingBalance());
        dto.setGibEttn(invoice.getEfaturaUuid());
        dto.setGibInvoiceNumber(invoice.getGibInvoiceNumber());
        dto.setOriginalInvoiceId(invoice.getOriginalInvoiceId());
        dto.setEfaturaSendError(invoice.getEfaturaSendError());
        dto.setJournalWarning(invoice.getJournalWarning());
        dto.setEfaturaSentAt(invoice.getEfaturaSentAt());
        // bkz. InvoiceMapper - PROGRESS madde 163, aynı gerekçe.
        if (invoice.getEfaturaStatus() == com.serp.domain.common.EfaturaStatus.PENDING) {
            eDocumentDetailService.find(invoice.getCompanyId(), com.serp.domain.edocument.EDocumentType.PURCHASE_INVOICE, invoice.getId())
                    .map(com.serp.domain.edocument.EDocumentIntegrationDetail::getGibStatusMessage)
                    .ifPresent(msg -> dto.setGibStatusMessage(
                            com.serp.service.einvoice.GibStatusMapper.toDisplayLabel(msg)));
        }
        dto.setEInvoiceState(com.serp.domain.common.EInvoiceStateResolver.resolve(invoice.getStatus(), invoice.getEfaturaStatus()));
        dto.setIsLocked(com.serp.domain.common.EInvoiceStateResolver.isLocked(invoice.getStatus(), invoice.getEfaturaStatus()));
        List<PurchaseInvoiceItemDto> items = new ArrayList<>();
        for (PurchaseInvoiceItem item : invoice.getItems()) {
            PurchaseInvoiceItemDto itemDto = new PurchaseInvoiceItemDto();
            itemDto.setProductId(item.getProductId());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setVatRate(item.getVatRate());
            itemDto.setVatRateId(item.getVatRateId());
            // bkz. test.md ALS-01 (madde 242 FAZ 4) - InvoiceMapper (Satış) ile AYNI.
            itemDto.setDiscount1(item.getDiscount1());
            itemDto.setDiscount2(item.getDiscount2());
            itemDto.setDiscount3(item.getDiscount3());
            itemDto.setDiscountAmount(item.getDiscountAmount());
            itemDto.setWithholdingCode(item.getWithholdingCode());
            itemDto.setWithholdingNumerator(item.getWithholdingNumerator());
            itemDto.setWithholdingDenominator(item.getWithholdingDenominator());
            itemDto.setWithholdingTaxAmount(item.getWithholdingTaxAmount());
            itemDto.setLotNo(item.getLotNo());
            itemDto.setSerialNo(item.getSerialNo());
            itemDto.setProductionDate(item.getProductionDate());
            itemDto.setExpiryDate(item.getExpiryDate());
            itemDto.setSupplierBatchRef(item.getSupplierBatchRef());
            itemDto.setLineTotal(item.getLineTotal());
            itemDto.setUnitMultiplier(item.getUnitMultiplier());
            itemDto.setUnitCode(item.getUnitCode());
            itemDto.setCatchWeight(item.getCatchWeight());
            itemDto.setIsSecondaryUnit(item.getIsSecondaryUnit());
            itemDto.setSourceDespatchId(item.getSourceDespatchId());
            // bkz. PROGRESS madde 161 FAZ 2 - InvoiceMapper.sourceOrderItemId/sourceDeliveryNoteItemId ile AYNI.
            itemDto.setSourceOrderItemId(item.getSourceOrderItemId());
            itemDto.setSourceDeliveryNoteItemId(item.getSourceDeliveryNoteItemId());
            itemDto.setOriginalCurrency(item.getOriginalCurrency());
            itemDto.setOriginalUnitPrice(item.getOriginalUnitPrice());
            // bkz. PROGRESS madde 194 - "Konsinye Al" - InvoiceMapper ile AYNI desen.
            itemDto.setIsConsignmentSettlement(item.getIsConsignmentSettlement());
            // bkz. GÖREV bölüm 4 (madde 48) - InvoiceMapper ile AYNI.
            com.serp.service.PricingCalculator.LineTotals totals = com.serp.service.PricingCalculator.computeLine(
                    item.getQuantity(), item.getUnitPrice(), item.getDiscount1(), item.getDiscount2(), item.getDiscount3(), null,
                    item.getDiscountAmount(), item.getVatRate(),
                    item.getUnitMultiplier() == null ? java.math.BigDecimal.ONE : item.getUnitMultiplier());
            itemDto.setVatAmount(totals.vat());
            items.add(itemDto);
        }
        dto.setItems(items);
        try {
            dto.setRelatedDocuments(documentChainService.relatedSummary(
                    invoice.getCompanyId(), com.serp.service.DocumentChainService.PURCHASE_INVOICE, invoice.getId()));
        } catch (RuntimeException ignored) {
        }
        return dto;
    }
}
