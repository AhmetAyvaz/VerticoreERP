package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.repository.CategoryRepository;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.PartyGroupRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.web.dto.report.SupplierPurchaseAnalysisResponseDto;
import com.serp.web.dto.report.SupplierPurchaseKpiDto;
import com.serp.web.dto.report.SupplierPurchaseRowDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. "PURCHASING MODULE REPORTING EXTENSION (SUPPLIER AGING & PURCHASE ANALYSIS)" master
 * prompt bölüm 3 (Rapor 2 - Tedarikçi Bazlı Satın Alma ve Ürün Analiz Raporu). {@link
 * com.serp.service.B2bSalesAnalysisService} (madde 69, satış tarafı) ile BİREBİR AYNI mimari -
 * indeksli tarih-aralığı çekimi + Strict Historical Currency Guard (her fatura kendi tarihi
 * itibariyle TCMB kuruyla çevrilir, bkz. {@link ExchangeRateService}).
 *
 * <p><b>Bilinçli kapsam notu (İskonto):</b> {@link PurchaseInvoiceItem}'da (Invoice'un aksine)
 * ayrı bir `discount_amount` alanı YOK - satın alma modülünde kalem bazlı iskonto şu an hiç
 * modellenmiyor. "Kazanılan İskonto" bu yüzden `(miktar*birim_fiyat) - line_total` farkı olarak
 * TÜRETİLİR - bugün pratikte her zaman 0 çıkar (line_total zaten miktar*fiyata eşit üretiliyor),
 * ama satın alma tarafına ileride bir iskonto alanı eklenirse otomatik doğru çalışacak, sahte
 * bir sabit-0 DEĞİL, gerçek/dürüst bir formül.
 *
 * <p><b>"Tedarikçi İadesi" (Backend Query Guard):</b> SERP'te ayrı bir literal `PURCHASE_RETURN`
 * fatura tipi YOK; iade iki moddan biriyle üretilir (bkz. {@link ReturnService} sınıf yorumu) -
 * CREDIT_NOTE modunda {@link CreditNote} (direction=PURCHASE, GÖREV'in "PURCHASE_RETURN tipinde
 * kayıtlı" ifadesinin bu sistemdeki karşılığı) veya NEGATIVE_INVOICE modunda aynı {@link
 * PurchaseInvoice} tablosunda negatif tutarlı satır - İKİSİ DE toplanır.
 */
@Service
public class SupplierPurchaseAnalysisService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final SupplierRepository supplierRepository;
    private final CreditNoteRepository creditNoteRepository;
    private final PartyGroupRepository partyGroupRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ExchangeRateService exchangeRateService;

    public SupplierPurchaseAnalysisService(
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            SupplierRepository supplierRepository,
            CreditNoteRepository creditNoteRepository,
            PartyGroupRepository partyGroupRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ExchangeRateService exchangeRateService) {
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.supplierRepository = supplierRepository;
        this.creditNoteRepository = creditNoteRepository;
        this.partyGroupRepository = partyGroupRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.exchangeRateService = exchangeRateService;
    }

    public SupplierPurchaseAnalysisResponseDto analyze(
            Long companyId,
            LocalDate from,
            LocalDate to,
            Set<Long> supplierGroupIds,
            Long categoryId,
            String currency,
            String sortBy,
            String sortDir) {
        String targetCurrency = (currency == null || currency.isBlank()) ? "TRY" : currency.toUpperCase();

        Map<Long, Supplier> suppliersById = new HashMap<>();
        for (Supplier s : supplierRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            suppliersById.put(s.getId(), s);
        }
        Map<Long, String> groupNames = new HashMap<>();
        partyGroupRepository
                .findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(companyId, PartyType.SUPPLIER)
                .forEach(g -> groupNames.put(g.getId(), g.getName()));

        // bkz. sınıf yorumu - "Ürün/Malzeme Kategorisi" filtresi: seçili kategori VE tüm alt
        // ağacı (bkz. CategoryRepository#findSubtreeIds, madde 38'in Kategori modülünden
        // reused) kabul edilir.
        Set<Long> categorySubtreeIds = null;
        if (categoryId != null) {
            categorySubtreeIds = new HashSet<>(categoryRepository.findSubtreeIds(companyId, categoryId));
        }
        Map<Long, Long> productCategoryById = new HashMap<>();
        for (Product p : productRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            productCategoryById.put(p.getId(), p.getCategoryId());
        }

        List<PurchaseInvoice> invoices = purchaseInvoiceRepository.findApprovedForPeriod(companyId, from, to);

        Map<Long, BigDecimal> creditNoteReturnsBySupplier = new HashMap<>();
        for (CreditNote cn :
                creditNoteRepository.findByCompanyIdAndDirectionAndStatusAndCreditNoteDateBetweenAndIsDeletedFalse(
                        companyId, Direction.PURCHASE, DocumentStatus.APPROVED, from, to)) {
            BigDecimal converted =
                    exchangeRateService.convert(companyId, cn.getNetTotal(), "TRY", targetCurrency, cn.getCreditNoteDate());
            creditNoteReturnsBySupplier.merge(cn.getPartyId(), converted, BigDecimal::add);
        }

        Map<Long, BigDecimal> grossBySupplier = new HashMap<>();
        Map<Long, BigDecimal> netBeforeReturnBySupplier = new HashMap<>();
        Map<Long, BigDecimal> returnBySupplier = new HashMap<>();
        Map<Long, Set<Long>> invoiceIdsBySupplier = new HashMap<>();

        for (PurchaseInvoice inv : invoices) {
            Supplier supplier = suppliersById.get(inv.getSupplierId());
            if (supplier == null) {
                continue;
            }
            if (supplierGroupIds != null && !supplierGroupIds.isEmpty() && !supplierGroupIds.contains(supplier.getSupplierGroupId())) {
                continue;
            }

            String invCurrency = inv.getCurrency() == null ? "TRY" : inv.getCurrency();
            BigDecimal lineGross = BigDecimal.ZERO;
            BigDecimal lineNet = BigDecimal.ZERO;
            boolean anyQualifyingItem = categorySubtreeIds == null;
            for (PurchaseInvoiceItem item : inv.getItems() == null ? List.<PurchaseInvoiceItem>of() : inv.getItems()) {
                if (categorySubtreeIds != null) {
                    Long productCategoryId = productCategoryById.get(item.getProductId());
                    if (productCategoryId == null || !categorySubtreeIds.contains(productCategoryId)) {
                        continue;
                    }
                    anyQualifyingItem = true;
                }
                BigDecimal qty = item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity();
                BigDecimal price = item.getUnitPrice() == null ? BigDecimal.ZERO : item.getUnitPrice();
                BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
                // bkz. PricingCalculator.computeLine - lineTotal KDV DAHİL (grand) tutulur ve
                // unitMultiplier (İkincil Birim çarpanı) satır brütüne de uygulanır; burada AYNI
                // formülle geri türetilir - qty*price*multiplier BRÜT (KDV hariç, indirim
                // öncesi), lineTotal/(1+KDV%) ise NET (KDV hariç, indirim SONRASI, bkz. sınıf
                // yorumu "Bilinçli kapsam notu (İskonto)").
                BigDecimal vatRate = item.getVatRate() == null ? BigDecimal.ZERO : item.getVatRate();
                BigDecimal lineTotal = item.getLineTotal() == null ? BigDecimal.ZERO : item.getLineTotal();
                BigDecimal vatDivisor = BigDecimal.ONE.add(vatRate.divide(HUNDRED, 6, RoundingMode.HALF_UP));
                BigDecimal itemNetPreVat = vatDivisor.compareTo(BigDecimal.ZERO) == 0 ? lineTotal : lineTotal.divide(vatDivisor, 6, RoundingMode.HALF_UP);
                lineGross = lineGross.add(qty.multiply(price).multiply(multiplier));
                lineNet = lineNet.add(itemNetPreVat);
            }
            if (!anyQualifyingItem) {
                continue;
            }

            BigDecimal grossConverted = exchangeRateService.convert(companyId, lineGross, invCurrency, targetCurrency, inv.getInvoiceDate());
            BigDecimal netConverted = exchangeRateService.convert(companyId, lineNet, invCurrency, targetCurrency, inv.getInvoiceDate());

            Long supplierId = supplier.getId();
            boolean isReturn = netConverted != null && netConverted.compareTo(BigDecimal.ZERO) < 0;
            if (isReturn) {
                returnBySupplier.merge(supplierId, netConverted.abs(), BigDecimal::add);
            } else {
                grossBySupplier.merge(supplierId, grossConverted, BigDecimal::add);
                netBeforeReturnBySupplier.merge(supplierId, netConverted, BigDecimal::add);
                invoiceIdsBySupplier.computeIfAbsent(supplierId, k -> new HashSet<>()).add(inv.getId());
            }
        }

        Set<Long> allSupplierIds = new HashSet<>();
        allSupplierIds.addAll(grossBySupplier.keySet());
        allSupplierIds.addAll(returnBySupplier.keySet());

        List<SupplierPurchaseRowDto> rows = new ArrayList<>();
        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalDiscount = BigDecimal.ZERO;
        BigDecimal totalReturn = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;
        long totalInvoiceCount = 0;

        for (Long supplierId : allSupplierIds) {
            Supplier supplier = suppliersById.get(supplierId);
            BigDecimal gross = grossBySupplier.getOrDefault(supplierId, BigDecimal.ZERO);
            BigDecimal netBeforeReturn = netBeforeReturnBySupplier.getOrDefault(supplierId, BigDecimal.ZERO);
            BigDecimal discount = gross.subtract(netBeforeReturn);
            BigDecimal ret = sum(creditNoteReturnsBySupplier.getOrDefault(supplierId, BigDecimal.ZERO), returnBySupplier.getOrDefault(supplierId, BigDecimal.ZERO));
            long count = invoiceIdsBySupplier.getOrDefault(supplierId, Set.of()).size();
            BigDecimal net = netBeforeReturn.subtract(ret);

            totalGross = totalGross.add(gross);
            totalDiscount = totalDiscount.add(discount);
            totalReturn = totalReturn.add(ret);
            totalNet = totalNet.add(net);
            totalInvoiceCount += count;

            String groupName = supplier.getSupplierGroupId() == null ? null : groupNames.get(supplier.getSupplierGroupId());
            rows.add(new SupplierPurchaseRowDto(
                    supplierId,
                    supplier.getSupplierCode(),
                    supplier.getCompanyName(),
                    groupName,
                    count,
                    round2(gross),
                    round2(discount),
                    round2(ret),
                    round2(net),
                    BigDecimal.ZERO));
        }

        BigDecimal finalTotalNet = totalNet;
        rows = rows.stream()
                .map(r -> new SupplierPurchaseRowDto(
                        r.supplierId(),
                        r.supplierCode(),
                        r.supplierName(),
                        r.supplierGroupName(),
                        r.invoiceCount(),
                        r.grossAmount(),
                        r.discountAmount(),
                        r.returnAmount(),
                        r.netAmount(),
                        finalTotalNet.compareTo(BigDecimal.ZERO) == 0
                                ? BigDecimal.ZERO
                                : r.netAmount().multiply(BigDecimal.valueOf(100)).divide(finalTotalNet, 2, RoundingMode.HALF_UP)))
                .sorted(sortComparator(sortBy, sortDir))
                .toList();

        BigDecimal discountPct = totalGross.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : totalDiscount.multiply(BigDecimal.valueOf(100)).divide(totalGross, 2, RoundingMode.HALF_UP);

        SupplierPurchaseKpiDto kpi = new SupplierPurchaseKpiDto(
                round2(totalGross), round2(totalDiscount), discountPct, round2(totalReturn), round2(totalNet), totalInvoiceCount);

        return new SupplierPurchaseAnalysisResponseDto(kpi, rows, targetCurrency);
    }

    private java.util.Comparator<SupplierPurchaseRowDto> sortComparator(String sortBy, String sortDir) {
        java.util.Comparator<SupplierPurchaseRowDto> comparator =
                switch (sortBy == null ? "netAmount" : sortBy) {
                    case "grossAmount" -> java.util.Comparator.comparing(SupplierPurchaseRowDto::grossAmount);
                    case "discountAmount" -> java.util.Comparator.comparing(SupplierPurchaseRowDto::discountAmount);
                    case "returnAmount" -> java.util.Comparator.comparing(SupplierPurchaseRowDto::returnAmount);
                    case "invoiceCount" -> java.util.Comparator.comparing(SupplierPurchaseRowDto::invoiceCount);
                    case "supplierName" -> java.util.Comparator.comparing(
                            SupplierPurchaseRowDto::supplierName, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()));
                    default -> java.util.Comparator.comparing(SupplierPurchaseRowDto::netAmount);
                };
        // bkz. GÖREV bölüm 4.2 - varsayılan sıralama Net Satın Alma DESC.
        return "asc".equalsIgnoreCase(sortDir) ? comparator : comparator.reversed();
    }

    private static BigDecimal sum(BigDecimal a, BigDecimal b) {
        return (a == null ? BigDecimal.ZERO : a).add(b == null ? BigDecimal.ZERO : b);
    }

    private static BigDecimal round2(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
