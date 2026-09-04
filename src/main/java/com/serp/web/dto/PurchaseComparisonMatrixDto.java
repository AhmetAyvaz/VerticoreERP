package com.serp.web.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** bkz. PROGRESS madde 136 MODÜL 3 - Teklif Kıyaslama Matrisi: bir talebe gelen tedarikçi
 * tekliflerini kalem bazında yan yana kıyaslar. */
public record PurchaseComparisonMatrixDto(
        Long requisitionId,
        String requisitionNo,
        List<ItemRow> items,
        List<OfferColumn> offers) {

    /** Matris satırı = talep kalemi. */
    public record ItemRow(String key, String label, String unit, BigDecimal quantity) {}

    /** Matris sütunu = bir tedarikçinin teklifi. `lines` anahtarı ItemRow.key. */
    public record OfferColumn(
            Long offerId,
            String offerNumber,
            Long supplierId,
            String supplierName,
            String supplierCode,
            String currency,
            String paymentType,
            Integer deliveryDays,
            BigDecimal grandTotal,
            String status,
            Long convertedOrderId,
            String convertedOrderNumber,
            boolean lowestPrice,
            boolean fastestDelivery,
            String evaluation,
            Map<String, LineCell> lines) {}

    public record LineCell(BigDecimal unitPrice, BigDecimal lineTotal) {}
}
