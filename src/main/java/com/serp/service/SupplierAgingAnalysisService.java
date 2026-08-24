package com.serp.service;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.Payment;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.PaymentRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.web.dto.report.AgingInvoiceDrilldownRowDto;
import com.serp.web.dto.report.SupplierAgingAnalysisResponseDto;
import com.serp.web.dto.report.SupplierAgingKpiDto;
import com.serp.web.dto.report.SupplierAgingRowDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. "PURCHASING MODULE REPORTING EXTENSION (SUPPLIER AGING & PURCHASE ANALYSIS)" master
 * prompt bölüm 2 (Rapor 1 - Tedarikçi Borç ve Yaşlandırma Raporu). {@link
 * com.serp.service.AgingAnalysisService} (madde 69, satış/Cari Alacak tarafı) ile BİREBİR AYNI
 * FIFO algoritması ve indeksli "Performance Guard" - burada yön tersine döner (tahsilat yerine
 * ödeme, alacak yerine borç): bir tedarikçiye yapılan, doğrudan bir faturaya eşlenmemiş
 * (matchedInvoiceId=null) ödemeler o tedarikçinin EN ESKİ açık alım faturasından başlayarak
 * FIFO kapatılır.
 */
@Service
public class SupplierAgingAnalysisService {

    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PaymentRepository paymentRepository;
    private final SupplierRepository supplierRepository;

    public SupplierAgingAnalysisService(
            PurchaseInvoiceRepository purchaseInvoiceRepository, PaymentRepository paymentRepository, SupplierRepository supplierRepository) {
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.paymentRepository = paymentRepository;
        this.supplierRepository = supplierRepository;
    }

    private static final class OpenInvoice {
        final PurchaseInvoice invoice;
        BigDecimal remaining;

        OpenInvoice(PurchaseInvoice invoice) {
            this.invoice = invoice;
            this.remaining = invoice.getGrandTotal() == null ? BigDecimal.ZERO : invoice.getGrandTotal();
        }
    }

    private Map<Long, List<OpenInvoice>> computeOpenInvoicesBySupplier(Long companyId) {
        Map<Long, List<OpenInvoice>> bySupplier = new LinkedHashMap<>();
        for (PurchaseInvoice inv : purchaseInvoiceRepository.findOpenApprovedForAging(companyId)) {
            bySupplier.computeIfAbsent(inv.getSupplierId(), k -> new ArrayList<>()).add(new OpenInvoice(inv));
        }

        Map<Long, List<Payment>> matchedByInvoice = new LinkedHashMap<>();
        Map<Long, BigDecimal> unmatchedPoolBySupplier = new LinkedHashMap<>();
        for (Payment p : paymentRepository.findByCompanyIdAndPartyTypeAndStatusOrderByPartyIdAscPaymentDateAsc(
                companyId, PartyType.SUPPLIER, "ACTIVE")) {
            if (p.getMatchedInvoiceId() != null) {
                matchedByInvoice.computeIfAbsent(p.getMatchedInvoiceId(), k -> new ArrayList<>()).add(p);
            } else {
                unmatchedPoolBySupplier.merge(p.getPartyId(), p.getAmount() == null ? BigDecimal.ZERO : p.getAmount(), BigDecimal::add);
            }
        }

        for (Map.Entry<Long, List<OpenInvoice>> entry : bySupplier.entrySet()) {
            Long supplierId = entry.getKey();
            List<OpenInvoice> invoicesForSupplier = entry.getValue();

            for (OpenInvoice oi : invoicesForSupplier) {
                for (Payment p : matchedByInvoice.getOrDefault(oi.invoice.getId(), List.of())) {
                    oi.remaining = oi.remaining.subtract(p.getAmount() == null ? BigDecimal.ZERO : p.getAmount());
                }
                if (oi.remaining.compareTo(BigDecimal.ZERO) < 0) {
                    oi.remaining = BigDecimal.ZERO;
                }
            }

            BigDecimal pool = unmatchedPoolBySupplier.getOrDefault(supplierId, BigDecimal.ZERO);
            for (OpenInvoice oi : invoicesForSupplier) {
                if (pool.compareTo(BigDecimal.ZERO) <= 0) {
                    break;
                }
                if (oi.remaining.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal applied = pool.min(oi.remaining);
                oi.remaining = oi.remaining.subtract(applied);
                pool = pool.subtract(applied);
            }
        }

        Map<Long, List<OpenInvoice>> result = new LinkedHashMap<>();
        for (Map.Entry<Long, List<OpenInvoice>> entry : bySupplier.entrySet()) {
            List<OpenInvoice> open = entry.getValue().stream()
                    .filter(oi -> oi.remaining.compareTo(BigDecimal.ZERO) > 0)
                    .toList();
            if (!open.isEmpty()) {
                result.put(entry.getKey(), open);
            }
        }
        return result;
    }

    public SupplierAgingAnalysisResponseDto analyze(
            Long companyId, LocalDate baseDate, String paymentStatusFilter, Set<Long> supplierGroupIds) {
        boolean onlyWithBalance = "ONLY_WITH_BALANCE".equalsIgnoreCase(paymentStatusFilter);
        boolean onlyOverdue = "ONLY_OVERDUE".equalsIgnoreCase(paymentStatusFilter);

        Map<Long, List<OpenInvoice>> bySupplier = computeOpenInvoicesBySupplier(companyId);
        Map<Long, Supplier> suppliersById = new LinkedHashMap<>();
        for (Supplier s : supplierRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            suppliersById.put(s.getId(), s);
        }

        List<SupplierAgingRowDto> rows = new ArrayList<>();
        BigDecimal totalOpen = BigDecimal.ZERO;
        BigDecimal totalNotYetDue = BigDecimal.ZERO;
        BigDecimal totalOverdue = BigDecimal.ZERO;
        BigDecimal total90Plus = BigDecimal.ZERO;

        for (Map.Entry<Long, List<OpenInvoice>> entry : bySupplier.entrySet()) {
            Supplier supplier = suppliersById.get(entry.getKey());
            if (supplier == null) {
                continue;
            }
            if (supplierGroupIds != null && !supplierGroupIds.isEmpty() && !supplierGroupIds.contains(supplier.getSupplierGroupId())) {
                continue;
            }

            BigDecimal balance = BigDecimal.ZERO;
            BigDecimal notYetDue = BigDecimal.ZERO;
            BigDecimal b1 = BigDecimal.ZERO;
            BigDecimal b2 = BigDecimal.ZERO;
            BigDecimal b3 = BigDecimal.ZERO;
            BigDecimal b4 = BigDecimal.ZERO;
            BigDecimal weightedDaySum = BigDecimal.ZERO;
            BigDecimal overdueBalanceSum = BigDecimal.ZERO;

            for (OpenInvoice oi : entry.getValue()) {
                balance = balance.add(oi.remaining);
                long overdueDays = ChronoUnit.DAYS.between(oi.invoice.getDueDate(), baseDate);
                if (overdueDays <= 0) {
                    notYetDue = notYetDue.add(oi.remaining);
                } else {
                    if (overdueDays <= 30) {
                        b1 = b1.add(oi.remaining);
                    } else if (overdueDays <= 60) {
                        b2 = b2.add(oi.remaining);
                    } else if (overdueDays <= 90) {
                        b3 = b3.add(oi.remaining);
                    } else {
                        b4 = b4.add(oi.remaining);
                    }
                    weightedDaySum = weightedDaySum.add(oi.remaining.multiply(BigDecimal.valueOf(overdueDays)));
                    overdueBalanceSum = overdueBalanceSum.add(oi.remaining);
                }
            }

            if (onlyWithBalance && balance.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            boolean hasOverdue = b1.add(b2).add(b3).add(b4).compareTo(BigDecimal.ZERO) > 0;
            if (onlyOverdue && !hasOverdue) {
                continue;
            }

            BigDecimal avgOverdueDays = overdueBalanceSum.compareTo(BigDecimal.ZERO) == 0
                    ? BigDecimal.ZERO
                    : weightedDaySum.divide(overdueBalanceSum, 1, RoundingMode.HALF_UP);
            BigDecimal creditLimit = supplier.getCreditLimit() == null ? BigDecimal.ZERO : supplier.getCreditLimit();
            boolean creditLimitExceeded = creditLimit.compareTo(BigDecimal.ZERO) > 0 && balance.compareTo(creditLimit) > 0;

            rows.add(new SupplierAgingRowDto(
                    supplier.getId(),
                    supplier.getSupplierCode(),
                    supplier.getCompanyName(),
                    creditLimit,
                    creditLimitExceeded,
                    round2(balance),
                    round2(notYetDue),
                    round2(b1),
                    round2(b2),
                    round2(b3),
                    round2(b4),
                    avgOverdueDays));

            totalOpen = totalOpen.add(balance);
            totalNotYetDue = totalNotYetDue.add(notYetDue);
            totalOverdue = totalOverdue.add(b1).add(b2).add(b3).add(b4);
            total90Plus = total90Plus.add(b4);
        }

        rows.sort(Comparator.comparing(SupplierAgingRowDto::totalPayable).reversed());

        SupplierAgingKpiDto kpi = new SupplierAgingKpiDto(round2(totalOpen), round2(totalNotYetDue), round2(totalOverdue), round2(total90Plus));
        return new SupplierAgingAnalysisResponseDto(kpi, rows);
    }

    /** bkz. Rapor 1 - yaşlandırma hücresi tıklanınca açılan drill-down. {@code bucket} =
     * NOT_DUE / D1_30 / D31_60 / D61_90 / D90_PLUS / ALL. */
    public List<AgingInvoiceDrilldownRowDto> drilldown(Long companyId, Long supplierId, LocalDate baseDate, String bucket) {
        List<OpenInvoice> open = computeOpenInvoicesBySupplier(companyId).getOrDefault(supplierId, List.of());
        List<AgingInvoiceDrilldownRowDto> result = new ArrayList<>();
        for (OpenInvoice oi : open) {
            long overdueDays = ChronoUnit.DAYS.between(oi.invoice.getDueDate(), baseDate);
            if (!matchesBucket(bucket, overdueDays)) {
                continue;
            }
            result.add(new AgingInvoiceDrilldownRowDto(
                    oi.invoice.getId(), oi.invoice.getInvoiceNumber(), oi.invoice.getDueDate(), (int) overdueDays, round2(oi.remaining)));
        }
        return result;
    }

    private boolean matchesBucket(String bucket, long overdueDays) {
        if (bucket == null || "ALL".equalsIgnoreCase(bucket)) {
            return true;
        }
        return switch (bucket.toUpperCase()) {
            case "NOT_DUE" -> overdueDays <= 0;
            case "D1_30" -> overdueDays >= 1 && overdueDays <= 30;
            case "D31_60" -> overdueDays >= 31 && overdueDays <= 60;
            case "D61_90" -> overdueDays >= 61 && overdueDays <= 90;
            case "D90_PLUS" -> overdueDays > 90;
            default -> true;
        };
    }

    private static BigDecimal round2(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
