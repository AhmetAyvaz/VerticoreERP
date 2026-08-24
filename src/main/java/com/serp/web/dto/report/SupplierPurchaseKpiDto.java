package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 2 - Tedarikçi Bazlı
 * Satın Alma ve Ürün Analiz Raporu KPI kartları). */
public record SupplierPurchaseKpiDto(
        BigDecimal grossPurchaseAmount,
        BigDecimal discountAmount,
        BigDecimal discountPercentOfPurchases,
        BigDecimal returnAmount,
        BigDecimal netPurchaseVolume,
        long invoiceCount) {}
