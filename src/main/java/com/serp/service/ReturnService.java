package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.InvoiceItem;
import com.serp.engine.PostingContext;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Satis/alis iadesi onay akisi (bkz. serp-spec.md SS1.13, SS2.8 ve SS15
 * madde 4d): stok hareketi (IADE_GIRIS/IADE_CIKIS) + otomatik yevmiye
 * kaydi. Bu servis yalnizca SALES_RETURN_DOCUMENT_MODE / PURCH_RETURN_
 * DOCUMENT_MODE = CREDIT_NOTE iken kullanilir; NEGATIVE_INVOICE modunda
 * iade ayri bir belge uretmez, mevcut Sales/PurchaseInvoiceService.approve()
 * negatif miktar/tutarla tekrar calisarak dogal bir ters kayit olusturur
 * (bkz. SS9.3 "Not").
 *
 * <p>bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
 * EKRANLARI REFACTORING" master prompt bölüm 2/3/4 - bu görevden ÖNCE {@link #approve} yalnızca
 * stok hareketi + yevmiye postalıyordu; Cari Bakiye entegrasyonu HİÇ yoktu ve stok hareketine
 * (satış iadesinde) YANLIŞLIKLA iadenin FATURA/satış fiyatı "maliyet" olarak yazılıyordu (bkz.
 * GÖREV bölüm 2 "Faturadaki satış fiyatı stok maliyeti olarak yazılmamalıdır" - gerçek bir hata,
 * kod okunarak doğrulandı). Bu görevle: (a) satış iadesinde stok girişi artık ürünün GERÇEK
 * maliyetiyle (orijinal faturanın satır-snapshot'ı varsa ONUNLA, yoksa ürünün güncel
 * `purchasePrice`siyle) kayıtlanır, (b) Cari Hesap bakiyesi SalesInvoiceService/
 * PurchaseInvoiceService'teki AYNI doğrudan `customer.setBalance()`/`supplier.setBalance()`
 * deseniyle güncellenir, (c) STMM ters kaydı (153/621, V44 - {@link
 * com.serp.domain.accounting.AmountBasis#COST_TOTAL}) otomatik yevmiye fişine eklenir. TÜM bu
 * adımlar (stok + cari + yevmiye) HALEN TEK bir {@code @Transactional} metod içindedir (ACID) -
 * herhangi bir adımda hata olursa TÜMÜ rollback olur.
 */
@Service
public class ReturnService {

    private final CreditNoteRepository creditNoteRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final DomainEventDispatcher domainEventDispatcher;
    private final InvoiceRepository invoiceRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    // bkz. PROGRESS madde 143 FAZ 5 - kısmi iade sonrası sepet kampanyası eşik-altı tespiti.
    // bkz. PROGRESS madde 158 F7 - BUY_X_GET_Y hediye satırı eşik-altı tespiti + parametrik clawback.
    private final com.serp.repository.CampaignRepository campaignRepository;
    private final com.serp.repository.CampaignConditionRepository campaignConditionRepository;
    private final com.serp.repository.CampaignRewardRepository campaignRewardRepository;
    private final com.serp.repository.PricingAuditLogRepository pricingAuditLogRepository;
    private final SystemParameterService systemParameterService;
    // bkz. PROGRESS madde 178 - canlı bulgu (bug-hunting fork'u): bu servis madde 163/171'ten
    // TAMAMEN habersizdi - Mal Kabul/Sevkiyat zemini açık bir depoda iade onaylanınca stoğu
    // KENDİSİ doğrudan uyguluyordu (WMS taslağı hiç doğmadan) - oturumun EN İLK bugının (madde
    // 163) birebir aynısı, dördüncü bir belge türünde. Lokasyon senkronu da (madde 171) yoktu.
    private final com.serp.service.wms.WmsStagingGateService wmsStagingGateService;
    private final WarehouseLocationService warehouseLocationService;
    private final StockLotService stockLotService;
    // bkz. PROGRESS madde 185 - canlı bulgu (bug-hunting fork'u): kit/BOM satırı iadesinde bu
    // servis kit'in KENDİ (her zaman 0 olması gereken) stok alanına doğrudan giriş yazıyordu ve
    // bileşenler asla geri yüklenmiyordu (madde 184'ün consumeOutbound'unun simetriği hiç yoktu).
    private final KitComponentService kitComponentService;
    private final ExchangeRateService exchangeRateService;

    public ReturnService(
            CreditNoteRepository creditNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            DomainEventDispatcher domainEventDispatcher,
            InvoiceRepository invoiceRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            com.serp.repository.CampaignRepository campaignRepository,
            com.serp.repository.CampaignConditionRepository campaignConditionRepository,
            com.serp.repository.CampaignRewardRepository campaignRewardRepository,
            com.serp.repository.PricingAuditLogRepository pricingAuditLogRepository,
            SystemParameterService systemParameterService,
            com.serp.service.wms.WmsStagingGateService wmsStagingGateService,
            WarehouseLocationService warehouseLocationService,
            KitComponentService kitComponentService,
            StockLotService stockLotService,
            ExchangeRateService exchangeRateService) {
        this.wmsStagingGateService = wmsStagingGateService;
        this.warehouseLocationService = warehouseLocationService;
        this.kitComponentService = kitComponentService;
        this.stockLotService = stockLotService;
        this.creditNoteRepository = creditNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.domainEventDispatcher = domainEventDispatcher;
        this.invoiceRepository = invoiceRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.campaignRepository = campaignRepository;
        this.campaignConditionRepository = campaignConditionRepository;
        this.campaignRewardRepository = campaignRewardRepository;
        this.pricingAuditLogRepository = pricingAuditLogRepository;
        this.systemParameterService = systemParameterService;
        this.exchangeRateService = exchangeRateService;
    }

    /** bkz. PROGRESS madde 205 - canlı bulgu: madde 203/204'ün kapattığı bug sınıfının üçüncü
     * örneği - {@code SalesInvoiceService#tlEquivalent}/{@code PurchaseInvoiceService
     * #lineUnitCostInTry} ile AYNI ilke: dövizli bir iade belgesinin `grandTotal`'ı iade
     * TARİHİNDEKİ TCMB satış kuruyla TL karşılığına çevrilir; TRY ise (veya kur tanımsızsa)
     * olduğu gibi döner - geriye dönük tam uyumlu. */
    private BigDecimal tlEquivalent(CreditNote creditNote) {
        if (creditNote.getCurrency() == null || "TRY".equalsIgnoreCase(creditNote.getCurrency())) {
            return creditNote.getGrandTotal();
        }
        BigDecimal rate = exchangeRateService.buyingRateInTry(creditNote.getCompanyId(), creditNote.getCurrency(), creditNote.getCreditNoteDate());
        return creditNote.getGrandTotal().multiply(rate).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    @Transactional
    public CreditNote approve(Long creditNoteId, Long approvedByUserId) {
        CreditNote creditNote = creditNoteRepository
                .findById(creditNoteId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Iade belgesi bulunamadı: id=" + creditNoteId));
        if (creditNote.getStatus() != DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki iade onaylanabilir: id=" + creditNoteId);
        }

        // bkz. sınıf yorumu (a) - satış iadesinde orijinal faturanın satır-bazlı maliyet
        // snapshot'ı (varsa) önceden yüklenir; ürün başına tek sorgu (N+1 önleyici).
        Map<Long, BigDecimal> originalUnitCostByProduct = creditNote.getDirection() == Direction.SALES
                ? originalSalesUnitCostByProduct(creditNote.getOriginalInvoiceId())
                : Map.of();

        StockMovementType movementType =
                creditNote.getDirection() == Direction.SALES ? StockMovementType.IADE_GIRIS : StockMovementType.IADE_CIKIS;
        BigDecimal costTotal = BigDecimal.ZERO;
        // bkz. PROGRESS madde 178 - WmsStagingGateService sınıf yorumundaki AYNI karar: Mal
        // Kabul/Sevkiyat zemini açık bir depoda iade bile stoğu KENDİSİ üretmez, WMS taslağına
        // yönlendirilir. Yön, belge düzeyinde SABİT (kalem başına değişmez) - tek seferde çözülür.
        var wmsWarehouse = wmsStagingGateService.findWarehouse(creditNote.getCompanyId(), creditNote.getWarehouseId());
        boolean deferredToWms = creditNote.getDirection() == Direction.SALES
                ? wmsStagingGateService.isInboundDeferred(wmsWarehouse)
                : wmsStagingGateService.isOutboundDeferred(wmsWarehouse);
        // bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - iade kalemlerini KDV oranına göre
        // gruplayıp matrah/KDV/maliyet kırılımı üretilir (VatRateAccountRouter: 610.xx / 391.xx /
        // 153.xx satırları doğru KDV alt hesabına bölünür). Satış ve alış iadesi AYNI yardımcı.
        java.util.List<VatBreakdownFactory.Line> breakdownLines = new java.util.ArrayList<>();
        for (CreditNoteItem item : creditNote.getItems()) {
            PricingCalculator.LineTotals lineTotals = PricingCalculator.computeLine(
                    item.getQuantity(), item.getUnitPrice(), null, null, item.getVatRate());
            BigDecimal lineCost = BigDecimal.ZERO;
            if (creditNote.getDirection() == Direction.SALES) {
                // bkz. GÖREV bölüm 2 "Envanter Giriş Maliyeti Kuralları" - stoğa DÖNEN malın
                // maliyeti, iadenin (satış/kredi) fiyatı DEĞİL, ürünün GERÇEK maliyetidir.
                BigDecimal unitCost = resolveSalesReturnUnitCost(item.getProductId(), originalUnitCostByProduct);
                if (!deferredToWms) {
                    Product returnedProduct = productRepository.findById(item.getProductId()).orElse(null);
                    if (kitComponentService.isKit(returnedProduct)) {
                        // bkz. sınıf yorumu (madde 185) - kit'in KENDİ stok alanına DOKUNULMAZ;
                        // bileşenler BOM'a göre geri yüklenir (madde 184'ün consumeOutbound'unun
                        // tam simetriği).
                        kitComponentService.restoreInbound(creditNote.getCompanyId(), item.getProductId(), item.getQuantity(),
                                creditNote.getWarehouseId(), movementType, creditNote.getId(), "CREDIT_NOTE", item.getId(),
                                "SALES_INVOICE", item.getComponentSerialSelectionsJson());
                    } else {
                        stockMovementService.recordIn(
                                creditNote.getCompanyId(), item.getProductId(), creditNote.getWarehouseId(), movementType,
                                creditNote.getId(), item.getQuantity(), unitCost);
                        warehouseLocationService.adjustBalanceIfLocationRequired(
                                creditNote.getCompanyId(), creditNote.getWarehouseId(), item.getProductId(), item.getQuantity());
                        // bkz. PROGRESS madde 193 - canlı bulgu: kit-dışı (plain) lot/seri takipli
                        // SALES iadesinde bu çağrı eskiden hiç yapılmıyordu (CreditNoteItem'da alan
                        // dahi yoktu) - stock_lots kalıcı olarak senkron dışı kalıyordu. İrsaliye/
                        // Fatura kalemleriyle AYNI desen: kullanıcının seçtiği parti/seri geri
                        // yüklenir (SERIAL zorunlu, LOT/LOT_EXPIRY zorunlu - receive()'ın kendi
                        // doğrulaması).
                        if (stockLotService.isTracked(returnedProduct)) {
                            List<String> serials = parseSerialNumbers(item.getSerialNumbers());
                            if (!serials.isEmpty()) {
                                for (String serial : serials) {
                                    stockLotService.receive(creditNote.getCompanyId(), returnedProduct,
                                            creditNote.getWarehouseId(), BigDecimal.ONE, null, serial, null,
                                            item.getExpiryDate(), null);
                                }
                            } else if (item.getLotNo() != null || item.getSerialNo() != null) {
                                stockLotService.receive(creditNote.getCompanyId(), returnedProduct,
                                        creditNote.getWarehouseId(), item.getQuantity(), item.getLotNo(),
                                        item.getSerialNo(), null, item.getExpiryDate(), null);
                            }
                        }
                    }
                }
                lineCost = item.getQuantity().multiply(unitCost);
                costTotal = costTotal.add(lineCost);
            } else {
                if (!deferredToWms) {
                    stockMovementService.recordOut(
                            creditNote.getCompanyId(), item.getProductId(), creditNote.getWarehouseId(), movementType,
                            creditNote.getId(), item.getQuantity(), item.getUnitPrice());
                    warehouseLocationService.adjustBalanceIfLocationRequired(
                            creditNote.getCompanyId(), creditNote.getWarehouseId(), item.getProductId(), item.getQuantity().negate());
                    // bkz. PROGRESS madde 193 - AYNI bug PURCHASE yönünde de vardı: tedarikçiye
                    // geri gönderilen parti/seri stock_lots'tan hiç düşülmüyordu.
                    Product returnedToSupplierProduct = productRepository.findById(item.getProductId()).orElse(null);
                    if (stockLotService.isTracked(returnedToSupplierProduct)
                            && (item.getLotNo() != null || item.getSerialNo() != null)) {
                        stockLotService.issue(creditNote.getCompanyId(), returnedToSupplierProduct,
                                creditNote.getWarehouseId(), item.getQuantity(), item.getLotNo(), item.getSerialNo());
                    }
                }
            }
            breakdownLines.add(new VatBreakdownFactory.Line(
                    item.getVatRate(), lineTotals.net(), lineTotals.vat(), lineCost));
        }
        if (deferredToWms) {
            // bkz. PROGRESS madde 178 - CreditNoteItem'da lot/seri/SKT alanı henüz yok (bilinçli
            // kapsam sınırı - bkz. sınıf yorumu); yalnızca miktar taşınır, 2 argümanlı kurucu.
            var lines = creditNote.getItems().stream()
                    .map(it -> new com.serp.service.wms.WmsStagingGateService.InvoiceStagingLine(it.getProductId(), it.getQuantity()))
                    .toList();
            if (creditNote.getDirection() == Direction.SALES) {
                wmsStagingGateService.ensureInboundDraftForInvoice(creditNote.getCompanyId(), approvedByUserId, wmsWarehouse,
                        "CREDIT_NOTE", creditNote.getId(), creditNote.getPartyType(), creditNote.getPartyId(),
                        creditNote.getCreditNoteNumber(), lines);
            } else {
                wmsStagingGateService.ensureOutboundDraftForInvoice(creditNote.getCompanyId(), approvedByUserId, wmsWarehouse,
                        "CREDIT_NOTE", creditNote.getId(), creditNote.getPartyType(), creditNote.getPartyId(),
                        creditNote.getCreditNoteNumber(), lines);
            }
        }

        creditNote.setStatus(DocumentStatus.APPROVED);
        creditNoteRepository.save(creditNote);

        // bkz. sınıf yorumu (b) - GÖREV bölüm 3 "Cari Bakiye Entegrasyonu": SalesInvoiceService/
        // PurchaseInvoiceService'teki AYNI doğrudan `setBalance()` deseni (bkz. o servislerdeki
        // iptal/ters-kayıt yolları) - CariMovementService BİLİNÇLİ olarak KULLANILMADI (o servis
        // yalnızca MANUEL yevmiye fişleri için, bkz. JournalEntryController; otomatik postalanan
        // fatura/iade akışları HER ZAMAN carinin `balance` alanını DOĞRUDAN günceller).
        applyCariBalanceDelta(creditNote);

        // bkz. PROGRESS madde 143 FAZ 5 - kısmi iade, orijinal faturaya uygulanmış bir SEPET
        // kampanyasının eşiğinin altına düşürüyorsa: TESPİT + iz kaydı (PricingAuditLog). Otomatik
        // cari borçlandırma YAPILMAZ (gerçek para etkisi olan otomasyon, iş akışı netleşmeden
        // tetiklenmez - bkz. onaylı plan risk kararı #7).
        detectBasketCampaignThresholdBreach(creditNote, approvedByUserId);
        // bkz. PROGRESS madde 158 F7 (spec §3 S10) - BUY_X_GET_Y hediye satırı eşik-altı.
        detectGiftLineCampaignBreach(creditNote, approvedByUserId);

        PostingEventType eventType = creditNote.getDirection() == Direction.SALES
                ? PostingEventType.SALES_RETURN_APPROVED
                : PostingEventType.PURCHASE_RETURN_APPROVED;

        PostingContext context = PostingContext.builder()
                .companyId(creditNote.getCompanyId())
                .eventType(eventType)
                .sourceDocumentId(creditNote.getId())
                .netTotal(creditNote.getNetTotal())
                .vatTotal(creditNote.getVatTotal())
                .grandTotal(creditNote.getGrandTotal())
                .vatBreakdown(VatBreakdownFactory.from(breakdownLines))
                // bkz. sınıf yorumu (c) - yalnızca SALES_RETURN_APPROVED'ın posting_rule'ı
                // (id=3, V44) bu bazı kullanır; PURCHASE_RETURN_APPROVED (id=5) hiç referans
                // etmez, 0 gönderilmesi ZARARSIZDIR.
                .costTotal(costTotal)
                .entryDate(creditNote.getCreditNoteDate())
                // bkz. PROGRESS madde 205 - canlı bulgu: dövizli bir iadede bu ASLA set
                // edilmiyordu - JournalPostingService context.getCurrency()==null'ı "TRY"
                // sayıp netTotal/vatTotal/grandTotal'ı (iadenin KENDİ para biriminde) hiç
                // çevirmeden GL'e HAM tutarla postalıyordu.
                .currency(creditNote.getCurrency())
                .createdBy(approvedByUserId)
                // bkz. AUDIT_REPORT.md v5 - JournalPostingService'in 120/320 satırına parti
                // damgalaması için (Muavin Defter/Cari Ekstre filtresi).
                .partyType(creditNote.getPartyType())
                .partyId(creditNote.getPartyId())
                .description("Iade No: " + creditNote.getCreditNoteNumber())
                .build();
        journalPostingService.post(context);

        domainEventDispatcher.publish(DomainEvent.of(
                DomainEventType.RETURN_APPROVED,
                creditNote.getCompanyId(),
                Map.of(
                        "creditNoteId", creditNote.getId(),
                        "creditNoteNumber", creditNote.getCreditNoteNumber(),
                        "direction", creditNote.getDirection().name(),
                        "grandTotal", creditNote.getGrandTotal())));

        return creditNote;
    }

    /** bkz. PROGRESS madde 143 FAZ 5 - bir satış iadesi, orijinal faturaya uygulanmış bir SEPET
     * (BASKET) kampanyasının {@code minAmount} eşiğinin altına düşürüyorsa: yalnızca TESPİT eder,
     * {@link com.serp.domain.pricing.PricingAuditLog}'a bir kayıt düşer (Fiyat İz Kayıtları
     * ekranında görünür). Otomatik cari borçlandırma YAPILMAZ. Best-effort - hata yutulur. */
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.JournalEntryRepository journalEntryRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private AccountingPeriodLockService accountingPeriodLockService;
    @org.springframework.beans.factory.annotation.Autowired
    private FinanceJournalPostingService financeJournalPostingService;

    /** Onaylı iadeyi geri alır (ör. alıştan iade e-faturası reddedildi): stok hareketi, cari bakiye ve iade onay yevmiyesi
     * birebir tersine çevrilir, belge İPTAL olur. Lot/seri takipli ve kit ürünlerde otomatik geri alma yapılmaz (hata verir). */
    @Transactional
    public CreditNote cancelApproved(Long creditNoteId, Long userId, String reason) {
        CreditNote cn = creditNoteRepository.findById(creditNoteId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Iade belgesi bulunamadı: id=" + creditNoteId));
        if (cn.getStatus() != DocumentStatus.APPROVED) {
            throw new IllegalStateException("Sadece onaylı iade iptal edilebilir: id=" + creditNoteId);
        }
        boolean sales = cn.getDirection() == Direction.SALES;
        PostingEventType approvedEvent = sales ? PostingEventType.SALES_RETURN_APPROVED : PostingEventType.PURCHASE_RETURN_APPROVED;
        var original = journalEntryRepository.findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                cn.getCompanyId(), approvedEvent, cn.getId());
        original.ifPresent(o -> accountingPeriodLockService.assertNotLocked(o.getCompanyId(), o.getEntryDate()));

        var wmsWarehouse = wmsStagingGateService.findWarehouse(cn.getCompanyId(), cn.getWarehouseId());
        boolean deferredToWms = sales ? wmsStagingGateService.isInboundDeferred(wmsWarehouse) : wmsStagingGateService.isOutboundDeferred(wmsWarehouse);
        if (deferredToWms) {
            wmsStagingGateService.cancelLinkedWmsDrafts(cn.getCompanyId(), "CREDIT_NOTE", cn.getId());
        } else {
            for (CreditNoteItem item : cn.getItems()) {
                Product product = productRepository.findById(item.getProductId()).orElse(null);
                if (kitComponentService.isKit(product) || stockLotService.isTracked(product)) {
                    throw new BusinessRuleViolationException("Kit veya lot/seri takipli ürün içeren iade otomatik iptal edilemez; "
                            + "stok düzeltmesini elle yapın.");
                }
            }
            for (CreditNoteItem item : cn.getItems()) {
                if (sales) {
                    stockMovementService.recordOut(cn.getCompanyId(), item.getProductId(), cn.getWarehouseId(),
                            StockMovementType.IADE_CIKIS, cn.getId(), item.getQuantity(), item.getUnitPrice());
                    warehouseLocationService.adjustBalanceIfLocationRequired(cn.getCompanyId(), cn.getWarehouseId(), item.getProductId(), item.getQuantity().negate());
                } else {
                    stockMovementService.recordIn(cn.getCompanyId(), item.getProductId(), cn.getWarehouseId(),
                            StockMovementType.IADE_GIRIS, cn.getId(), item.getQuantity(), item.getUnitPrice());
                    warehouseLocationService.adjustBalanceIfLocationRequired(cn.getCompanyId(), cn.getWarehouseId(), item.getProductId(), item.getQuantity());
                }
            }
        }
        // cari bakiye: onaydaki düşüşün tersi
        BigDecimal tl = tlEquivalent(cn);
        if (sales) {
            customerRepository.findById(cn.getPartyId()).ifPresent(c -> {
                c.setBalance(nz(c.getBalance()).add(tl));
                customerRepository.save(c);
            });
        } else {
            supplierRepository.findById(cn.getPartyId()).ifPresent(sp -> {
                sp.setBalance(nz(sp.getBalance()).add(tl));
                supplierRepository.save(sp);
            });
        }
        original.ifPresent(o -> {
            var lines = o.getLines().stream()
                    .map(l -> l.getDebit() != null && l.getDebit().signum() > 0
                            ? new FinanceJournalPostingService.Line(l.getAccountCode(), false, l.getDebit(), l.getPartyType(), l.getPartyId())
                            : new FinanceJournalPostingService.Line(l.getAccountCode(), true, l.getCredit(), l.getPartyType(), l.getPartyId()))
                    .toList();
            var reversal = financeJournalPostingService.post(cn.getCompanyId(), java.time.LocalDate.now(), PostingEventType.RETURN_CANCELLED,
                    cn.getId(), "İade iptali: " + cn.getCreditNoteNumber() + (reason == null ? "" : " - " + reason), userId, lines);
            reversal.setReversalOfEntryId(o.getId());
            journalEntryRepository.save(reversal);
        });
        cn.setStatus(DocumentStatus.CANCELLED);
        return creditNoteRepository.save(cn);
    }

    private void detectBasketCampaignThresholdBreach(CreditNote creditNote, Long userId) {
        try {
            if (creditNote.getDirection() != Direction.SALES || creditNote.getOriginalInvoiceId() == null) {
                return;
            }
            var orig = invoiceRepository.findById(creditNote.getOriginalInvoiceId()).orElse(null);
            if (orig == null || orig.getBasketCampaignId() == null) {
                return;
            }
            var campaign = campaignRepository.findById(orig.getBasketCampaignId()).orElse(null);
            if (campaign == null) {
                return;
            }
            BigDecimal threshold = campaignConditionRepository.findByCampaignIdIn(java.util.List.of(campaign.getId()))
                    .stream()
                    .map(com.serp.domain.pricing.CampaignCondition::getMinAmount)
                    .filter(java.util.Objects::nonNull)
                    .min(java.util.Comparator.naturalOrder())
                    .orElse(null);
            if (threshold == null) {
                return;
            }
            // orijinal faturanın toplam iade edilmiş net'i (bu iade dahil - approve'da APPROVED'a çekilip kaydedildi).
            BigDecimal returnedNet = creditNoteRepository
                    .findByCompanyIdAndOriginalInvoiceIdAndIsDeletedFalse(creditNote.getCompanyId(), orig.getId())
                    .stream()
                    .filter(cn -> cn.getStatus() == DocumentStatus.APPROVED)
                    .map(cn -> cn.getNetTotal() == null ? BigDecimal.ZERO : cn.getNetTotal())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal origNet = orig.getNetTotal() == null ? BigDecimal.ZERO : orig.getNetTotal();
            BigDecimal remaining = origNet.subtract(returnedNet);
            if (remaining.compareTo(threshold) >= 0) {
                return;
            }
            var log = new com.serp.domain.pricing.PricingAuditLog();
            log.setCompanyId(creditNote.getCompanyId());
            log.setDocumentType("CREDIT_NOTE");
            log.setDocumentId(creditNote.getId());
            log.setUserId(userId);
            log.setOriginalPrice(origNet);
            log.setOverriddenPrice(remaining);
            log.setReason("Kısmi iade (" + creditNote.getCreditNoteNumber() + "), "
                    + orig.getInvoiceNumber() + " faturasına uygulanmış '" + campaign.getCode()
                    + "' sepet kampanyasının " + threshold.toPlainString() + " TL eşiğinin altına düşürüyor"
                    + " (kalan net matrah: " + remaining.toPlainString() + " TL). Kampanya indirimi ("
                    + orig.getBasketCampaignDiscountAmount() + " TL) gözden geçirilmeli - fark cariye"
                    + " borç yazılması gerekebilir (otomatik yapılmadı).");
            log.setCreatedAt(java.time.LocalDateTime.now());
            pricingAuditLogRepository.save(log);
        } catch (RuntimeException e) {
            // best-effort - iade akışını bloklamaz.
        }
    }

    /**
     * bkz. PROGRESS madde 158 F7 (spec §3 S10) - kısmi bir satış iadesi, orijinal faturaya
     * eklenmiş bir BUY_X_GET_Y ("N adet al, 1 hediye") kampanyasının ALIM EŞİĞİNİN altına
     * düşürüyorsa: hediye ürünün güncel satış değeri hesaplanır ve
     * <ul>
     *   <li>her zaman {@link com.serp.domain.pricing.PricingAuditLog}'a bir uyarı düşer;</li>
     *   <li>{@code CAMPAIGN_RETURN_GIFT_CLAWBACK = true} ise ek olarak bu tutar cariye borç
     *       yazılır (hediye ücretlendirilir).</li>
     * </ul>
     * Best-effort - iade akışını bloklamaz.
     */
    private void detectGiftLineCampaignBreach(CreditNote creditNote, Long userId) {
        try {
            if (creditNote.getDirection() != Direction.SALES || creditNote.getOriginalInvoiceId() == null) {
                return;
            }
            var orig = invoiceRepository.findById(creditNote.getOriginalInvoiceId()).orElse(null);
            if (orig == null || orig.getItems() == null || orig.getItems().isEmpty()) {
                return;
            }
            List<InvoiceItem> giftLines = orig.getItems().stream()
                    .filter(i -> Boolean.TRUE.equals(i.getIsPromotionalGift()) && i.getAppliedCampaignId() != null)
                    .toList();
            if (giftLines.isEmpty()) {
                return;
            }
            boolean autoCharge = systemParameterService.getBoolean(
                    creditNote.getCompanyId(), "CAMPAIGN_RETURN_GIFT_CLAWBACK", false);

            for (InvoiceItem gift : giftLines) {
                var campaign = campaignRepository.findById(gift.getAppliedCampaignId()).orElse(null);
                if (campaign == null) {
                    continue;
                }
                // Kampanyanın "alım" koşulu: minQuantity dolu bir koşul (varsa hedef ürün + eşik).
                var buyCond = campaignConditionRepository.findByCampaignIdIn(List.of(campaign.getId())).stream()
                        .filter(c -> c.getMinQuantity() != null && c.getMinQuantity().signum() > 0)
                        .findFirst().orElse(null);
                if (buyCond == null) {
                    continue;
                }
                BigDecimal buyThreshold = buyCond.getMinQuantity();
                Long buyProductId = buyCond.getTargetProductId();

                // Orijinal faturadaki alım miktarı (hediye satırları hariç; hedef ürün varsa ona göre).
                BigDecimal origBuyQty = orig.getItems().stream()
                        .filter(i -> !Boolean.TRUE.equals(i.getIsPromotionalGift()))
                        .filter(i -> buyProductId == null || buyProductId.equals(i.getProductId()))
                        .map(i -> nz(i.getQuantity()))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                // Bu invoice'a kesilmiş TÜM onaylı iadelerdeki (bu iade dahil) alım miktarı.
                BigDecimal returnedBuyQty = creditNoteRepository
                        .findByCompanyIdAndOriginalInvoiceIdAndIsDeletedFalse(creditNote.getCompanyId(), orig.getId())
                        .stream()
                        .filter(cn -> cn.getStatus() == DocumentStatus.APPROVED)
                        .flatMap(cn -> cn.getItems().stream())
                        .filter(ci -> buyProductId == null || buyProductId.equals(ci.getProductId()))
                        .map(ci -> nz(ci.getQuantity()))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

                BigDecimal remainingBuyQty = origBuyQty.subtract(returnedBuyQty);
                if (remainingBuyQty.compareTo(buyThreshold) >= 0) {
                    continue; // hâlâ eşik üstünde
                }

                // Hediye ürünün GÜNCEL satış değeri (hediye satırının birim fiyatı 0'dır).
                BigDecimal giftQty = nz(gift.getQuantity()).signum() > 0 ? nz(gift.getQuantity()) : BigDecimal.ONE;
                BigDecimal giftUnitValue = productRepository.findById(gift.getProductId())
                        .map(Product::getSalesPrice).map(ReturnService::nz).orElse(BigDecimal.ZERO);
                BigDecimal clawback = giftUnitValue.multiply(giftQty);
                if (clawback.signum() <= 0) {
                    continue;
                }

                var log = new com.serp.domain.pricing.PricingAuditLog();
                log.setCompanyId(creditNote.getCompanyId());
                log.setDocumentType("CREDIT_NOTE");
                log.setDocumentId(creditNote.getId());
                log.setUserId(userId);
                log.setOriginalPrice(BigDecimal.ZERO);
                log.setOverriddenPrice(clawback);
                log.setReason("Kısmi iade (" + creditNote.getCreditNoteNumber() + "), " + orig.getInvoiceNumber()
                        + " faturasındaki '" + campaign.getCode() + "' hediye kampanyasının alım eşiğinin ("
                        + buyThreshold.toPlainString() + " adet) altına düşürüyor (kalan alım: "
                        + remainingBuyQty.toPlainString() + " adet). Hediye ürün güncel değeri: "
                        + clawback.toPlainString() + " TL"
                        + (autoCharge ? " - CARİYE OTOMATİK BORÇ YAZILDI." : " - gözden geçirilmeli (otomatik yapılmadı)."));
                log.setCreatedAt(java.time.LocalDateTime.now());
                pricingAuditLogRepository.save(log);

                if (autoCharge && creditNote.getPartyId() != null) {
                    Customer customer = customerRepository.findById(creditNote.getPartyId()).orElse(null);
                    if (customer != null) {
                        // hediye ücretlendirmesi = cariye BORÇ (bakiyeyi artırır - iadenin AKSİ yönünde).
                        customer.setBalance(nz(customer.getBalance()).add(clawback));
                        customerRepository.save(customer);
                    }
                }
            }
        } catch (RuntimeException e) {
            // best-effort - iade akışını bloklamaz.
        }
    }

    /** bkz. GÖREV bölüm 2 - `source_invoice_id` varsa orijinal satış faturasındaki maliyet
     * bedeli (satır-bazlı {@code unit_cost} snapshot'ı, V44) kullanılır; snapshot NULL ise
     * (migration'dan önceki eski satırlar) VEYA sıfırdan (orijinal faturasız) bir iade
     * kesiliyorsa, ürünün GÜNCEL `purchasePrice`sine (bu ERP'nin "Stok Ağırlıklı Ortalama
     * Maliyeti"ne en yakın gerçek karşılığı, bkz. V44 migration yorumu) geri düşülür. */
    private BigDecimal resolveSalesReturnUnitCost(Long productId, Map<Long, BigDecimal> originalUnitCostByProduct) {
        BigDecimal fromOriginalInvoice = originalUnitCostByProduct.get(productId);
        if (fromOriginalInvoice != null) {
            return fromOriginalInvoice;
        }
        return productRepository.findById(productId).map(Product::getPurchasePrice).orElse(BigDecimal.ZERO);
    }

    private Map<Long, BigDecimal> originalSalesUnitCostByProduct(Long originalInvoiceId) {
        if (originalInvoiceId == null) {
            return Map.of();
        }
        return invoiceRepository
                .findById(originalInvoiceId)
                .map(inv -> inv.getItems().stream()
                        .filter(it -> it.getUnitCost() != null)
                        .collect(java.util.stream.Collectors.toMap(
                                InvoiceItem::getProductId, InvoiceItem::getUnitCost, (a, b) -> a)))
                .orElse(Map.of());
    }

    /** bkz. sınıf yorumu (b). Yön kuralı GÖREV bölüm 3 ile BİREBİR: Satış İadesi müşterinin
     * bize olan borcunu AZALTIR (customer.balance -= grandTotal - SalesInvoiceService'in
     * iptal/ters-kayıt yolundaki AYNI yön); Satın Alma İadesi tedarikçiye olan borcumuzu
     * AZALTIR (supplier.balance -= grandTotal - PurchaseInvoiceService'teki AYNI yön). */
    private void applyCariBalanceDelta(CreditNote creditNote) {
        if (creditNote.getDirection() == Direction.SALES) {
            if (creditNote.getPartyId() == null) {
                return;
            }
            Customer customer = customerRepository.findById(creditNote.getPartyId()).orElse(null);
            if (customer != null) {
                customer.setBalance(nz(customer.getBalance()).subtract(tlEquivalent(creditNote)));
                customerRepository.save(customer);
            }
        } else {
            Supplier supplier = supplierRepository.findById(creditNote.getPartyId()).orElse(null);
            if (supplier != null) {
                supplier.setBalance(nz(supplier.getBalance()).subtract(tlEquivalent(creditNote)));
                supplierRepository.save(supplier);
            }
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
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
