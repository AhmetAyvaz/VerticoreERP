package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.sales.PosReceipt;
import com.serp.domain.sales.PosReceiptInvoiceStatus;
import com.serp.domain.sales.PosReceiptItem;
import com.serp.domain.sales.PosReceiptPaymentType;
import com.serp.domain.sales.PosReceiptStatus;
import com.serp.repository.PosReceiptItemRepository;
import com.serp.repository.PosReceiptRepository;
import com.serp.repository.ProductRepository;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptItemRequestDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

/**
 * bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt.
 *
 * <p><b>Mimari karar - Ödeme/Fatura oluşturma BURADA YAPILMAZ:</b> "Kasa/Banka için otomatik
 * Tahsilat Fişi" (bölüm 2.C.3) ZATEN tam doğrulamalı, komisyon-hesaplı, journal-postingli bir
 * akışa sahip {@code PaymentController#create}'in YENİDEN YAZILMASI yerine, bu servis SADECE
 * fişi+stok düşümünü atomik olarak oluşturur; İSTEMCİ ardından {@code POST /api/finance/
 * payments}'i (mevcut, tam doğrulanmış akış) doğrudan çağırır ve dönen ödeme id'lerini {@link
 * #attachPayments} ile fişe geri bağlar. Aynı ilke Fatura oluşturma için de geçerlidir - "Faturaya
 * Dönüştür"/"Gün Sonu" akışları {@code POST /api/sales/invoices} + {@code /approve}'u (mevcut,
 * tam doğrulanmış - numaralandırma/KDV/muhasebe kaydı) İSTEMCİ tarafında çağırır, bu servis
 * yalnızca {@link #linkInvoice}/{@link #batchLinkInvoice} ile sonucu fiş(ler)e bağlar. Bu, bu
 * kod tabanının (ReturnFormPage/StockCountingScannerPage vb.) YERLEŞİK "istemci-orkestrasyonlu
 * çok adımlı akış" konvansiyonuyla TUTARLIDIR ve mevcut, iyi test edilmiş iş kurallarının
 * (komisyon hesabı, kasa bakiye guard'ı, e-fatura numaralandırma) BİREBİR aynısını, ikinci bir
 * kopya yazmadan kullanır.
 */
@Service
public class PosReceiptService {

    private final PosReceiptRepository posReceiptRepository;
    private final PosReceiptItemRepository posReceiptItemRepository;
    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final DocumentSequenceService documentSequenceService;
    private final DocumentNumberingService documentNumberingService;
    private final SystemParameterService systemParameterService;

    public PosReceiptService(
            PosReceiptRepository posReceiptRepository,
            PosReceiptItemRepository posReceiptItemRepository,
            ProductRepository productRepository,
            StockMovementService stockMovementService,
            DocumentSequenceService documentSequenceService,
            DocumentNumberingService documentNumberingService,
            SystemParameterService systemParameterService) {
        this.posReceiptRepository = posReceiptRepository;
        this.posReceiptItemRepository = posReceiptItemRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.documentSequenceService = documentSequenceService;
        this.documentNumberingService = documentNumberingService;
        this.systemParameterService = systemParameterService;
    }

    public List<PosReceipt> list(Long companyId) {
        return posReceiptRepository.findByCompanyIdOrderBySaleDatetimeDesc(companyId);
    }

    public PosReceipt getById(Long companyId, Long id) {
        return posReceiptRepository
                .findById(id)
                .filter(r -> companyId.equals(r.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Fiş bulunamadı: id=" + id));
    }

    public List<PosReceiptItem> itemsOf(Long receiptId) {
        return posReceiptItemRepository.findByReceiptId(receiptId);
    }

    /** bkz. GÖREV bölüm 3.C "Gün Sonu" - seçili gün + depo için henüz faturalanmamış TÜM
     * (SATILDI durumundaki) fişler. */
    public List<PosReceipt> pending(Long companyId, Long warehouseId, LocalDate date) {
        return posReceiptRepository.findByCompanyIdAndWarehouseIdAndInvoiceStatusAndStatusAndSaleDatetimeBetween(
                companyId, warehouseId, PosReceiptInvoiceStatus.FATURALANMADI, PosReceiptStatus.SATILDI, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    /** bkz. GÖREV bölüm 2.C.1/2 - "sales_pos_receipts tablosuna Fiş Kaydı atılır" + "Depo
     * stoklarından ürün miktarları anında düşülür (STOK_CIKIS)". Sunucu tarafında YENİDEN
     * hesaplanır (istemcinin gönderdiği tutarlara GÜVENİLMEZ - bu projenin her yerdeki ilkesi). */
    @Transactional
    public PosReceipt create(Long companyId, Long cashierUserId, PosReceiptCreateRequestDto request) {
        // bkz. AUDIT_REPORT.md v5 bulgu 2.1 - eskiden POS_ENABLED hiçbir yerde (ne menüde ne
        // API'de) okunmuyordu - Kontrol Paneli'nden "kapatılan" POS modülü REST çağrılarıyla
        // tam çalışır durumda kalıyordu.
        if (!systemParameterService.getBoolean(companyId, "POS_ENABLED", true)) {
            throw new BusinessRuleViolationException("POS Terminali modülü bu şirket için kapalı.");
        }
        if (request.getWarehouseId() == null) throw new BusinessRuleViolationException("Depo seçiniz");
        if (request.getCustomerId() == null) throw new BusinessRuleViolationException("Müşteri seçiniz");
        if (request.getItems() == null || request.getItems().isEmpty()) throw new BusinessRuleViolationException("Sepet boş");
        PosReceiptPaymentType paymentType;
        try {
            paymentType = PosReceiptPaymentType.valueOf(request.getPaymentType());
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Geçersiz ödeme tipi: " + request.getPaymentType());
        }

        PosReceipt receipt = new PosReceipt();
        receipt.setCompanyId(companyId);
        receipt.setWarehouseId(request.getWarehouseId());
        receipt.setCustomerId(request.getCustomerId());
        receipt.setCashierUserId(cashierUserId);
        receipt.setReceiptNumber(nextReceiptNumber(companyId));
        receipt.setSaleDatetime(LocalDateTime.now());
        receipt.setPaymentType(paymentType);
        receipt.setCashAmount(nz(request.getCashAmount()));
        receipt.setCardAmount(nz(request.getCardAmount()));
        receipt.setReceivedCashAmount(request.getReceivedCashAmount());
        receipt.setCashAccountId(request.getCashAccountId());
        receipt.setCardAccountId(request.getCardAccountId());
        receipt.setStatus(PosReceiptStatus.SATILDI);
        receipt.setInvoiceStatus(PosReceiptInvoiceStatus.FATURALANMADI);
        receipt.setCreatedAt(LocalDateTime.now());

        BigDecimal netTotal = BigDecimal.ZERO;
        BigDecimal vatTotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        // bkz. GÖREV bölüm 2.C "Genel Toplam Paneli" - Alınan Nakit'ten hesaplanan Para Üstü,
        // grandTotal HENÜZ bilinmediğinden kalemler hesaplandıktan SONRA (asağıda) tamamlanır.
        List<PosReceiptItem> items = new java.util.ArrayList<>();
        for (PosReceiptItemRequestDto line : request.getItems()) {
            Product product = productRepository
                    .findById(line.getProductId())
                    .orElseThrow(() -> new BusinessRuleViolationException("Ürün bulunamadı: id=" + line.getProductId()));
            BigDecimal quantity = line.getQuantity();
            if (quantity == null || quantity.signum() <= 0) {
                throw new BusinessRuleViolationException(product.getProductName() + " için miktar sıfırdan büyük olmalıdır.");
            }
            // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu (bölüm 2) - POS_ALLOW_PRICE_CHANGE
            // V6'dan beri seed edilmişti ama HİÇBİR yerde okunmuyordu; kasiyer parametre ne
            // olursa olsun fiyatı DAİMA değiştirebiliyordu. Artık false ise istemcinin gönderdiği
            // unitPrice YOK SAYILIR, satır DAİMA ürünün kayıtlı satış fiyatıyla hesaplanır.
            boolean allowPriceChange = systemParameterService.getBoolean(companyId, "POS_ALLOW_PRICE_CHANGE", true);
            BigDecimal unitPrice = (allowPriceChange && line.getUnitPrice() != null) ? line.getUnitPrice() : nz(product.getSalesPrice());
            BigDecimal vatRate = line.getVatRate() != null ? line.getVatRate() : nz(product.getSalesVatRate());
            BigDecimal gross = unitPrice.multiply(quantity);
            BigDecimal discountAmount = BigDecimal.ZERO;
            if ("PERCENT".equals(line.getDiscountType()) && line.getDiscountValue() != null) {
                discountAmount = gross.multiply(line.getDiscountValue()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            } else if ("AMOUNT".equals(line.getDiscountType()) && line.getDiscountValue() != null) {
                discountAmount = line.getDiscountValue();
            }
            if (discountAmount.compareTo(gross) > 0) discountAmount = gross;
            BigDecimal netAmount = gross.subtract(discountAmount).setScale(2, RoundingMode.HALF_UP);
            BigDecimal vatAmount = netAmount.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = netAmount.add(vatAmount);

            PosReceiptItem item = new PosReceiptItem();
            item.setProductId(product.getId());
            item.setQuantity(quantity);
            item.setUnitPrice(unitPrice);
            item.setVatRate(vatRate);
            item.setDiscountType(line.getDiscountType());
            item.setDiscountValue(line.getDiscountValue());
            item.setNetAmount(netAmount);
            item.setVatAmount(vatAmount);
            item.setLineTotal(lineTotal);
            items.add(item);

            netTotal = netTotal.add(netAmount);
            vatTotal = vatTotal.add(vatAmount);
            discountTotal = discountTotal.add(discountAmount);
        }

        receipt.setNetTotal(netTotal);
        receipt.setVatTotal(vatTotal);
        receipt.setDiscountTotal(discountTotal);
        BigDecimal grandTotal = netTotal.add(vatTotal);
        receipt.setGrandTotal(grandTotal);
        if (request.getReceivedCashAmount() != null) {
            BigDecimal cashPortion = paymentType == PosReceiptPaymentType.KREDI_KARTI ? BigDecimal.ZERO : receipt.getCashAmount();
            receipt.setChangeAmount(request.getReceivedCashAmount().subtract(cashPortion).max(BigDecimal.ZERO));
        }

        PosReceipt saved = posReceiptRepository.save(receipt);
        for (PosReceiptItem item : items) {
            item.setReceiptId(saved.getId());
        }
        posReceiptItemRepository.saveAll(items);

        for (PosReceiptItem item : items) {
            Product product = productRepository.findById(item.getProductId()).orElseThrow();
            stockMovementService.recordOut(
                    companyId, item.getProductId(), saved.getWarehouseId(), StockMovementType.POS_CIKIS, saved.getId(), item.getQuantity(), product.getPurchasePrice());
        }

        return saved;
    }

    /** bkz. sınıf yorumu - istemci `/api/finance/payments`i çağırdıktan SONRA dönen id'leri
     * buraya kaydeder (iptal anındaki ters-kayıt geri-bağlantısı için). */
    @Transactional
    public PosReceipt attachPayments(Long companyId, Long id, Long cashPaymentId, Long cardPaymentId) {
        PosReceipt receipt = getById(companyId, id);
        if (cashPaymentId != null) receipt.setCashPaymentId(cashPaymentId);
        if (cardPaymentId != null) receipt.setCardPaymentId(cardPaymentId);
        return posReceiptRepository.save(receipt);
    }

    /** bkz. GÖREV bölüm 3.B "Fiş İptal" - "Stokları depoya geri ekler (STOK_GIRIS)" + durumu
     * İPTAL yapar. Kasa/Banka ters-kaydı İSTEMCİ tarafında (bkz. sınıf yorumu) `cashPaymentId`/
     * `cardPaymentId`nin `/api/finance/payments/{id}/cancel`ine AYRICA çağrılmasıyla yapılır. */
    @Transactional
    public PosReceipt cancel(Long companyId, Long id) {
        PosReceipt receipt = getById(companyId, id);
        if (receipt.getStatus() == PosReceiptStatus.IPTAL) {
            throw new BusinessRuleViolationException("Bu fiş zaten iptal edilmiş: " + receipt.getReceiptNumber());
        }
        if (receipt.getInvoiceStatus() == PosReceiptInvoiceStatus.FATURALANDI) {
            throw new BusinessRuleViolationException("Faturalandırılmış bir fiş iptal edilemez: " + receipt.getReceiptNumber());
        }
        for (PosReceiptItem item : itemsOf(id)) {
            Product product = productRepository.findById(item.getProductId()).orElseThrow();
            stockMovementService.recordIn(
                    companyId, item.getProductId(), receipt.getWarehouseId(), StockMovementType.POS_IPTAL, receipt.getId(), item.getQuantity(), product.getPurchasePrice());
        }
        receipt.setStatus(PosReceiptStatus.IPTAL);
        return posReceiptRepository.save(receipt);
    }

    /** bkz. GÖREV bölüm 3.B "Faturaya Dönüştür" - tekil fiş. */
    @Transactional
    public PosReceipt linkInvoice(Long companyId, Long id, Long invoiceId) {
        PosReceipt receipt = getById(companyId, id);
        if (receipt.getInvoiceStatus() == PosReceiptInvoiceStatus.FATURALANDI) {
            throw new BusinessRuleViolationException("Bu fiş zaten faturalandırılmış: " + receipt.getReceiptNumber());
        }
        receipt.setInvoiceId(invoiceId);
        receipt.setInvoiceStatus(PosReceiptInvoiceStatus.FATURALANDI);
        return posReceiptRepository.save(receipt);
    }

    /** bkz. GÖREV bölüm 3.C.4 "Gün Sonu" - "İlgili tüm fişlerin durumunu Faturalandı olarak
     * günceller ve fatura ID'sini fişlere bağlar" (toplu). */
    @Transactional
    public List<PosReceipt> batchLinkInvoice(Long companyId, List<Long> receiptIds, Long invoiceId) {
        List<PosReceipt> updated = new java.util.ArrayList<>();
        for (Long id : receiptIds) {
            updated.add(linkInvoice(companyId, id, invoiceId));
        }
        return updated;
    }

    private String nextReceiptNumber(Long companyId) {
        long sequence = documentSequenceService.next(companyId, "POS_RECEIPT");
        return documentNumberingService.generate(companyId, "POS_RECEIPT_NUMBERING_FORMAT", "FIS", sequence);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
