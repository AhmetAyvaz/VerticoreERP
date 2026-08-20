package com.serp.web;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.report.SupplierSummaryRowDto;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md SS2.5 (Satin Alma Raporlari). Spec bu ekran icin
 * spesifik rapor tipleri listelemedigi icin (Satis'in aksine), tedarikci
 * bazli onayli fatura ozeti sunulur; detay dokum icin /purchases/
 * transactions zaten var.
 */
@RestController
@RequestMapping("/api/purchases/reports")
public class PurchaseReportController {

    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final SupplierRepository supplierRepository;

    public PurchaseReportController(PurchaseInvoiceRepository purchaseInvoiceRepository, SupplierRepository supplierRepository) {
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.supplierRepository = supplierRepository;
    }

    @GetMapping("/supplier-summary")
    public List<SupplierSummaryRowDto> supplierSummary() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, Supplier> suppliersById = supplierRepository.findAll().stream()
                .filter(s -> companyId.equals(s.getCompanyId()))
                .collect(java.util.stream.Collectors.toMap(Supplier::getId, s -> s));

        Map<Long, SupplierSummaryRowDto> rows = new LinkedHashMap<>();
        for (PurchaseInvoice invoice : purchaseInvoiceRepository.findAll()) {
            if (!companyId.equals(invoice.getCompanyId()) || invoice.getStatus() != DocumentStatus.APPROVED) {
                continue;
            }
            SupplierSummaryRowDto row = rows.computeIfAbsent(invoice.getSupplierId(), id -> {
                Supplier supplier = suppliersById.get(id);
                return new SupplierSummaryRowDto(id, supplier == null ? "#" + id : supplier.getCompanyName(), 0, BigDecimal.ZERO);
            });
            row.setInvoiceCount(row.getInvoiceCount() + 1);
            row.setTotalAmount(row.getTotalAmount().add(invoice.getGrandTotal() == null ? BigDecimal.ZERO : invoice.getGrandTotal()));
        }
        return rows.values().stream().sorted(Comparator.comparing(SupplierSummaryRowDto::getTotalAmount).reversed()).toList();
    }
}
