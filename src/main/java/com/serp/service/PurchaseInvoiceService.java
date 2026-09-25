package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.common.PartyAddress;
import com.serp.domain.company.Company;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.engine.PostingContext;
import com.serp.repository.CompanyRepository;
import com.serp.repository.PartyAddressRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.einvoice.UblXmlBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Satin alma faturasi onay akisi (bkz. serp-spec.md SS2.3, SS2.9 ve SS15
 * madde 3) ve Gelen e-Fatura GİB simülasyon durum makinesi (bkz. GÖREV
 * bölüm 7, madde 46).
 *
 * <p>bkz. GÖREV bölüm 7.B.3 (madde 46) - Satış tarafından (bkz.
 * {@link SalesInvoiceService}) KASITLI OLARAK FARKLI bir zamanlama: PRD
 * Gelen e-Fatura için stok artışını da "otomatik ürün giriş irsaliyesi
 * oluşturularak" AÇIKÇA "Onaylandı olduğu AN"a bağlıyor (satış tarafı için
 * PRD stok zamanlamasını değiştirmiyor, yalnızca Yevmiye zamanlamasını
 * değiştiriyor). Bu nedenle burada hem stok artışı HEM Yevmiye Fişi
 * {@link #confirmEfatura}'ya (GİB onay simülasyonu) ertelenir; {@link #approve}
 * ("Onayla &amp; GİB'e Gönder") yalnızca tedarikçi cari bakiyesini (satın alma
 * borcu - fiziksel teslimattan BAĞIMSIZ bir muhasebe kavramı) günceller ve
 * efaturaStatus'u PENDING'e taşır. "Hedef Depo" seçimi (PRD'nin GİB
 * listesinde "kullanıcının satırda seçeceği" ifadesi) {@link #confirmEfatura}
 * çağrısında parametre olarak alınır; fatura henüz bir depoya bağlı değilse
 * zorunludur. Kapsam kararı: ayrı, gerçek bir "otomatik irsaliye" DOKÜMANI
 * (DeliveryNote kaydı) OLUŞTURULMAZ - mevcut {@code StockMovementService}
 * çağrısı zaten aynı işlevi (deponun stoğunun artması, denetlenebilir bir
 * stock_movements satırı) görür; ayrı bir DeliveryNote+onay-kademesi
 * fabrikasyonu (mevcut irsaliye mimarisiyle çakışan, gereksiz karmaşıklık ve
 * regresyon riski taşıyan) bilinçli olarak yapılmadı (bkz. PROGRESS.md madde
 * 46.G).
 */
@Service
public class PurchaseInvoiceService {
    @org.springframework.beans.factory.annotation.Autowired
    private AccountingPeriodLockService accountingPeriodLockService;


    @org.springframework.beans.factory.annotation.Autowired
    private UnitService unitService;

    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final SystemParameterService systemParameterService;
    private final ProductRepository productRepository;
    private final SupplierRepository supplierRepository;

    private final com.serp.repository.JournalEntryRepository journalEntryRepository;
    private final InvoicePaymentStatusService invoicePaymentStatusService;
    private final ExchangeRateService exchangeRateService;
    private final com.serp.repository.DeliveryNoteRepository deliveryNoteRepository;
    private final CompanyRepository companyRepository;
    private final PartyAddressRepository partyAddressRepository;
    private final UblXmlBuilder ublXmlBuilder;
    private final EInvoiceIntegratorClient eInvoiceIntegratorClient;
    private final com.serp.service.edocument.EDocumentDetailService eDocumentDetailService;
    /** bkz. PROGRESS madde 116 - alış faturası onayı/iptali bir Satın Alma Siparişine bağlıysa
     * received/invoiced_quantity (+ doğrudan fatura ise qty_on_way) etkisi. */
    private final OrderFulfillmentService orderFulfillmentService;
    private final StockLotService stockLotService;
    private final DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService;
    // bkz. WmsStagingGateService sınıf yorumu - "Mal Kabul Zemini" checkbox'ı açıkken doğrudan
    // (İrsaliyesiz) fatura da stok artışını KENDİSİ üretmez, WMS Kabul taslağına yönlendirir.
    private final com.serp.service.wms.WmsStagingGateService wmsStagingGateService;
    private final WarehouseLocationService warehouseLocationService;
    private final com.serp.repository.ConsignmentBalanceRepository consignmentBalanceRepository;
    private final ConsignmentMemoService consignmentMemoService;
    private final StockCostService stockCostService;

    public PurchaseInvoiceService(
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            SystemParameterService systemParameterService,
            ProductRepository productRepository,
            SupplierRepository supplierRepository,
            com.serp.repository.JournalEntryRepository journalEntryRepository,
            InvoicePaymentStatusService invoicePaymentStatusService,
            ExchangeRateService exchangeRateService,
            com.serp.repository.DeliveryNoteRepository deliveryNoteRepository,
            CompanyRepository companyRepository,
            PartyAddressRepository partyAddressRepository,
            UblXmlBuilder ublXmlBuilder,
            EInvoiceIntegratorClient eInvoiceIntegratorClient,
            OrderFulfillmentService orderFulfillmentService,
            StockLotService stockLotService,
            com.serp.service.edocument.EDocumentDetailService eDocumentDetailService,
            DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService,
            com.serp.service.wms.WmsStagingGateService wmsStagingGateService,
            WarehouseLocationService warehouseLocationService,
            com.serp.repository.ConsignmentBalanceRepository consignmentBalanceRepository,
            ConsignmentMemoService consignmentMemoService, StockCostService stockCostService) {
        this.consignmentMemoService = consignmentMemoService;
        this.stockCostService = stockCostService;
        this.wmsStagingGateService = wmsStagingGateService;
        this.warehouseLocationService = warehouseLocationService;
        this.consignmentBalanceRepository = consignmentBalanceRepository;
        this.deliveryNoteInvoiceLinkService = deliveryNoteInvoiceLinkService;
        this.eDocumentDetailService = eDocumentDetailService;
        this.stockLotService = stockLotService;
        this.orderFulfillmentService = orderFulfillmentService;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.systemParameterService = systemParameterService;
        this.productRepository = productRepository;
        this.supplierRepository = supplierRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.invoicePaymentStatusService = invoicePaymentStatusService;
        this.exchangeRateService = exchangeRateService;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.companyRepository = companyRepository;
        this.partyAddressRepository = partyAddressRepository;
        this.ublXmlBuilder = ublXmlBuilder;
        this.eInvoiceIntegratorClient = eInvoiceIntegratorClient;
    }

    /** bkz. AUDIT_REPORT.md bulgu 1.1 - SalesInvoiceService#tlEquivalent ile AYNI mantık. */
    private BigDecimal tlEquivalent(PurchaseInvoice invoice) {
        if (invoice.getCurrency() == null || "TRY".equalsIgnoreCase(invoice.getCurrency())) {
            return invoice.getGrandTotal();
        }
        BigDecimal rate = exchangeRateService.buyingRateInTry(invoice.getCompanyId(), invoice.getCurrency(), invoice.getInvoiceDate());
        return invoice.getGrandTotal().multiply(rate).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** bkz. PROGRESS madde 171 - canlı bulgu: {@code item.getUnitPrice()} faturanın KENDİ para
     * biriminde tutulur (bkz. {@code PurchaseInvoiceItem} sınıf yorumu - "hedef para birimine
     * ÇEVRİLMİŞ tutar", yani faturanın kendi para birimi); ama {@code
     * stockMovementService.recordIn/recordOut} ve {@code product.purchasePrice} HER ZAMAN TRY
     * varsayar ({@code Product.movingAvgCost} ile aynı ölçekte karşılaştırılabilir olmak zorunda -
     * {@link #tlEquivalent} yalnızca fatura TOPLAMI için bu dönüşümü uyguluyordu, kalem-bazlı
     * maliyet hiç görmüyordu). Dövizli bir faturada bu, {@code movingAvgCost}'u kalıcı olarak
     * yanlış (döviz tutarı kadar küçük) bir değere sabitliyordu. */
    private BigDecimal lineUnitCostInTry(PurchaseInvoice invoice, PurchaseInvoiceItem item) {
        BigDecimal unitPrice = item.getUnitPrice() == null ? BigDecimal.ZERO : item.getUnitPrice();
        if (invoice.getCurrency() == null || "TRY".equalsIgnoreCase(invoice.getCurrency())) {
            return unitPrice;
        }
        BigDecimal rate = exchangeRateService.buyingRateInTry(invoice.getCompanyId(), invoice.getCurrency(), invoice.getInvoiceDate());
        return unitPrice.multiply(rate).setScale(4, java.math.RoundingMode.HALF_UP);
    }

    /** bkz. AUDIT_REPORT.md bulgu 1.2 - SalesInvoiceService#reverseBusinessEffects'teki AYNI
     * düzeltme: irsaliyeden gelen bir satın alma faturası reddedilince/iptal edilince, bağlı
     * irsaliye(ler) `INVOICED`den `OPEN`e döndürülür ki aynı sevkiyat DOĞRU bir faturayla
     * yeniden faturalandırılabilsin (stoka TEKRAR dokunulmaz - mal zaten fiziksel olarak kabul
     * edilmişti, bu hâlâ geçerlidir). */
    private void reactivateLinkedDeliveryNotes(Long purchaseInvoiceId) {
        // bkz. PROGRESS madde 162 FAZ 1 - artık DeliveryNoteInvoiceLinkService'in paylaşılan
        // (SalesInvoiceService#reverseBusinessEffects ile AYNI) tek kopyası çağrılır.
        purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(purchaseInvoiceId)
                .forEach(link -> deliveryNoteInvoiceLinkService.reopenDeliveryNoteIfInvoiced(link.getId().getDeliveryNoteId()));
    }

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 4 "Strict Binding" - GERÇEK bir
     * eksik bulundu: `PURCH_INV_DUPLICATE_DOC_NO_ACTION` (WARN/BLOCK) V6 migration'indan
     * beri `system_parameters`de var ve `is_active_logic=true` idi, ama backend'in hicbir
     * yerinde okunmuyordu. Simdi PurchaseInvoiceController#create'e baglandi: ayni tedarikciden,
     * ayni fatura numarasiyla (invoiceNumber = "belge numarasi") daha once girilmis, silinmemis
     * baska bir fatura varsa BLOCK ise engellenir. WARN icin (SalesRuleValidationService#
     * validateRiskLimit'teki WARN_AND_ALLOW ile AYNI desen) Faz 1'de ayri bir uyari kanali
     * olmadigindan islem engellenmeden devam eder. */
    /** bkz. PROGRESS madde 162 FAZ 8 - eskiden WARN modu FİİLEN HİÇBİR ŞEY yapmıyordu (ayrı bir
     * uyarı kanalı yoktu, sessizce izin veriyordu) - artık `docs/ui-patterns.md` SS2'deki AYNI
     * `needsConfirmation`+{@code force=true} deseni (Müşteri/Tedarikçi/Ürün silme akışlarıyla
     * AYNI mekanizma, bkz. `DeletePolicyService`) burada da uygulanıyor: WARN + force=false →
     * 409 (kullanıcı onaylarsa `force=true` ile tekrar gönderir); BLOCK her zaman engeller. */
    public void validateDuplicateDocumentNumber(Long companyId, Long supplierId, String invoiceNumber, boolean force) {
        if (supplierId == null || invoiceNumber == null || invoiceNumber.isBlank()) {
            return;
        }
        boolean duplicate = purchaseInvoiceRepository
                .existsByCompanyIdAndSupplierIdAndInvoiceNumberAndIsDeletedFalse(companyId, supplierId, invoiceNumber);
        if (!duplicate) {
            return;
        }
        String action = systemParameterService.getString(companyId, "PURCH_INV_DUPLICATE_DOC_NO_ACTION", "WARN");
        String message = "Bu tedarikçiden '" + invoiceNumber + "' belge numarali fatura daha once girilmis.";
        if ("BLOCK".equals(action)) {
            throw new BusinessRuleViolationException(message);
        }
        if (!force) {
            throw new NeedsConfirmationException(message + " Yine de kaydetmek istiyor musunuz?");
        }
    }

    /** "Onayla &amp; GİB'e Gönder" (bkz. GÖREV bölüm 7.B.1) - yalnızca tedarikçi cari bakiyesi
     * (satın alma borcu) burada işlenir; stok artışı VE Yevmiye Fişi {@link #confirmEfatura}'ya
     * ertelenir (bkz. sınıf yorumu - satış tarafından KASITLI OLARAK farklı). */
    @Transactional
    public PurchaseInvoice approve(Long purchaseInvoiceId, Long approvedByUserId) {
        return approve(purchaseInvoiceId, approvedByUserId, null);
    }

    @Transactional
    public PurchaseInvoice approve(Long purchaseInvoiceId, Long approvedByUserId, Long targetWarehouseId) {
        PurchaseInvoice invoice = purchaseInvoiceRepository
                .findById(purchaseInvoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Satin alma faturasi bulunamadı: id=" + purchaseInvoiceId));
        if (com.serp.service.einvoice.UblXmlBuilder.isReturnType(invoice.getInvoiceType())) {
            throw new BusinessRuleViolationException("İade işlemleri İadeler ekranından yapılır (stok/cari/GİB iade faturası orada işlenir); İADE tipli fatura onaylanamaz.");
        }
        // bkz. GÖREV bölüm 11 (madde 63) - AYNI DRAFT/PENDING_APPROVAL kabulü (bkz.
        // SalesInvoiceService#approve AYNI yorum).
        if (invoice.getStatus() != DocumentStatus.DRAFT && invoice.getStatus() != DocumentStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Sadece Taslak veya Onay Bekliyor durumundaki fatura onaylanabilir: id=" + purchaseInvoiceId);
        }

        if (approvedByUserId != null && approvedByUserId.equals(invoice.getCreatedBy())
                && systemParameterService.getBoolean(invoice.getCompanyId(), "PURCH_INV_APPROVER_MUST_DIFFER", false)) {
            throw new BusinessRuleViolationException("Görev ayrılığı: faturayı oluşturan kullanıcı aynı faturayı onaylayamaz.");
        }
        accountingPeriodLockService.assertDocumentDate(invoice.getCompanyId(), invoice.getInvoiceDate());
        if (invoice.getEfaturaStatus() == EfaturaStatus.REJECTED) {
            throw new BusinessRuleViolationException("Reddedilen fatura onaylanamaz.");
        }
        invoice.setStatus(DocumentStatus.APPROVED);
        // bkz. GÖREV bölüm 11 (madde 63) - "Onayla"/"GİB'e Gönder" ayrımı (bkz.
        // SalesInvoiceService#approve AYNI yorum) - efaturaStatus burada ARTIK DEĞİŞTİRİLMEZ.
        purchaseInvoiceRepository.save(invoice);

        // bkz. test.md OBS-C - tedarikçi cari bakiyesi (Supplier.balance alt-defteri) ARTIK
        // burada DEĞİL, {@link #confirmEfatura}'da (320 GL yevmiyesiyle AYNI anda) işlenir.
        // Eskiden onayda artırılıyordu ama 320 GL yalnızca CONFIRM'de yazıldığından
        // APPROVED→CONFIRMED penceresinde cari alt-defter ≠ 320 GL tutarsızlığı oluşuyordu.
        // Stok artışı da (bkz. sınıf yorumu) zaten confirmEfatura'da → üçü de tek noktada.

        // bkz. GÖREV bölüm 3.B (V48) - bkz. SalesInvoiceService#approve AYNI yorum. Alış
        // faturalarında CASH kısayolu yok (PurchaseInvoice'ta paymentType hiç yok) - TÜM alış
        // faturaları AÇIK başlar, yalnızca bir Tahsilat/Ödeme kaydı eşleştiğinde kapanır.
        invoicePaymentStatusService.recomputeForSupplier(invoice.getCompanyId(), invoice.getSupplierId());

        // bkz. PROGRESS madde 116 bölüm 18 - bağlı Satın Alma Siparişi varsa invoiced_quantity
        // (irsaliyesiz doğrudan sipariş→fatura ise received_quantity + qty_on_way de) güncellenir.
        boolean fromOrderDeliveryNote =
                !purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(invoice.getId()).isEmpty();
        orderFulfillmentService.onPurchaseInvoiceApproved(invoice, fromOrderDeliveryNote,
                isInboundStockDeferredToWms(invoice, fromOrderDeliveryNote));

        postAccounting(invoice, approvedByUserId, targetWarehouseId);
        sendBuyerResponse(invoice, true, "Alıcı tarafından kabul edildi");
        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    /** Gelen (alış) fatura tedarikçiden GİB üzerinden gelir; kullanıcı onayıyla muhasebeleşir: stok
     * girişi (depo kuralına göre), 320 yevmiyesi ve tedarikçi bakiyesi burada, GİB durumundan
     * bağımsız işlenir. */
    private void postAccounting(PurchaseInvoice invoice, Long confirmedByUserId, Long targetWarehouseId) {
        Long purchaseInvoiceId = invoice.getId();
        if (invoice.getWarehouseId() == null) {
            if (targetWarehouseId == null) {
                throw new BusinessRuleViolationException(
                        "Bu fatura henüz bir depoya bağlı değil - onay için Depo seçilmelidir.");
            }
            invoice.setWarehouseId(targetWarehouseId);
        }

        boolean fromDeliveryNote =
                !purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(purchaseInvoiceId).isEmpty();
        boolean autoStockEntry = systemParameterService.getBoolean(invoice.getCompanyId(), "PURCH_INV_AUTO_STOCK_ENTRY", true);
        boolean updateBuyPrice =
                systemParameterService.getBoolean(invoice.getCompanyId(), "PURCH_INV_UPDATE_PRODUCT_BUY_PRICE", false);
        // bkz. WmsStagingGateService sınıf yorumu - depoda "Girişte Mal Kabul Zemini Var mı?"
        // işaretliyse, İrsaliyesiz (doğrudan) bir fatura bile stoğu KENDİSİ artıramaz; bu daha
        // önce checkbox'ı tamamen etkisiz bırakan BUG idi (çift depo testi, bkz. sohbet geçmişi).
        var warehouse = wmsStagingGateService.findWarehouse(invoice.getCompanyId(), invoice.getWarehouseId());
        boolean deferredToWms = wmsStagingGateService.invoiceDeferred(warehouse, true, fromDeliveryNote);

        if (!fromDeliveryNote && autoStockEntry && !deferredToWms && !wmsStagingGateService.invoiceSkipsStock(warehouse, true)) {
            for (PurchaseInvoiceItem item : invoice.getItems()) {
                // bkz. PROGRESS madde 194 - canlı bulgu (bug-hunting fork'u, 23. tur): "Konsinye
                // Al" - bu kalem, tedarikçide daha önce CONSIGNMENT/IN Stok Fişi ile fiilen depoya
                // ALINMIŞ malın mülkiyet devrini temsil eder - depo stoğu zaten ORADAYDI
                // (StockVoucherService#applyIn); burada TEKRAR recordIn edilirse hayalet fazla
                // stok oluşur (madde 173'ün OUT yönünde düzelttiği "stok ikinci kez düşüyor"
                // hatasının simetriği). SalesInvoiceService#settleConsignmentItem ile AYNI mimari.
                if (Boolean.TRUE.equals(item.getIsConsignmentSettlement())) {
                    settleConsignmentItem(invoice, item);
                    continue;
                }
                stockMovementService.recordIn(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_GIRIS,
                        invoice.getId(),
                        baseUnitQuantity(item),
                        lineUnitCostInTry(invoice, item));
                // bkz. PROGRESS madde 171 - canlı bulgu: lokasyon takipli ama staging KAPALI bir
                // depoda bu çağrı eskiden hiç yapılmıyordu - stock_by_location hiç güncellenmiyordu.
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        invoice.getCompanyId(), invoice.getWarehouseId(), item.getProductId(), baseUnitQuantity(item));
                // bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - lot/seri/SKT takipli üründe
                // mal kabulde parti kaydı (lot/seri/SKT zorunlu kontrolü servis içinde).
                Product prod = productRepository.findById(item.getProductId()).orElse(null);
                if (stockLotService.isTracked(prod)) {
                    stockLotService.receive(invoice.getCompanyId(), prod, invoice.getWarehouseId(),
                            baseUnitQuantity(item), item.getLotNo(), item.getSerialNo(),
                            item.getProductionDate(), item.getExpiryDate(), item.getSupplierBatchRef());
                }
            }
        } else if (deferredToWms) {
            // bkz. PROGRESS madde 168 - Satın Alma Faturası kaleminde zaten biliniyorsa (tedarikçi
            // e-Faturasında/manuel girişte belirtilmişse) lot/seri/SKT Mal Kabul taslağına taşınır.
            var lines = invoice.getItems().stream()
                    .map(it -> new com.serp.service.wms.WmsStagingGateService.InvoiceStagingLine(
                            it.getProductId(), baseUnitQuantity(it), it.getLotNo(), it.getSerialNo(),
                            it.getProductionDate(), it.getExpiryDate(), it.getSupplierBatchRef(), it.getSourceOrderItemId()))
                    .toList();
            wmsStagingGateService.ensureInboundDraftForInvoice(invoice.getCompanyId(), confirmedByUserId, warehouse,
                    DocumentChainService.PURCHASE_INVOICE, invoice.getId(),
                    com.serp.domain.common.PartyType.SUPPLIER, invoice.getSupplierId(),
                    invoice.getInvoiceNumber(), lines);
        }
        postConsignmentMemo(invoice, confirmedByUserId, false);
        // bkz. AUDIT_REPORT.md bulgu 1.4 - "Alış İrsaliyesi → Alış Faturası Akışında Maliyet
        // Güncellemesi HİÇBİR ZAMAN Çalışmıyor": eskiden bu döngü `!fromDeliveryNote &&
        // autoStockEntry`nin İÇİNDEYDİ - stok hareketinin TEKRARINI önleme kararıyla YANLIŞLIKLA
        // AYNI koşula bağlanmıştı. Maliyet güncellemesi artık BAĞIMSIZ: fatura irsaliyeden
        // gelse de gelmese de, parametre açıksa GÜNCEL fatura fiyatı ürün kartına yazılır.
        if (updateBuyPrice) {
            for (PurchaseInvoiceItem item : invoice.getItems()) {
                updateProductBuyPrice(invoice, item);
            }
        }

        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.PURCHASE_INVOICE_APPROVED)
                .sourceDocumentId(invoice.getId())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grandTotal(invoice.getGrandTotal())
                .withholdingVatTotal(invoice.getWithholdingTaxTotal())
                .vatBreakdown(vatBreakdownOf(invoice))
                .productAccountBreakdown(productAccountBreakdownOf(invoice))
                // bkz. AUDIT_REPORT.md bulgu 1.1 - JournalPostingService bu alan TRY dışıysa
                // tutarları otomatik TL karşılığına çevirir.
                .currency(invoice.getCurrency())
                // bkz. AUDIT_REPORT.md v5 - JournalPostingService'in 320 satırına parti
                // damgalaması için (Muavin Defter/Cari Ekstre filtresi).
                .partyType(com.serp.domain.common.PartyType.SUPPLIER)
                .partyId(invoice.getSupplierId())
                .entryDate(invoice.getInvoiceDate())
                .createdBy(confirmedByUserId)
                // bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 2 - "İşlem Türü
                // Başlık Standartları": Belge No zaten "Belge No / Kaynak" sütununda gösterildiği
                // için açıklamada TEKRAR edilmez; yalnızca standart işlem türü etiketi yazılır.
                .description("Alış Faturası")
                .build();
        // bkz. PROGRESS madde 130 (test.md BUG-C-006) - onay artık kuralsız geçemez
        // (SalesInvoiceService#confirmEfatura ile simetrik): @Transactional rollback → 409.
        if (journalPostingService.postOrWarn(context).isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Alış Faturası onaylanamadı: bu fatura için yevmiye kaydı oluşturulamadı"
                            + " (tanımlı bir kayıt şablonu yok). Sistem yöneticinizle görüşün.");
        }

        // bkz. test.md OBS-C - tedarikçi cari bakiyesi (Supplier.balance alt-defteri) burada,
        // 320 GL yevmiyesi ve stok artışıyla AYNI anda işlenir (eskiden #approve'da artıyordu →
        // APPROVED→CONFIRMED penceresinde alt-defter ≠ 320 GL). İptal simetrisi: yalnızca
        // {@link #cancelApproved} (CONFIRMED fatura) bakiyeyi geri düşer; #rejectEfatura /
        // #cancelBeforeGibSend artık düşmez (CONFIRM'e ulaşmadan bakiye hiç eklenmemiştir).
        if (invoice.getSupplierId() != null) {
            Supplier supplier = supplierRepository.findById(invoice.getSupplierId()).orElse(null);
            if (supplier != null) {
                // bkz. AUDIT_REPORT.md bulgu 1.1 - TL karşılığı kullanılır (bkz. tlEquivalent).
                supplier.setBalance(nz(supplier.getBalance()).add(tlEquivalent(invoice)));
                supplierRepository.save(supplier);
            }
        }
        invoicePaymentStatusService.recomputeForSupplier(invoice.getCompanyId(), invoice.getSupplierId());

        invoice.setEfaturaStatus(EfaturaStatus.CONFIRMED);
        purchaseInvoiceRepository.save(invoice);
    }

    /** Entegratörden gelen ticari faturada alıcı yanıtını iletir. Entegratör tanımlı değilse yalnızca yerel işlem yapılır;
     * Red yanıtı iletilemezse işlem durdurulur (tedarikçi bilgilendirilmeden fatura reddedilmiş sayılmamalı). */
    private void sendBuyerResponse(PurchaseInvoice invoice, boolean approved, String reason) {
        if (invoice.getEfaturaUuid() == null || !isCommercialProfile(invoice.getInvoiceProfile())) {
            return;
        }
        var result = eInvoiceIntegratorClient.respondToInvoice(invoice.getCompanyId(), invoice.getEfaturaUuid(), approved, reason);
        if (result == null || result.success() || EInvoiceIntegratorClient.NOT_CONFIGURED_MSG.equals(result.errorMessage())) {
            return;
        }
        if (!approved) {
            throw new BusinessRuleViolationException("Uyumsoft'a red yanıtı iletilemedi: " + result.errorMessage());
        }
        invoice.setNotes((invoice.getNotes() == null ? "" : invoice.getNotes() + " | ") + "Uyumsoft'a kabul yanıtı iletilemedi: " + result.errorMessage());
    }

    private static boolean isCommercialProfile(String profile) {
        return profile != null && profile.replace("İ", "I").toUpperCase(java.util.Locale.ROOT).contains("TICARI");
    }

    /** Ticari fatura (TICARIFATURA) için alıcı Red uygulama yanıtı: yalnızca muhasebeleşmeden önce
     * (Taslak/Onay Bekliyor) verilebilir; stok/yevmiye/bakiye hiç işlenmemiştir. Temel faturada
     * yanıt yoktur, reddedilemez (GİB e-Fatura kılavuzu). */
    @Transactional
    public PurchaseInvoice rejectEfatura(Long purchaseInvoiceId, Long rejectedByUserId) {
        PurchaseInvoice invoice = purchaseInvoiceRepository
                .findById(purchaseInvoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Satin alma faturasi bulunamadı: id=" + purchaseInvoiceId));
        if (!isCommercialProfile(invoice.getInvoiceProfile())) {
            throw new BusinessRuleViolationException("Yalnızca Ticari Fatura reddedilebilir; Temel Faturada alıcı yanıtı yoktur.");
        }
        if (invoice.getStatus() != DocumentStatus.DRAFT && invoice.getStatus() != DocumentStatus.PENDING_APPROVAL) {
            throw new BusinessRuleViolationException("Onaylanmış fatura reddedilemez; iade faturası talep edin.");
        }
        sendBuyerResponse(invoice, false, "Alıcı tarafından reddedildi");
        invoice.setEfaturaStatus(EfaturaStatus.REJECTED);
        invoice.setStatus(DocumentStatus.CANCELLED);
        closePaymentStatusOnCancel(invoice);
        PurchaseInvoice saved = purchaseInvoiceRepository.save(invoice);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. SalesInvoiceService#closePaymentStatusOnCancel AYNI (V48). */
    private void closePaymentStatusOnCancel(PurchaseInvoice invoice) {
        invoice.setPaymentStatus(InvoicePaymentStatusService.KAPALI);
        invoice.setRemainingBalance(BigDecimal.ZERO);
    }

    /**
     * bkz. PROGRESS.md madde 39 - Onaylanmis satin alma faturasinin iptali: stok ters kayitla
     * (FATURA_IPTAL) geri dusurulur, tedarikci cari bakiyesi dusurulur, orijinal yevmiye kaydinin
     * tersi (PURCHASE_INVOICE_CANCELLED posting_rule'i, bkz. V18) islenir.
     * bkz. GÖREV bölüm 7.B.3 (madde 46) - artik yalnizca CONFIRMED (GİB onaylanmis, stok/Yevmiye
     * gercekten islenmis) faturalar icin izinlidir - PENDING bir fatura REJECT akisindan gecer.
     */
    @Transactional
    public PurchaseInvoice cancelApproved(Long purchaseInvoiceId, Long cancelledByUserId) {
        PurchaseInvoice invoice = purchaseInvoiceRepository
                .findById(purchaseInvoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Satin alma faturasi bulunamadı: id=" + purchaseInvoiceId));
        if (invoice.getStatus() != DocumentStatus.APPROVED) {
            throw new IllegalStateException("Sadece APPROVED durumundaki fatura iptal edilebilir: id=" + purchaseInvoiceId);
        }
        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-UI-050]) - PURCH_INV_CANCEL_POLICY koda bağlandı.
        String cancelPolicy = systemParameterService.getString(invoice.getCompanyId(), "PURCH_INV_CANCEL_POLICY", "REVERSAL_ENTRY");
        if ("DRAFT_DELETE_ONLY".equalsIgnoreCase(cancelPolicy)) {
            throw new BusinessRuleViolationException(
                    "Şirket ayarı (Fatura İptal Politikası = Sadece Taslak Silme) onaylanmış faturanın iptaline izin vermiyor.");
        }
        if (invoice.getEfaturaStatus() != EfaturaStatus.CONFIRMED) {
            throw new IllegalStateException(
                    "Sadece GİB Onaylandı (CONFIRMED) durumundaki fatura iptal edilebilir: id=" + purchaseInvoiceId);
        }

        boolean fromDeliveryNote =
                !purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(purchaseInvoiceId).isEmpty();
        // bkz. PROGRESS madde 116 - bağlı Satın Alma Siparişi karşılanma sayaçları geri alınır.
        orderFulfillmentService.onPurchaseInvoiceReversed(invoice, fromDeliveryNote, isInboundStockDeferredToWms(invoice, fromDeliveryNote));
        boolean autoStockEntry = systemParameterService.getBoolean(invoice.getCompanyId(), "PURCH_INV_AUTO_STOCK_ENTRY", true);
        // bkz. #confirmEfatura'daki AYNI karar - deferredToWms ise stok bu faturanın kendi
        // FATURA_GIRIS hareketiyle değil, ilişkili WMS Mal Kabul fişiyle artmıştı (veya taslak
        // hâlâ PENDING'se hiç artmamıştı); reversal da simetrik olarak WMS tarafına devredilir.
        var reverseWarehouse = wmsStagingGateService.findWarehouse(invoice.getCompanyId(), invoice.getWarehouseId());
        boolean deferredToWms = wmsStagingGateService.invoiceDeferred(reverseWarehouse, true, fromDeliveryNote);
        if (!fromDeliveryNote && autoStockEntry && !deferredToWms && !wmsStagingGateService.invoiceSkipsStock(reverseWarehouse, true)) {
            for (PurchaseInvoiceItem item : invoice.getItems()) {
                // bkz. PROGRESS madde 194 - "Konsinye Al" simetriği: bu kalemde depo stoğuna hiç
                // DOKUNULMAMIŞTI (settleConsignmentItem), iptalde de dokunulmaz - yalnızca
                // konsinye bakiyesi geri eklenir (SalesInvoiceService#reverseConsignmentSettlement
                // ile AYNI).
                if (Boolean.TRUE.equals(item.getIsConsignmentSettlement())) {
                    reverseConsignmentSettlement(invoice, item);
                    continue;
                }
                stockMovementService.recordOut(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_IPTAL,
                        invoice.getId(),
                        baseUnitQuantity(item),
                        lineUnitCostInTry(invoice, item));
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        invoice.getCompanyId(), invoice.getWarehouseId(), item.getProductId(), baseUnitQuantity(item).negate());
                // bkz. PROGRESS madde 189 - canlı bulgu (bug-hunting fork'u, 19. tur): madde 188'in
                // TRANSFER iptalinde düzelttiği AYNI hata sınıfı burada da vardı - confirmEfatura()
                // mal kabulde stockLotService.receive() ile parti KAYDEDİYORDU ama bu reversal
                // (fatura iptali) bunun simetriğini (issue) hiç çağırmıyordu; company-wide toplam
                // doğru düşse de stock_lots'ta hayalet bir parti kalıcı olarak kalıyordu.
                Product cancelledProduct = productRepository.findById(item.getProductId()).orElse(null);
                if (stockLotService.isTracked(cancelledProduct)) {
                    stockLotService.issue(invoice.getCompanyId(), cancelledProduct, invoice.getWarehouseId(),
                            baseUnitQuantity(item), item.getLotNo(), item.getSerialNo());
                }
            }
        } else if (deferredToWms) {
            wmsStagingGateService.cancelLinkedWmsDrafts(
                    invoice.getCompanyId(), DocumentChainService.PURCHASE_INVOICE, invoice.getId());
        } else if (fromDeliveryNote) {
            // bkz. AUDIT_REPORT.md bulgu 1.2 - SalesInvoiceService#reverseBusinessEffects AYNI
            // düzeltme: stoka dokunulmaz (mal fiziksel olarak zaten kabul edilmişti), yalnızca
            // irsaliye yeniden faturalandırılabilir hale getirilir.
            reactivateLinkedDeliveryNotes(purchaseInvoiceId);
        }

        if (invoice.getSupplierId() != null) {
            Supplier supplier = supplierRepository.findById(invoice.getSupplierId()).orElse(null);
            if (supplier != null) {
                supplier.setBalance(nz(supplier.getBalance()).subtract(tlEquivalent(invoice)));
                supplierRepository.save(supplier);
            }
        }

        postConsignmentMemo(invoice, cancelledByUserId, true);
        invoice.setStatus(DocumentStatus.CANCELLED);
        closePaymentStatusOnCancel(invoice);
        purchaseInvoiceRepository.save(invoice);

        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.PURCHASE_INVOICE_CANCELLED)
                .sourceDocumentId(invoice.getId())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grandTotal(invoice.getGrandTotal())
                .withholdingVatTotal(invoice.getWithholdingTaxTotal())
                .vatBreakdown(vatBreakdownOf(invoice))
                .productAccountBreakdown(productAccountBreakdownOf(invoice))
                // bkz. AUDIT_REPORT.md bulgu 1.1 - JournalPostingService bu alan TRY dışıysa
                // tutarları otomatik TL karşılığına çevirir.
                .currency(invoice.getCurrency())
                // bkz. AUDIT_REPORT.md v5 - JournalPostingService'in 320 satırına parti
                // damgalaması için (Muavin Defter/Cari Ekstre filtresi).
                .partyType(com.serp.domain.common.PartyType.SUPPLIER)
                .partyId(invoice.getSupplierId())
                .entryDate(java.time.LocalDate.now())
                // bkz. PROGRESS madde 131 (test.md LOGIC-06) - storno, fatura tarihi kuruyla çevrilir.
                .fxRateDate(invoice.getInvoiceDate())
                .createdBy(cancelledByUserId)
                // bkz. GÖREV bölüm 2 - "Storno / İptal Prefix Kuralı".
                .description("İptal - Alış Faturası")
                .build();
        // bkz. PROGRESS madde 130 (test.md BUG-C-006) - postOrWarn: eski kuralsız CONFIRMED
        // faturalar da iptal edilebilsin (SalesInvoiceService#cancelApproved ile simetrik).
        com.serp.domain.accounting.JournalEntry reversalEntry =
                journalPostingService.postOrWarn(context).orElse(null);

        // bkz. SalesInvoiceService#cancelApproved AYNI yorum - master prompt bölüm 8/9.
        if (reversalEntry != null) {
            journalEntryRepository
                    .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                            invoice.getCompanyId(), PostingEventType.PURCHASE_INVOICE_APPROVED, invoice.getId())
                    .ifPresent(original -> {
                        reversalEntry.setReversalOfEntryId(original.getId());
                        journalEntryRepository.save(reversalEntry);
                    });
        }

        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    private void updateProductBuyPrice(PurchaseInvoice invoice, PurchaseInvoiceItem item) {
        Product product = productRepository
                .findById(item.getProductId())
                .orElseThrow(() -> new IllegalStateException("Ürün bulunamadı: id=" + item.getProductId()));
        product.setPurchasePrice(lineUnitCostInTry(invoice, item));
        productRepository.save(product);
    }

    /** bkz. PROGRESS madde 194 - "Konsinye Al" (SalesInvoiceService#settleConsignmentItem ile
     * SİMETRİK, PURCHASE/IN yönünde): "Konsinye Al" akışıyla işaretlenmiş bir kalemi kapatır -
     * gerçek depo stoğuna DOKUNULMAZ (mal zaten CONSIGNMENT/IN mal kabulünde depoya girmişti,
     * {@code StockVoucherService#applyIn}), yalnızca {@code ConsignmentBalance.qtyOnHand}
     * kapatılan miktar kadar düşer. */
    private void settleConsignmentItem(PurchaseInvoice invoice, PurchaseInvoiceItem item) {
        BigDecimal need = baseUnitQuantity(item);
        Product product = productRepository.findById(item.getProductId()).orElse(null);
        String productName = product != null ? product.getProductName() : ("Ürün #" + item.getProductId());
        var balance = consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(
                        invoice.getCompanyId(), "IN", "SUPPLIER", invoice.getSupplierId(), item.getProductId())
                .orElse(null);
        BigDecimal available = balance == null ? BigDecimal.ZERO : nz(balance.getQtyOnHand());
        if (balance == null || available.compareTo(need) < 0) {
            throw new BusinessRuleViolationException(
                    productName + " için bu tedarikçide yeterli konsinye bakiyesi yok (mevcut: " + available + ", istenen: " + need + ").");
        }
        // bkz. test.md STK-05 - nazım değer kapatılan miktar oranında düşer, kaleme yazılır (iptalde geri açılır).
        BigDecimal memoValue = ConsignmentMemoService.closingValue(balance, need);
        item.setConsignmentMemoValue(memoValue);
        balance.setMemoValue(nz(balance.getMemoValue()).subtract(memoValue));
        balance.setQtyOnHand(available.subtract(need));
        balance.setUpdatedAt(LocalDateTime.now());
        consignmentBalanceRepository.save(balance);
        capitalizeConsignmentCost(invoice, item, product, need);
    }

    /** test.md STK-08 - emanet mal girişte maliyetimize girmemişti (StockMovementService#recordInCostNeutral); mülkiyet
     * Konsinye Al faturasıyla devrolunca, malın HÂLÂ STOKTA olan kısmı fatura birim maliyetiyle (TRY, ana birim) maliyet
     * motoruna alınır (hareketli ortalama / FIFO katmanı; miktar zaten stoktaydı, değişmez). Önceden satılmış kısım
     * için satış anındaki maliyet geri düzeltilmez. Fatura iptalinde normal alış iptaliyle aynı ilke: ortalama geri
     * hesaplanmaz. */
    private void capitalizeConsignmentCost(PurchaseInvoice invoice, PurchaseInvoiceItem item, Product product, BigDecimal baseQty) {
        if (product == null || baseQty.signum() <= 0) {
            return;
        }
        BigDecimal onHand = nz(product.getCurrentStock()).max(BigDecimal.ZERO);
        BigDecimal portion = baseQty.min(onHand);
        if (portion.signum() <= 0) {
            return;
        }
        BigDecimal lineNetTry = lineUnitCostInTry(invoice, item).multiply(nz(item.getQuantity()));
        BigDecimal baseUnitCost = lineNetTry.divide(baseQty, 4, java.math.RoundingMode.HALF_UP);
        if (baseUnitCost.signum() <= 0) {
            return;
        }
        stockCostService.recordInbound(invoice.getCompanyId(), item.getProductId(), invoice.getWarehouseId(), null,
                portion, baseUnitCost, onHand.subtract(portion));
    }

    /** bkz. {@link #settleConsignmentItem} - simetriği: fatura iptal edilince kapatılan miktar
     * konsinye bakiyesine GERİ eklenir (depoya değil - hiç oradan çıkmamıştı/depoya hiç TEKRAR
     * girmemişti). */
    private void reverseConsignmentSettlement(PurchaseInvoice invoice, PurchaseInvoiceItem item) {
        BigDecimal qty = baseUnitQuantity(item);
        var balance = consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(
                        invoice.getCompanyId(), "IN", "SUPPLIER", invoice.getSupplierId(), item.getProductId())
                .orElseGet(() -> {
                    var b = new com.serp.domain.inventory.ConsignmentBalance();
                    b.setCompanyId(invoice.getCompanyId());
                    b.setDirection("IN");
                    b.setPartyType("SUPPLIER");
                    b.setPartyId(invoice.getSupplierId());
                    b.setProductId(item.getProductId());
                    return b;
                });
        balance.setQtyOnHand(nz(balance.getQtyOnHand()).add(qty));
        balance.setMemoValue(nz(balance.getMemoValue()).add(nz(item.getConsignmentMemoValue())));
        balance.setUpdatedAt(LocalDateTime.now());
        consignmentBalanceRepository.save(balance);
    }

    /** bkz. test.md STK-05 - Konsinye Al kalemlerinin konsinye nazım hesaptan kapattığı değer (kaleme yazılmış
     * {@code consignmentMemoValue} toplamı) tek kayıtla kapatılır; iptalde aynı tutar geri açılır ve kalem değeri
     * temizlenir (yeniden onayda bayat değer tekrar sayılmasın). */
    private void postConsignmentMemo(PurchaseInvoice invoice, Long userId, boolean cancelled) {
        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseInvoiceItem item : invoice.getItems()) {
            if (Boolean.TRUE.equals(item.getIsConsignmentSettlement())) {
                total = total.add(nz(item.getConsignmentMemoValue()));
                if (cancelled) {
                    item.setConsignmentMemoValue(null);
                }
            }
        }
        if (total.signum() <= 0) {
            return;
        }
        consignmentMemoService.post(invoice.getCompanyId(), "IN", cancelled, total,
                cancelled ? java.time.LocalDate.now() : invoice.getInvoiceDate(),
                cancelled ? PostingEventType.PURCHASE_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED : PostingEventType.PURCHASE_INVOICE_CONSIGNMENT_SETTLED,
                invoice.getId(), (cancelled ? "İptal - " : "") + "Konsinye Al - " + invoice.getInvoiceNumber(), userId);
    }

    /** bkz. GÖREV bölüm 4 (madde 46) - stok DAİMA Ana Birim cinsinden hareket eder. */
    private static BigDecimal baseUnitQuantity(PurchaseInvoiceItem item) {
        // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartili üründe stok FiiLi AĞIRLIKTAN düşer.
        if (item.getCatchWeight() != null && item.getCatchWeight().signum() > 0) {
            return item.getCatchWeight();
        }
        BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
        return item.getQuantity().multiply(multiplier);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** bkz. PROGRESS madde 198 - {@link SalesInvoiceService#isOutboundStockDeferredToWms} ile AYNI
     * desen (satın alma/giriş yönü): `orderFulfillmentService.onPurchaseInvoiceApproved/Reversed`'i
     * çağıran DÖRT noktanın (approve/rejectEfatura/cancelBeforeGibSend/cancelApproved) her biri bu
     * AYNI kararı kullanmalı - aksi halde staging açık depoda hiç uygulanmamış bir receivedQuantity
     * etkisi TERS yönde de tutarsız kalır. `invoice.getWarehouseId()` henüz atanmamışsa (approve()
     * confirmEfatura'dan ÖNCEdir, "Hedef Depo" o adımda seçilebilir) staging durumu BİLİNEMEZ -
     * bu durumda `false` (ertelenmemiş, mevcut/eski davranış) döner; depo atandıktan sonraki
     * confirmEfatura'nın KENDİ `deferredToWms` hesaplaması zaten doğru çalışır. */
    private boolean isInboundStockDeferredToWms(PurchaseInvoice invoice, boolean fromDeliveryNote) {
        if (invoice.getWarehouseId() == null) {
            return false;
        }
        return wmsStagingGateService.invoiceDeferred(
                wmsStagingGateService.findWarehouse(invoice.getCompanyId(), invoice.getWarehouseId()), true, fromDeliveryNote);
    }

    /** bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - alış faturası kalemlerini KDV oranına
     * göre gruplayıp matrah/KDV kırılımı üretir; {@link com.serp.engine.VatRateAccountRouter}
     * yevmiye fişinde 153.xx / 191.xx satırlarını doğru KDV alt hesabına böler. Onay ve iptal
     * akışları AYNI kırılımı kullanır (simetri). Alış kaleminde satır indirimi yoktur. */
    private java.util.List<com.serp.engine.VatBreakdownLine> vatBreakdownOf(PurchaseInvoice invoice) {
        java.util.List<VatBreakdownFactory.Line> lines = new java.util.ArrayList<>();
        for (PurchaseInvoiceItem it : invoice.getItems()) {
            PricingCalculator.LineTotals t = PricingCalculator.computeLine(
                    it.getQuantity(), it.getUnitPrice(), null, null, null, it.getVatRate(),
                    it.getUnitMultiplier() == null ? BigDecimal.ONE : it.getUnitMultiplier());
            lines.add(new VatBreakdownFactory.Line(it.getVatRate(), t.net(), t.vat(), BigDecimal.ZERO));
        }
        return VatBreakdownFactory.from(lines);
    }

    /** bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - {@link #vatBreakdownOf} İLE AYNI kalem
     * döngüsü, farkı ürün/kategori bilgisini de taşıması (153 stok girişi için ürün/kategori
     * override). {@link ProductAccountRouter} kırılım boşsa güvenle KDV-oranı formülüne düşer. */
    private java.util.List<com.serp.engine.ProductAccountBreakdownLine> productAccountBreakdownOf(PurchaseInvoice invoice) {
        Map<Long, Long> categoryByProductId = categoryByProductId(invoice);
        java.util.List<com.serp.engine.ProductAccountBreakdownLine> lines = new java.util.ArrayList<>();
        for (PurchaseInvoiceItem it : invoice.getItems()) {
            PricingCalculator.LineTotals t = PricingCalculator.computeLine(
                    it.getQuantity(), it.getUnitPrice(), null, null, null, it.getVatRate(),
                    it.getUnitMultiplier() == null ? BigDecimal.ONE : it.getUnitMultiplier());
            lines.add(new com.serp.engine.ProductAccountBreakdownLine(
                    it.getProductId(), categoryByProductId.get(it.getProductId()), it.getVatRate(),
                    t.net(), t.vat(), BigDecimal.ZERO));
        }
        return lines;
    }

    /** bkz. PROGRESS madde 235 - {@link SalesInvoiceService#categoryByProductId} İLE AYNI ilke
     * (N+1 önler, tek toplu sorgu). */
    private Map<Long, Long> categoryByProductId(PurchaseInvoice invoice) {
        java.util.Set<Long> productIds = invoice.getItems().stream()
                .map(PurchaseInvoiceItem::getProductId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productRepository.findAllById(productIds).stream()
                .filter(p -> p.getCategoryId() != null)
                .collect(java.util.stream.Collectors.toMap(Product::getId, Product::getCategoryId, (a, b) -> b));
    }
}
