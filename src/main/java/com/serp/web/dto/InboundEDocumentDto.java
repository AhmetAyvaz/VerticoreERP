package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * bkz. PROGRESS madde 156 - "Gelen e-Belgeler" ekranı için staging kaydının görünümü.
 * {@code rawUblXml} yalnızca detay/indir uçlarında doldurulur (liste yanıtında null).
 */
public record InboundEDocumentDto(
        Long id,
        String documentKind,
        String status,
        String integratorUuid,
        String providerCode,
        String profile,
        String senderVkn,
        String senderTitle,
        String senderTaxOffice,
        String receiverVkn,
        String documentNumber,
        LocalDate issueDate,
        String currency,
        BigDecimal payableAmount,
        BigDecimal taxTotal,
        BigDecimal lineExtensionAmount,
        Long matchedSupplierId,
        String matchedSupplierName,
        boolean allLinesMatched,
        // bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme" adayı (status=MATCH_CANDIDATE
        // iken dolu): SealCandidateModal'ın "yan yana karşılaştır" görünümü için.
        Long matchedManualInvoiceId,
        String matchedManualInvoiceNumber,
        LocalDate matchedManualInvoiceDate,
        BigDecimal matchedManualInvoiceGrandTotal,
        Long createdPurchaseInvoiceId,
        Long createdDeliveryNoteId,
        String parseError,
        String errorMessage,
        String rejectReason,
        LocalDateTime fetchedAt,
        LocalDateTime importedAt,
        List<Line> lines,
        String rawUblXml) {

    /** Ayrıştırılmış kalem önizlemesi + ürün eşleme durumu. */
    public record Line(
            int index,
            String name,
            String sellerItemCode,
            String buyerItemCode,
            String gtin,
            BigDecimal quantity,
            String unitCode,
            BigDecimal unitPrice,
            BigDecimal lineExtensionAmount,
            BigDecimal vatRate,
            BigDecimal vatAmount,
            Long matchedProductId,
            String matchedProductName) {}
}
