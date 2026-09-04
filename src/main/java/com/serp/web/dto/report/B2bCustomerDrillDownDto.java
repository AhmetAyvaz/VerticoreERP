package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** bkz. PROGRESS madde 136 MODÜL 2 - B2B tablo satırı accordion drill-down: ürün kategorileri,
 * dönem faturaları, vadesi geçmiş borç riski özeti. */
public record B2bCustomerDrillDownDto(
        List<CategorySpend> categories,
        List<B2bCustomerInvoiceRowDto> invoices,
        OverdueRisk overdueRisk) {

    public record CategorySpend(String category, BigDecimal netAmount) {}

    public record OverdueRisk(BigDecimal overdueAmount, LocalDate oldestDueDate, BigDecimal openAmount) {}
}
