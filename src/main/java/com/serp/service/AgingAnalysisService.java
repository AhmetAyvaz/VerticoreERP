package com.serp.service;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.Payment;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PaymentRepository;
import com.serp.web.dto.report.AgingAnalysisResponseDto;
import com.serp.web.dto.report.AgingInvoiceDrilldownRowDto;
import com.serp.web.dto.report.AgingKpiDto;
import com.serp.web.dto.report.AgingRowDto;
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
 * bkz. PROGRESS.md madde 69 (Rapor 2 - Müşteri Alacak ve Yaşlandırma Raporu). FIFO algoritması:
 * bir müşterinin faturaya DOĞRUDAN eşlenmemiş (matchedInvoiceId=null) tahsilatları, o
 * müşterinin en eski açık faturasından başlayarak sırayla kapatılır (bkz.
 * {@link #computeCustomerAging}) - doğrudan eşlenmiş tahsilatlar zaten kendi faturasından
 * düşülür (FIFO'ya girmez). "Performance Guard": iki girdi de (açık kredi faturaları +
 * ödemeler) idx_invoices_aging_lookup / idx_payments_customer_lookup indeksleriyle TEK'er
 * sorguda, ham cari-hareket tablosu TARANMADAN çekilir (bkz. InvoiceRepository#
 * findOpenCreditInvoicesForAging, PaymentRepository#
 * findByCompanyIdAndPartyTypeAndStatusOrderByPartyIdAscPaymentDateAsc).
 */
@Service
public class AgingAnalysisService {

    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final CustomerRepository customerRepository;

    public AgingAnalysisService(
            InvoiceRepository invoiceRepository, PaymentRepository paymentRepository, CustomerRepository customerRepository) {
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.customerRepository = customerRepository;
    }

    private static final class OpenInvoice {
        final Invoice invoice;
        BigDecimal remaining;

        OpenInvoice(Invoice invoice) {
            this.invoice = invoice;
            this.remaining = invoice.getGrandTotal() == null ? BigDecimal.ZERO : invoice.getGrandTotal();
        }
    }

    /** Müşteri bazında FIFO uygulanmış, KAPANMAMIŞ (remaining>0) faturaların listesi - hem ana
     * rapor hem de drill-down endpoint'i bunu kullanır. */
    private Map<Long, List<OpenInvoice>> computeOpenInvoicesByCustomer(Long companyId) {
        Map<Long, List<OpenInvoice>> byCustomer = new LinkedHashMap<>();
        for (Invoice inv : invoiceRepository.findOpenCreditInvoicesForAging(companyId)) {
            byCustomer.computeIfAbsent(inv.getCustomerId(), k -> new ArrayList<>()).add(new OpenInvoice(inv));
        }

        Map<Long, List<Payment>> matchedByInvoice = new LinkedHashMap<>();
        Map<Long, BigDecimal> unmatchedPoolByCustomer = new LinkedHashMap<>();
        for (Payment p : paymentRepository.findByCompanyIdAndPartyTypeAndStatusOrderByPartyIdAscPaymentDateAsc(
                companyId, PartyType.CUSTOMER, "ACTIVE")) {
            if (p.getMatchedInvoiceId() != null) {
                matchedByInvoice.computeIfAbsent(p.getMatchedInvoiceId(), k -> new ArrayList<>()).add(p);
            } else {
                unmatchedPoolByCustomer.merge(p.getPartyId(), p.getAmount() == null ? BigDecimal.ZERO : p.getAmount(), BigDecimal::add);
            }
        }

        for (Map.Entry<Long, List<OpenInvoice>> entry : byCustomer.entrySet()) {
            Long customerId = entry.getKey();
            List<OpenInvoice> invoicesForCustomer = entry.getValue();

            // 1) Dogrudan eslenmis odemeler - kendi faturasindan dusulur (FIFO'ya girmez).
            for (OpenInvoice oi : invoicesForCustomer) {
                for (Payment p : matchedByInvoice.getOrDefault(oi.invoice.getId(), List.of())) {
                    oi.remaining = oi.remaining.subtract(p.getAmount() == null ? BigDecimal.ZERO : p.getAmount());
                }
                if (oi.remaining.compareTo(BigDecimal.ZERO) < 0) {
                    oi.remaining = BigDecimal.ZERO;
                }
            }

            // 2) Eslenmemis havuz - FIFO (en eski fatura once) - liste zaten invoiceDate ASC.
            BigDecimal pool = unmatchedPoolByCustomer.getOrDefault(customerId, BigDecimal.ZERO);
            for (OpenInvoice oi : invoicesForCustomer) {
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

        // Yalnizca gercekten acik (remaining>0) faturalar kalir.
        Map<Long, List<OpenInvoice>> result = new LinkedHashMap<>();
        for (Map.Entry<Long, List<OpenInvoice>> entry : byCustomer.entrySet()) {
            List<OpenInvoice> open = entry.getValue().stream()
                    .filter(oi -> oi.remaining.compareTo(BigDecimal.ZERO) > 0)
                    .toList();
            if (!open.isEmpty()) {
                result.put(entry.getKey(), open);
            }
        }
        return result;
    }

    public AgingAnalysisResponseDto analyze(
            Long companyId,
            LocalDate baseDate,
            boolean onlyWithBalance,
            boolean onlyOverdue,
            String salesmanCode,
            Set<Long> customerGroupIds) {
        Map<Long, List<OpenInvoice>> byCustomer = computeOpenInvoicesByCustomer(companyId);
        Map<Long, Customer> customersById = new LinkedHashMap<>();
        for (Customer c : customerRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            customersById.put(c.getId(), c);
        }

        List<AgingRowDto> rows = new ArrayList<>();
        BigDecimal totalOpen = BigDecimal.ZERO;
        BigDecimal totalNotYetDue = BigDecimal.ZERO;
        BigDecimal totalOverdue = BigDecimal.ZERO;
        BigDecimal total90Plus = BigDecimal.ZERO;

        for (Map.Entry<Long, List<OpenInvoice>> entry : byCustomer.entrySet()) {
            Customer customer = customersById.get(entry.getKey());
            if (customer == null) {
                continue;
            }
            if (salesmanCode != null && !salesmanCode.isBlank() && !salesmanCode.equals(customer.getSalesmanCode())) {
                continue;
            }
            if (customerGroupIds != null && !customerGroupIds.isEmpty()
                    && !customerGroupIds.contains(customer.getCustomerGroupId())) {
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
            BigDecimal riskLimit = customer.getRiskLimit() == null ? BigDecimal.ZERO : customer.getRiskLimit();
            boolean riskExceeded = riskLimit.compareTo(BigDecimal.ZERO) > 0 && balance.compareTo(riskLimit) > 0;

            rows.add(new AgingRowDto(
                    customer.getId(),
                    customer.getCustomerCode(),
                    customer.getCompanyName(),
                    riskLimit,
                    riskExceeded,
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

        rows.sort(Comparator.comparing(AgingRowDto::totalBalance).reversed());

        AgingKpiDto kpi = new AgingKpiDto(round2(totalOpen), round2(totalNotYetDue), round2(totalOverdue), round2(total90Plus));
        return new AgingAnalysisResponseDto(kpi, rows);
    }

    /** bkz. Rapor 2 - yaşlandırma hücresi tıklanınca açılan drill-down: {@code bucket} =
     * NOT_DUE / D1_30 / D31_60 / D61_90 / D90_PLUS / ALL. */
    public List<AgingInvoiceDrilldownRowDto> drilldown(Long companyId, Long customerId, LocalDate baseDate, String bucket) {
        List<OpenInvoice> open = computeOpenInvoicesByCustomer(companyId).getOrDefault(customerId, List.of());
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
