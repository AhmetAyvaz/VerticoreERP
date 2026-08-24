package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PartyGroupRepository;
import com.serp.web.dto.report.B2bCustomerInvoiceRowDto;
import com.serp.web.dto.report.B2bSalesAnalysisResponseDto;
import com.serp.web.dto.report.B2bSalesKpiDto;
import com.serp.web.dto.report.B2bSalesRowDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS.md madde 69 (Rapor 1 - Müşteri Bazlı Satış Analizi / B2B). Eski
 * SalesReportController'ın in-memory findAll() anti-paterni yerine, tarih aralığı + durum
 * bazında İNDEKSLİ bir çekim (bkz. InvoiceRepository#findApprovedSalesForPeriod) yapılır,
 * müşteri grubu/plasiyer/döviz/fatura tipi filtreleri o zaten daraltılmış küçük küme üzerinde
 * uygulanır. Her faturanın tutarı KENDİ tarihi itibariyle TCMB satış kuruyla hedef para
 * birimine çevrilir (bkz. ExchangeRateService - Strict Historical Currency Guard).
 */
@Service
public class B2bSalesAnalysisService {

    private final InvoiceRepository invoiceRepository;
    private final CustomerRepository customerRepository;
    private final CreditNoteRepository creditNoteRepository;
    private final PartyGroupRepository partyGroupRepository;
    private final ExchangeRateService exchangeRateService;

    public B2bSalesAnalysisService(
            InvoiceRepository invoiceRepository,
            CustomerRepository customerRepository,
            CreditNoteRepository creditNoteRepository,
            PartyGroupRepository partyGroupRepository,
            ExchangeRateService exchangeRateService) {
        this.invoiceRepository = invoiceRepository;
        this.customerRepository = customerRepository;
        this.creditNoteRepository = creditNoteRepository;
        this.partyGroupRepository = partyGroupRepository;
        this.exchangeRateService = exchangeRateService;
    }

    private record CustomerAgg(
            Customer customer, long invoiceCount, BigDecimal gross, BigDecimal discount, BigDecimal returnAmt) {}

    public B2bSalesAnalysisResponseDto analyze(
            Long companyId,
            LocalDate from,
            LocalDate to,
            Set<Long> customerGroupIds,
            String salesmanCode,
            String currency,
            String invoiceTypeFilter,
            String sortBy,
            String sortDir,
            int page,
            int size) {
        String targetCurrency = (currency == null || currency.isBlank()) ? "TRY" : currency.toUpperCase();

        Map<Long, Customer> customersById = new HashMap<>();
        for (Customer c : customerRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            customersById.put(c.getId(), c);
        }
        Map<Long, String> groupNames = new HashMap<>();
        partyGroupRepository
                .findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(
                        companyId, com.serp.domain.common.PartyType.CUSTOMER)
                .forEach(g -> groupNames.put(g.getId(), g.getName()));

        List<Invoice> invoices = invoiceRepository.findApprovedSalesForPeriod(companyId, from, to);

        // CREDIT_NOTE modunda kesilmiş iadeler (bkz. ReturnService sınıf yorumu - iki mod da
        // olası) - partyId (=customerId) bazında toplanır.
        Map<Long, BigDecimal> creditNoteReturnsByCustomer = new HashMap<>();
        for (CreditNote cn :
                creditNoteRepository.findByCompanyIdAndDirectionAndStatusAndCreditNoteDateBetweenAndIsDeletedFalse(
                        companyId, Direction.SALES, DocumentStatus.APPROVED, from, to)) {
            BigDecimal converted =
                    exchangeRateService.convert(cn.getNetTotal(), "TRY", targetCurrency, cn.getCreditNoteDate());
            creditNoteReturnsByCustomer.merge(cn.getPartyId(), converted, BigDecimal::add);
        }

        Map<Long, List<BigDecimal>> perCustomerGross = new HashMap<>();
        Map<Long, List<BigDecimal>> perCustomerDiscount = new HashMap<>();
        Map<Long, List<BigDecimal>> perCustomerReturn = new HashMap<>();
        Map<Long, Long> perCustomerInvoiceCount = new HashMap<>();
        Map<Long, List<B2bCustomerInvoiceRowDto>> perCustomerInvoiceLines = new HashMap<>();

        for (Invoice inv : invoices) {
            Customer customer = customersById.get(inv.getCustomerId());
            if (customer == null) {
                continue;
            }
            if (customerGroupIds != null && !customerGroupIds.isEmpty()
                    && !customerGroupIds.contains(customer.getCustomerGroupId())) {
                continue;
            }
            if (salesmanCode != null && !salesmanCode.isBlank() && !salesmanCode.equals(customer.getSalesmanCode())) {
                continue;
            }
            if (invoiceTypeFilter != null && !invoiceTypeFilter.isBlank() && !"ALL".equalsIgnoreCase(invoiceTypeFilter)) {
                PaymentType wanted = "CASH".equalsIgnoreCase(invoiceTypeFilter) ? PaymentType.CASH : PaymentType.CREDIT;
                if (inv.getPaymentType() != wanted) {
                    continue;
                }
            }

            String invCurrency = inv.getCurrency() == null ? "TRY" : inv.getCurrency();
            BigDecimal lineGross = BigDecimal.ZERO;
            BigDecimal lineDiscount = BigDecimal.ZERO;
            for (InvoiceItem item : inv.getItems() == null ? List.<InvoiceItem>of() : inv.getItems()) {
                BigDecimal qty = item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity();
                BigDecimal price = item.getUnitPrice() == null ? BigDecimal.ZERO : item.getUnitPrice();
                lineGross = lineGross.add(qty.multiply(price));
                lineDiscount = lineDiscount.add(item.getDiscountAmount() == null ? BigDecimal.ZERO : item.getDiscountAmount());
            }
            BigDecimal grossConverted = exchangeRateService.convert(lineGross, invCurrency, targetCurrency, inv.getInvoiceDate());
            BigDecimal discountConverted =
                    exchangeRateService.convert(lineDiscount, invCurrency, targetCurrency, inv.getInvoiceDate());
            BigDecimal netConverted =
                    exchangeRateService.convert(inv.getNetTotal(), invCurrency, targetCurrency, inv.getInvoiceDate());

            Long custId = customer.getId();
            boolean isReturn = netConverted != null && netConverted.compareTo(BigDecimal.ZERO) < 0;
            if (isReturn) {
                // NEGATIVE_INVOICE modunda iade - aynı fatura tablosunda negatif tutarlı satır
                // (bkz. ReturnService sınıf yorumu).
                perCustomerReturn
                        .computeIfAbsent(custId, k -> new ArrayList<>())
                        .add(netConverted.abs());
            } else {
                perCustomerGross.computeIfAbsent(custId, k -> new ArrayList<>()).add(grossConverted);
                perCustomerDiscount.computeIfAbsent(custId, k -> new ArrayList<>()).add(discountConverted);
                perCustomerInvoiceCount.merge(custId, 1L, Long::sum);
            }
            perCustomerInvoiceLines
                    .computeIfAbsent(custId, k -> new ArrayList<>())
                    .add(new B2bCustomerInvoiceRowDto(
                            inv.getId(),
                            inv.getInvoiceNumber(),
                            inv.getInvoiceDate(),
                            inv.getPaymentType() == null ? null : inv.getPaymentType().name(),
                            invCurrency,
                            inv.getNetTotal(),
                            netConverted));
        }

        Set<Long> allCustomerIds = new HashSet<>();
        allCustomerIds.addAll(perCustomerGross.keySet());
        allCustomerIds.addAll(perCustomerReturn.keySet());

        List<B2bSalesRowDto> rows = new ArrayList<>();
        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalDiscount = BigDecimal.ZERO;
        BigDecimal totalReturn = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;
        long totalInvoiceCount = 0;

        for (Long custId : allCustomerIds) {
            Customer customer = customersById.get(custId);
            BigDecimal gross = sum(perCustomerGross.get(custId));
            BigDecimal discount = sum(perCustomerDiscount.get(custId));
            BigDecimal ret = sum(creditNoteReturnsByCustomer.getOrDefault(custId, BigDecimal.ZERO), sum(perCustomerReturn.get(custId)));
            long count = perCustomerInvoiceCount.getOrDefault(custId, 0L);
            BigDecimal net = gross.subtract(discount).subtract(ret);

            totalGross = totalGross.add(gross);
            totalDiscount = totalDiscount.add(discount);
            totalReturn = totalReturn.add(ret);
            totalNet = totalNet.add(net);
            totalInvoiceCount += count;

            String groupName = customer.getCustomerGroupId() == null ? null : groupNames.get(customer.getCustomerGroupId());
            rows.add(new B2bSalesRowDto(
                    custId,
                    customer.getCustomerCode(),
                    customer.getCompanyName(),
                    groupName,
                    customer.getSalesmanCode(),
                    count,
                    round2(gross),
                    round2(discount),
                    round2(ret),
                    round2(net),
                    BigDecimal.ZERO));
        }

        // Ciro Payı % - toplam Net Ciro'ya göre (0 bölünmesine karşı korumalı).
        BigDecimal finalTotalNet = totalNet;
        rows = rows.stream()
                .map(r -> new B2bSalesRowDto(
                        r.customerId(),
                        r.customerCode(),
                        r.customerName(),
                        r.customerGroupName(),
                        r.salesmanCode(),
                        r.invoiceCount(),
                        r.grossAmount(),
                        r.discountAmount(),
                        r.returnAmount(),
                        r.netAmount(),
                        finalTotalNet.compareTo(BigDecimal.ZERO) == 0
                                ? BigDecimal.ZERO
                                : r.netAmount().multiply(BigDecimal.valueOf(100)).divide(finalTotalNet, 2, RoundingMode.HALF_UP)))
                .toList();

        rows = sortRows(rows, sortBy, sortDir);

        long totalElements = rows.size();
        int fromIdx = Math.min(page * size, rows.size());
        int toIdx = Math.min(fromIdx + size, rows.size());
        List<B2bSalesRowDto> pageRows = rows.subList(fromIdx, toIdx);

        BigDecimal discountPct = totalGross.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : totalDiscount.multiply(BigDecimal.valueOf(100)).divide(totalGross, 2, RoundingMode.HALF_UP);
        BigDecimal returnPct = totalGross.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : totalReturn.multiply(BigDecimal.valueOf(100)).divide(totalGross, 2, RoundingMode.HALF_UP);

        B2bSalesKpiDto kpi = new B2bSalesKpiDto(
                round2(totalGross), round2(totalDiscount), discountPct, round2(totalReturn), returnPct, round2(totalNet), totalInvoiceCount);

        return new B2bSalesAnalysisResponseDto(kpi, pageRows, totalElements, page, size, targetCurrency);
    }

    /** bkz. Rapor 1 - satır tıklanınca açılan Modal: o müşterinin dönem içindeki tüm faturaları. */
    public List<B2bCustomerInvoiceRowDto> customerInvoices(
            Long companyId, Long customerId, LocalDate from, LocalDate to, String currency) {
        String targetCurrency = (currency == null || currency.isBlank()) ? "TRY" : currency.toUpperCase();
        List<B2bCustomerInvoiceRowDto> result = new ArrayList<>();
        for (Invoice inv : invoiceRepository.findApprovedSalesForPeriod(companyId, from, to)) {
            if (!customerId.equals(inv.getCustomerId())) {
                continue;
            }
            String invCurrency = inv.getCurrency() == null ? "TRY" : inv.getCurrency();
            BigDecimal netConverted =
                    exchangeRateService.convert(inv.getNetTotal(), invCurrency, targetCurrency, inv.getInvoiceDate());
            result.add(new B2bCustomerInvoiceRowDto(
                    inv.getId(),
                    inv.getInvoiceNumber(),
                    inv.getInvoiceDate(),
                    inv.getPaymentType() == null ? null : inv.getPaymentType().name(),
                    invCurrency,
                    inv.getNetTotal(),
                    round2(netConverted)));
        }
        return result;
    }

    private List<B2bSalesRowDto> sortRows(List<B2bSalesRowDto> rows, String sortBy, String sortDir) {
        Comparator<B2bSalesRowDto> comparator =
                switch (sortBy == null ? "netAmount" : sortBy) {
                    case "grossAmount" -> Comparator.comparing(B2bSalesRowDto::grossAmount);
                    case "discountAmount" -> Comparator.comparing(B2bSalesRowDto::discountAmount);
                    case "returnAmount" -> Comparator.comparing(B2bSalesRowDto::returnAmount);
                    case "invoiceCount" -> Comparator.comparing(B2bSalesRowDto::invoiceCount);
                    case "customerName" -> Comparator.comparing(B2bSalesRowDto::customerName, Comparator.nullsLast(Comparator.naturalOrder()));
                    default -> Comparator.comparing(B2bSalesRowDto::netAmount);
                };
        // bkz. GÖREV - varsayılan sıralama Net Ciro DESC.
        if (!"asc".equalsIgnoreCase(sortDir)) {
            comparator = comparator.reversed();
        }
        List<B2bSalesRowDto> copy = new ArrayList<>(rows);
        copy.sort(comparator);
        return copy;
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        if (values == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal v : values) {
            total = total.add(v == null ? BigDecimal.ZERO : v);
        }
        return total;
    }

    private static BigDecimal sum(BigDecimal a, BigDecimal b) {
        return (a == null ? BigDecimal.ZERO : a).add(b == null ? BigDecimal.ZERO : b);
    }

    private static BigDecimal round2(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
