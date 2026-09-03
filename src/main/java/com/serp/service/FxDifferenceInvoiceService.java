package com.serp.service;

import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-DOVIZ-004]) - Kur Farkı Faturası otomasyonu (KDV Genel
 * Uygulama Tebliği III/A-5.3). Dövizli bir fatura, tahsilat/ödeme tarihinde farklı kurla
 * kapandığında ortaya çıkan kur farkı için KDV'li bir kur farkı faturası TASLAĞI üretir
 * (kaynak faturanın müşteri/tedarikçisi, KDV oranı ve para birimi TRY). Kullanıcı taslağı
 * normal fatura akışında gözden geçirip onaylar.
 *
 * <p>{@code differenceTl} = KDV HARİÇ matrah (kur farkı tutarı); KDV üzerine hesaplanır.
 * Lehe fark (firma kazandı) → satış faturası; aleyhe fark → alış faturası.
 */
@Service
public class FxDifferenceInvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final NumeratorService numeratorService;
    private final SystemParameterService systemParameterService;

    public FxDifferenceInvoiceService(
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            NumeratorService numeratorService,
            SystemParameterService systemParameterService) {
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.numeratorService = numeratorService;
        this.systemParameterService = systemParameterService;
    }

    public record Result(String documentKind, Long invoiceId, String invoiceNumber,
            BigDecimal net, BigDecimal vat, BigDecimal grand) {}

    /** Satış tarafı kur farkı faturası taslağı (müşteri lehine/aleyhine fark). */
    @Transactional
    public Result createSalesFxDifference(Long companyId, Long sourceInvoiceId, BigDecimal differenceTl, Long userId) {
        Invoice src = invoiceRepository.findById(sourceInvoiceId)
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Kaynak fatura bulunamadi: id=" + sourceInvoiceId));
        assertEnabled(companyId);
        BigDecimal net = differenceTl.abs().setScale(2, RoundingMode.HALF_UP);
        BigDecimal vatRate = dominantVatRate(src.getItems().stream().map(InvoiceItem::getVatRate).toList());
        BigDecimal vat = net.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal grand = net.add(vat);

        Invoice inv = new Invoice();
        inv.setCompanyId(companyId);
        inv.setInvoiceNumber(number(companyId, NumeratorObjectType.SALES_INVOICE, "KF"));
        inv.setCustomerId(src.getCustomerId());
        inv.setWarehouseId(src.getWarehouseId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setPaymentType(src.getPaymentType());
        inv.setInvoiceProfile(src.getInvoiceProfile());
        inv.setInvoiceType("KUR_FARKI");
        inv.setCurrency("TRY");
        inv.setNetTotal(net);
        inv.setVatTotal(vat);
        inv.setGrandTotal(grand);
        inv.setRemainingBalance(grand);
        inv.setNotes("Kur farkı faturası - kaynak: " + src.getInvoiceNumber() + " (" + src.getCurrency() + ")");

        InvoiceItem item = new InvoiceItem();
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(net);
        item.setVatRate(vatRate);
        item.setLineTotal(grand);
        item.setInvoice(inv);
        inv.getItems().add(item);

        Invoice saved = invoiceRepository.save(inv);
        return new Result("SALES", saved.getId(), saved.getInvoiceNumber(), net, vat, grand);
    }

    /** Alış tarafı kur farkı faturası taslağı. */
    @Transactional
    public Result createPurchaseFxDifference(Long companyId, Long sourceInvoiceId, BigDecimal differenceTl, Long userId) {
        PurchaseInvoice src = purchaseInvoiceRepository.findById(sourceInvoiceId)
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Kaynak fatura bulunamadi: id=" + sourceInvoiceId));
        assertEnabled(companyId);
        BigDecimal net = differenceTl.abs().setScale(2, RoundingMode.HALF_UP);
        BigDecimal vatRate = dominantVatRate(src.getItems().stream().map(PurchaseInvoiceItem::getVatRate).toList());
        BigDecimal vat = net.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal grand = net.add(vat);

        PurchaseInvoice inv = new PurchaseInvoice();
        inv.setCompanyId(companyId);
        inv.setInvoiceNumber(number(companyId, NumeratorObjectType.PURCHASE_INVOICE, "KF"));
        inv.setSupplierId(src.getSupplierId());
        inv.setWarehouseId(src.getWarehouseId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setCurrency("TRY");
        inv.setNetTotal(net);
        inv.setVatTotal(vat);
        inv.setGrandTotal(grand);
        inv.setRemainingBalance(grand);

        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(net);
        item.setVatRate(vatRate);
        item.setLineTotal(grand);
        item.setPurchaseInvoice(inv);
        inv.getItems().add(item);

        PurchaseInvoice saved = purchaseInvoiceRepository.save(inv);
        return new Result("PURCHASE", saved.getId(), saved.getInvoiceNumber(), net, vat, grand);
    }

    private void assertEnabled(Long companyId) {
        if (!systemParameterService.getBoolean(companyId, "FX_DIFF_INVOICE_ENABLED", true)) {
            throw new BusinessRuleViolationException("Kur farkı faturası otomasyonu kapalı (FX_DIFF_INVOICE_ENABLED)");
        }
    }

    private String number(Long companyId, NumeratorObjectType type, String fallbackPrefix) {
        try {
            String n = numeratorService.generate(companyId, type, null);
            if (n != null && !n.isBlank()) {
                return n;
            }
        } catch (RuntimeException ignore) {
            // numaratör tanımlı değil
        }
        return fallbackPrefix + "-" + System.currentTimeMillis();
    }

    private static BigDecimal dominantVatRate(java.util.List<BigDecimal> rates) {
        return rates.stream().filter(r -> r != null && r.signum() > 0).findFirst().orElse(new BigDecimal("20"));
    }
}
