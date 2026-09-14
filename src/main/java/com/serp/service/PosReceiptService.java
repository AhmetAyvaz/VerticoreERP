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
    private final StockLotService stockLotService;
    private final DocumentSequenceService documentSequenceService;
    private final DocumentNumberingService documentNumberingService;
    private final SystemParameterService systemParameterService;
    private final com.serp.repository.PosReceiptPaymentRepository posReceiptPaymentRepository;
    private final JournalPostingService journalPostingService;
    private final com.serp.repository.PosShiftRepository posShiftRepository;
    private final WarehouseLocationService warehouseLocationService;

    public PosReceiptService(
            PosReceiptRepository posReceiptRepository,
            PosReceiptItemRepository posReceiptItemRepository,
            ProductRepository productRepository,
            StockMovementService stockMovementService,
            StockLotService stockLotService,
            DocumentSequenceService documentSequenceService,
            DocumentNumberingService documentNumberingService,
            SystemParameterService systemParameterService,
            com.serp.repository.PosReceiptPaymentRepository posReceiptPaymentRepository,
            JournalPostingService journalPostingService,
            com.serp.repository.PosShiftRepository posShiftRepository,
            WarehouseLocationService warehouseLocationService) {
        this.posShiftRepository = posShiftRepository;
        this.posReceiptRepository = posReceiptRepository;
        this.posReceiptItemRepository = posReceiptItemRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.stockLotService = stockLotService;
        this.documentSequenceService = documentSequenceService;
        this.documentNumberingService = documentNumberingService;
        this.systemParameterService = systemParameterService;
        this.posReceiptPaymentRepository = posReceiptPaymentRepository;
        this.journalPostingService = journalPostingService;
        this.warehouseLocationService = warehouseLocationService;
    }

    private static final java.util.Set<String> POS_METHODS =
            java.util.Set.of("NAKIT", "KREDI_KARTI", "ACIK_HESAP", "YEMEK_CEKI", "HEDIYE_CEKI", "HAVALE");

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

        // bkz. PROGRESS madde 136 - çoklu kasa: kasa verildiyse o kasada AÇIK vardiya zorunlu.
        Long shiftId = null;
        if (request.getRegisterId() != null) {
            com.serp.domain.pos.PosShift openShift = posShiftRepository
                    .findFirstByCompanyIdAndRegisterIdAndStatusOrderByOpenedAtDesc(companyId, request.getRegisterId(), "OPEN")
                    .orElseThrow(() -> new BusinessRuleViolationException(
                            "Bu kasa için açık vardiya bulunamadı. Lütfen önce vardiya başlatın."));
            shiftId = openShift.getId();
        }
        PosReceiptPaymentType paymentType;
        try {
            paymentType = PosReceiptPaymentType.valueOf(request.getPaymentType());
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Geçersiz ödeme tipi: " + request.getPaymentType());
        }

        PosReceipt receipt = new PosReceipt();
        receipt.setCompanyId(companyId);
        receipt.setWarehouseId(request.getWarehouseId());
        receipt.setRegisterId(request.getRegisterId());
        receipt.setShiftId(shiftId);
        receipt.setIsCorporateEinvoice(Boolean.TRUE.equals(request.getCorporateEinvoice()));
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
            // bkz. PROGRESS madde 193 - canlı bulgu: bu fişte lot/seri no tutacak alan HİÇ yoktu -
            // İrsaliye/Fatura kalemleriyle AYNI desen (bkz. SalesInvoiceService).
            item.setLotNo(line.getLotNo());
            item.setSerialNo(line.getSerialNo());
            if (line.getSerialNumbers() != null && !line.getSerialNumbers().isEmpty()) {
                item.setSerialNumbers(String.join(",", line.getSerialNumbers()));
            }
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

        // bkz. PROGRESS madde 133 FAZ B ([TC-POS-003]) - parçalı ödeme bileşenleri (verilmezse
        // legacy nakit/kart tek/iki bileşene çevrilir); toplamı grandTotal'e eşit olmalı.
        List<PosReceiptPaymentLeg> legs = resolvePaymentLegs(request, grandTotal, receipt);
        BigDecimal paid = legs.stream().filter(l -> !"ACIK_HESAP".equals(l.method())).map(PosReceiptPaymentLeg::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal open = legs.stream().filter(l -> "ACIK_HESAP".equals(l.method())).map(PosReceiptPaymentLeg::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        receipt.setPaidAmount(paid);
        receipt.setOpenAmount(open);

        PosReceipt saved = posReceiptRepository.save(receipt);
        for (PosReceiptItem item : items) {
            item.setReceiptId(saved.getId());
        }
        posReceiptItemRepository.saveAll(items);

        for (PosReceiptItem item : items) {
            Product product = productRepository.findById(item.getProductId()).orElseThrow();
            stockMovementService.recordOut(
                    companyId, item.getProductId(), saved.getWarehouseId(), StockMovementType.POS_CIKIS, saved.getId(), item.getQuantity(), product.getPurchasePrice());
            // bkz. PROGRESS madde 199 - canlı bulgu (bug-hunting fork'u, 28. tur): lokasyon takipli
            // bir depoda bu çağrı eskiden hiç yapılmıyordu - stock_by_location POS satışlarında
            // kalıcı olarak senkron dışı kalıyordu (madde 171'in kurduğu AYNI desen).
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, saved.getWarehouseId(), item.getProductId(), item.getQuantity().negate());
            // bkz. PROGRESS madde 193 - canlı bulgu: lot/seri takipli üründe bu çağrı eskiden hiç
            // yapılmıyordu - stock_lots kalıcı olarak senkron dışı kalıyordu. İrsaliye/Fatura
            // kalemleriyle AYNI desen (bkz. SalesInvoiceService#approve).
            if (stockLotService.isTracked(product)) {
                List<String> serials = parseSerialNumbers(item.getSerialNumbers());
                if (!serials.isEmpty()) {
                    java.time.LocalDate lastExpiry = null;
                    for (String serial : serials) {
                        var consumed = stockLotService.issue(companyId, product, saved.getWarehouseId(),
                                BigDecimal.ONE, null, serial);
                        if (!consumed.isEmpty()) {
                            lastExpiry = consumed.get(0).expiryDate();
                        }
                    }
                    item.setSerialNo(serials.get(0));
                    item.setExpiryDate(lastExpiry);
                } else {
                    var consumed = stockLotService.issue(companyId, product, saved.getWarehouseId(),
                            item.getQuantity(), item.getLotNo(), item.getSerialNo());
                    if (!consumed.isEmpty()) {
                        item.setLotNo(consumed.get(0).lotNo());
                        item.setSerialNo(consumed.get(0).serialNo());
                        item.setExpiryDate(consumed.get(0).expiryDate());
                    }
                }
                posReceiptItemRepository.save(item);
            }
        }

        int order = 0;
        for (PosReceiptPaymentLeg leg : legs) {
            com.serp.domain.sales.PosReceiptPayment pp = new com.serp.domain.sales.PosReceiptPayment();
            pp.setCompanyId(companyId);
            pp.setReceiptId(saved.getId());
            pp.setMethod(leg.method());
            pp.setAmount(leg.amount());
            pp.setAccountId(leg.accountId());
            pp.setReference(leg.reference());
            pp.setSortOrder(order += 10);
            posReceiptPaymentRepository.save(pp);
            postPosCollectionLeg(companyId, saved, leg, cashierUserId);
        }
        return saved;
    }

    private record PosReceiptPaymentLeg(String method, BigDecimal amount, Long accountId, String reference) {}

    private List<PosReceiptPaymentLeg> resolvePaymentLegs(PosReceiptCreateRequestDto request, BigDecimal grandTotal, PosReceipt receipt) {
        List<PosReceiptPaymentLeg> legs = new java.util.ArrayList<>();
        if (request.getPayments() != null && !request.getPayments().isEmpty()) {
            for (var d : request.getPayments()) {
                String method = d.getMethod() == null ? "" : d.getMethod().trim().toUpperCase();
                if (!POS_METHODS.contains(method)) {
                    throw new BusinessRuleViolationException("Geçersiz POS ödeme bileşeni: " + d.getMethod());
                }
                BigDecimal amt = nz(d.getAmount());
                if (amt.signum() <= 0) {
                    continue;
                }
                legs.add(new PosReceiptPaymentLeg(method, amt.setScale(2, RoundingMode.HALF_UP), d.getAccountId(),
                        d.getReference() == null || d.getReference().isBlank() ? null : d.getReference().trim()));
            }
        } else {
            BigDecimal cash = nz(request.getCashAmount());
            BigDecimal card = nz(request.getCardAmount());
            if (cash.signum() > 0) {
                legs.add(new PosReceiptPaymentLeg("NAKIT", cash.min(grandTotal), request.getCashAccountId(), null));
            }
            if (card.signum() > 0) {
                legs.add(new PosReceiptPaymentLeg("KREDI_KARTI", card, request.getCardAccountId(), null));
            }
            if (legs.isEmpty()) {
                legs.add(new PosReceiptPaymentLeg(
                        receipt.getPaymentType() == PosReceiptPaymentType.KREDI_KARTI ? "KREDI_KARTI" : "NAKIT",
                        grandTotal, request.getCashAccountId() != null ? request.getCashAccountId() : request.getCardAccountId(), null));
            }
        }
        // Nakit fazla ödeme (para üstü) grandTotal'e indirilir; toplam eşitliği bunun ÜZERİNDEN kontrol edilir.
        BigDecimal sum = legs.stream().map(PosReceiptPaymentLeg::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.subtract(grandTotal).abs().compareTo(new BigDecimal("0.05")) > 0) {
            throw new BusinessRuleViolationException(
                    "Parçalı ödeme toplamı (" + sum + ") fiş toplamına (" + grandTotal + ") eşit değil.");
        }
        return legs;
    }

    /** bkz. PROGRESS madde 133 FAZ B ([TC-POS-003]) - bir ödeme bileşeni için tahsilat fişi:
     * [bileşen hesabı] BORÇ / 120.01 ALACAK. Açık hesap → fiş yok (cari borç gün sonu
     * faturasıyla 120'de doğar). */
    private void postPosCollectionLeg(Long companyId, PosReceipt receipt, PosReceiptPaymentLeg leg, Long userId) {
        if ("ACIK_HESAP".equals(leg.method())) {
            return;
        }
        String account = systemParameterService.getString(companyId, "POS_ACCT_" + leg.method(), defaultLegAccount(leg.method()));
        journalPostingService.postOrWarn(com.serp.engine.PostingContext.builder()
                .companyId(companyId)
                .eventType(com.serp.domain.accounting.PostingEventType.POS_RECEIPT_POSTED)
                .sourceDocumentId(receipt.getId())
                .grandTotal(leg.amount())
                .entryDate(receipt.getSaleDatetime().toLocalDate())
                .createdBy(userId)
                .partyType(com.serp.domain.common.PartyType.CUSTOMER)
                .partyId(receipt.getCustomerId())
                .description("POS Tahsilat (" + leg.method() + ") - Fiş " + receipt.getReceiptNumber())
                .extraFields(java.util.Map.of("party_account_code", account))
                .build());
    }

    private static String defaultLegAccount(String method) {
        return switch (method) {
            case "NAKIT" -> "100.01";
            case "KREDI_KARTI" -> "108.01";
            case "YEMEK_CEKI" -> "108.02";
            case "HEDIYE_CEKI" -> "108.03";
            case "HAVALE" -> "102.01";
            default -> "108.01";
        };
    }

    public List<com.serp.domain.sales.PosReceiptPayment> paymentsOf(Long receiptId) {
        return posReceiptPaymentRepository.findByReceiptIdOrderBySortOrderAsc(receiptId);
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
            // bkz. PROGRESS madde 199 - create()'in AYNI eksikliği iptalde de vardı - simetrik geri alma.
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, receipt.getWarehouseId(), item.getProductId(), item.getQuantity());
            // bkz. PROGRESS madde 193 - canlı bulgu: create()'in issue()'ıyla SİMETRİK receive()
            // burada hiç çağrılmıyordu - fiş iptalinde current_stock doğru geri artsa da
            // stock_lots kalıcı olarak eksik kalıyordu.
            if (stockLotService.isTracked(product)) {
                List<String> serials = parseSerialNumbers(item.getSerialNumbers());
                if (!serials.isEmpty()) {
                    for (String serial : serials) {
                        stockLotService.receive(companyId, product, receipt.getWarehouseId(), BigDecimal.ONE,
                                null, serial, null, item.getExpiryDate(), null);
                    }
                } else if (item.getLotNo() != null || item.getSerialNo() != null) {
                    stockLotService.receive(companyId, product, receipt.getWarehouseId(), item.getQuantity(),
                            item.getLotNo(), item.getSerialNo(), null, item.getExpiryDate(), null);
                }
            }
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

    /** bkz. PROGRESS madde 193 - SERIAL takipli kalemde miktar>1 için virgülle ayrılmış seri no
     * listesi (bkz. SalesInvoiceService'deki aynı yardımcı). */
    private static List<String> parseSerialNumbers(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
