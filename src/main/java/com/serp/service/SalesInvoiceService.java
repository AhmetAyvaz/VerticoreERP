package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.company.Company;
import com.serp.domain.common.PartyAddress;
import com.serp.engine.PostingContext;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CompanyRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PartyAddressRepository;
import com.serp.repository.PaymentRepository;
import com.serp.repository.ProductRepository;
import com.serp.domain.parameter.NumeratorObjectType;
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
 * Satis faturasi onay akisi (bkz. serp-spec.md SS1.3 ve SS15 madde 3): stok
 * dususu (irsaliyeden gelmemisse), tahsilat kaydi (pesin faturalarda) ve
 * E-Fatura/GİB simülasyon durum makinesi (bkz. GÖREV bölüm 7, madde 46).
 *
 * <p>bkz. GÖREV bölüm 7 (madde 46) - Yevmiye Fişi kesme ANI, {@link #approve}
 * ("Onayla &amp; GİB'e Gönder" - iş onayı: stok/cari/tahsilat) ile
 * {@link #confirmEfatura} ("GİB: Onaylandı" simülasyonu) arasında AYRILDI:
 * {@code approve()} artık Yevmiye Fişi KESMEZ, yalnızca {@code efaturaStatus}'u
 * PENDING'e taşır; gerçek Yevmiye Fişi ancak GİB onayı simüle edildiğinde
 * ({@link #confirmEfatura}) kesilir - PRD'nin "Fatura Onaylandığı AN Yevmiye
 * Fişi oluşturulur" gereksinimiyle birebir uyumlu. {@link #rejectEfatura}
 * ("GİB: Reddedildi") ise iş onayının stok/cari/tahsilat etkisini ters
 * kayıtla geri alıp faturayı DRAFT'a (Taslak) döndürür - hiç Yevmiye Fişi
 * kesilmediğinden ters kayda (storno) gerek yoktur. {@link #cancelApproved}
 * ("İptal Et") ise yalnızca CONFIRMED (GİB onaylanmış, gerçek bir Yevmiye
 * Fişi kesilmiş) faturalar için kullanılabilir - PRD'nin "Onaylandı
 * durumundaki bir fatura iptal edilirse... Storno Yevmiye Fişi kesilir"
 * gereksinimiyle uyumlu (bu metod ZATEN vardı, davranışı değişmedi - yalnızca
 * artık PENDING değil CONFIRMED şartına bağlandı).
 */
@Service
public class SalesInvoiceService {
    @org.springframework.beans.factory.annotation.Autowired
    private AccountingPeriodLockService accountingPeriodLockService;


    @org.springframework.beans.factory.annotation.Autowired
    private UnitService unitService;

    private final InvoiceRepository invoiceRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final CashBankAccountResolverService cashBankAccountResolverService;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final PaymentRepository paymentRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final SystemParameterService systemParameterService;
    private final LegalRateService legalRateService;
    private final com.serp.repository.JournalEntryRepository journalEntryRepository;
    private final com.serp.repository.ProductKitComponentRepository productKitComponentRepository;
    private final InvoicePaymentStatusService invoicePaymentStatusService;
    private final ExchangeRateService exchangeRateService;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final CompanyRepository companyRepository;
    private final PartyAddressRepository partyAddressRepository;
    private final UblXmlBuilder ublXmlBuilder;
    private final EInvoiceIntegratorClient eInvoiceIntegratorClient;
    /** bkz. PROGRESS madde 116 - fatura onayı/iptali bir Satış Siparişine bağlıysa
     * invoiced_quantity (+ doğrudan fatura ise rezervasyon/dispatched_quantity) etkisi. */
    private final OrderFulfillmentService orderFulfillmentService;
    /** bkz. PROGRESS madde 126 FAZ 7 (spec §8.1) - onay/iptal fişinde iskonto → 611 reklasifikasyonu. */
    private final com.serp.service.pricing.PricingAccountingBridge pricingAccountingBridge;
    private final NumeratorService numeratorService;
    private final SalesRuleValidationService salesRuleValidationService;
    private final StockLotService stockLotService;
    /** bkz. PROGRESS madde 143 FAZ 3 - kampanya kullanım sayacı onayda +1, iptalde -1. */
    private final com.serp.repository.CampaignRepository campaignRepository;
    /** bkz. "Tüm e-Dönüşüm Modülleri" - e_document_integration_details (ETTN/zarf/GİB kodu/imzalı XML/HTML). */
    private final com.serp.service.edocument.EDocumentDetailService eDocumentDetailService;
    private final DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService;
    // bkz. WmsStagingGateService sınıf yorumu - "Sevkiyat Zemini" checkbox'ı açıkken doğrudan
    // (İrsaliyesiz) fatura da stok azalışını KENDİSİ üretmez, WMS Sevkiyat taslağına yönlendirir.
    private final com.serp.service.wms.WmsStagingGateService wmsStagingGateService;
    private final StockCostService stockCostService;
    private final WarehouseLocationService warehouseLocationService;
    private final com.serp.repository.ConsignmentBalanceRepository consignmentBalanceRepository;
    private final KitComponentService kitComponentService;
    private final ConsignmentMemoService consignmentMemoService;

    public SalesInvoiceService(
            InvoiceRepository invoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            StockMovementService stockMovementService,
            JournalPostingService journalPostingService,
            CashBankAccountResolverService cashBankAccountResolverService,
            CashBankAccountRepository cashBankAccountRepository,
            PaymentRepository paymentRepository,
            ProductRepository productRepository,
            CustomerRepository customerRepository,
            SystemParameterService systemParameterService,
            LegalRateService legalRateService,
            com.serp.repository.JournalEntryRepository journalEntryRepository,
            com.serp.repository.ProductKitComponentRepository productKitComponentRepository,
            InvoicePaymentStatusService invoicePaymentStatusService,
            ExchangeRateService exchangeRateService,
            DeliveryNoteRepository deliveryNoteRepository,
            CompanyRepository companyRepository,
            PartyAddressRepository partyAddressRepository,
            UblXmlBuilder ublXmlBuilder,
            EInvoiceIntegratorClient eInvoiceIntegratorClient,
            OrderFulfillmentService orderFulfillmentService,
            com.serp.service.pricing.PricingAccountingBridge pricingAccountingBridge,
            NumeratorService numeratorService,
            SalesRuleValidationService salesRuleValidationService,
            StockLotService stockLotService,
            com.serp.repository.CampaignRepository campaignRepository,
            com.serp.service.edocument.EDocumentDetailService eDocumentDetailService,
            DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService,
            com.serp.service.wms.WmsStagingGateService wmsStagingGateService,
            StockCostService stockCostService,
            WarehouseLocationService warehouseLocationService,
            com.serp.repository.ConsignmentBalanceRepository consignmentBalanceRepository,
            KitComponentService kitComponentService, ConsignmentMemoService consignmentMemoService) {
        this.kitComponentService = kitComponentService;
        this.consignmentMemoService = consignmentMemoService;
        this.wmsStagingGateService = wmsStagingGateService;
        this.stockCostService = stockCostService;
        this.warehouseLocationService = warehouseLocationService;
        this.consignmentBalanceRepository = consignmentBalanceRepository;
        this.deliveryNoteInvoiceLinkService = deliveryNoteInvoiceLinkService;
        this.eDocumentDetailService = eDocumentDetailService;
        this.campaignRepository = campaignRepository;
        this.stockLotService = stockLotService;
        this.salesRuleValidationService = salesRuleValidationService;
        this.numeratorService = numeratorService;
        this.orderFulfillmentService = orderFulfillmentService;
        this.pricingAccountingBridge = pricingAccountingBridge;
        this.invoiceRepository = invoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.cashBankAccountResolverService = cashBankAccountResolverService;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.paymentRepository = paymentRepository;
        this.productRepository = productRepository;
        this.customerRepository = customerRepository;
        this.systemParameterService = systemParameterService;
        this.legalRateService = legalRateService;
        this.journalEntryRepository = journalEntryRepository;
        this.productKitComponentRepository = productKitComponentRepository;
        this.exchangeRateService = exchangeRateService;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.invoicePaymentStatusService = invoicePaymentStatusService;
        this.companyRepository = companyRepository;
        this.partyAddressRepository = partyAddressRepository;
        this.ublXmlBuilder = ublXmlBuilder;
        this.eInvoiceIntegratorClient = eInvoiceIntegratorClient;
    }

    /** "Onayla &amp; GİB'e Gönder" (bkz. GÖREV bölüm 7.B.1) - iş onayı (stok/cari/tahsilat)
     * burada uygulanır; efaturaStatus PENDING'e geçer, Yevmiye Fişi HENÜZ kesilmez. */
    @Transactional
    public Invoice approve(Long invoiceId, Long approvedByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + invoiceId));
        if (com.serp.service.einvoice.UblXmlBuilder.isReturnType(invoice.getInvoiceType())) {
            throw new BusinessRuleViolationException("İade işlemleri İadeler ekranından yapılır (stok/cari/GİB iade faturası orada işlenir); İADE tipli fatura onaylanamaz.");
        }
        // bkz. GÖREV bölüm 11 (madde 63) - DRAFT (eski, tek adımlı çağrı - geriye dönük
        // uyumluluk) VEYA PENDING_APPROVAL'dan (yeni "Onaya Gönder" -> "Onayla" iki adımlı akış)
        // onaylanabilir; ikisi de AYNI iş-onayı etkisini (stok/cari/tahsilat) tetikler.
        if (invoice.getStatus() != DocumentStatus.DRAFT && invoice.getStatus() != DocumentStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Sadece Taslak veya Onay Bekliyor durumundaki fatura onaylanabilir: id=" + invoiceId);
        }
        accountingPeriodLockService.assertDocumentDate(invoice.getCompanyId(), invoice.getInvoiceDate());
        if (approvedByUserId != null && approvedByUserId.equals(invoice.getCreatedBy())
                && systemParameterService.getBoolean(invoice.getCompanyId(), "SALES_INV_APPROVER_MUST_DIFFER", false)) {
            throw new BusinessRuleViolationException("Görev ayrılığı: faturayı oluşturan kullanıcı aynı faturayı onaylayamaz.");
        }
        // Denetim bulgusu: sıfır tutarlı fatura onaylanıp yevmiye/stok hareketi üretiyordu.
        if (invoice.getGrandTotal() == null || invoice.getGrandTotal().signum() <= 0) {
            throw new BusinessRuleViolationException("Genel toplamı sıfır olan fatura onaylanamaz: id=" + invoiceId);
        }

        // bkz. PROGRESS madde 131 (test.md LOGIC-18) - risk limiti ve vade politikası
        // yalnız taslak oluşturmada değil ONAYDA da yeniden kontrol edilir: uzun süre bekleyen
        // taslak fatura, cari bakiyesi bu arada değiştiyse onayda tekrar değerlendirilir.
        if (invoice.getCustomerId() != null) {
            salesRuleValidationService.validateRiskLimit(
                    invoice.getCompanyId(), invoice.getCustomerId(), invoice.getGrandTotal());
            salesRuleValidationService.validateOverduePolicy(invoice.getCompanyId(), invoice.getCustomerId());
        }

        // Irsaliyeden uretilen faturalar stok hareketi tekrar olusturmaz (bkz. SS1.3).
        boolean fromDeliveryNote = !invoiceDeliveryNoteRepository.findByIdInvoiceId(invoiceId).isEmpty();
        // bkz. PROGRESS madde 131 (test.md LOGIC-07) - SALES_INV_STOCK_DEDUCT_MOMENT:
        //   ON_DELIVERY_NOTE → doğrudan (irsaliyesiz) fatura stok HAREKETİ ÜRETMEZ (stok yalnız
        //     İrsaliye ile hareket eder; kullanıcı İrsaliye→Fatura akışını kullanmalı).
        //   ON_APPROVE (varsayılan) / ON_SAVE → onayda düşülür (DRAFT'ın stok yan etkisi yok;
        //     ON_SAVE bu build'de ON_APPROVE gibi ele alınır - taslak = yan etkisiz).
        String deductMoment = systemParameterService.getString(
                invoice.getCompanyId(), "SALES_INV_STOCK_DEDUCT_MOMENT", "ON_APPROVE");
        var wmsWarehouse = wmsStagingGateService.findWarehouse(invoice.getCompanyId(), invoice.getWarehouseId());
        boolean stockAlreadyMovedByPos = "POS".equals(String.valueOf(invoice.getSource()));
        boolean skipDirectStock = "ON_DELIVERY_NOTE".equals(deductMoment) || stockAlreadyMovedByPos || wmsStagingGateService.invoiceSkipsStock(wmsWarehouse, false);
        // bkz. WmsStagingGateService sınıf yorumu - depoda "Çıkışta Sevkiyat Zemini Var mı?"
        // işaretliyse, İrsaliyesiz (doğrudan) bir fatura bile stoğu KENDİSİ azaltamaz; bu daha
        // önce checkbox'ı tamamen etkisiz bırakan BUG idi (canlı depo testi, bkz. sohbet geçmişi).
        boolean deferredToWms = !skipDirectStock && wmsStagingGateService.invoiceDeferred(wmsWarehouse, false, fromDeliveryNote);
        if (!fromDeliveryNote && !skipDirectStock && !deferredToWms) {
            // bkz. PROGRESS.md madde 40 - GÖREV bölüm 3.B.2 "izin verilmiyorsa... engellensin":
            // bu on-kontrol artik INV_ALLOW_NEGATIVE_STOCK parametresini okur; yalnizca BLOCK
            // politikasinda calisir (ALLOW/WARN_AND_ALLOW'da atlanir, StockMovementService.recordOut
            // zaten ayni parametreyi kendi icinde tekrar uygular - DeliveryNoteService'teki davranisla
            // simetrik hale getirildi). BLOCK'ta ise Taslakta stok dusmez; onaya/GiB'e Gonder
            // asamasinda dusurulmeden ONCE tum kalemler icin yeterlilik TEK GECISTE kontrol edilir
            // (tum kalemler basarili olmadan HICBIRI dusurulmez - kismi/tutarsiz stok hareketi
            // olusmasi engellenir).
            String stockPolicy = systemParameterService.getString(invoice.getCompanyId(), "INV_ALLOW_NEGATIVE_STOCK", "ALLOW");
            if ("BLOCK".equals(stockPolicy)) {
                for (InvoiceItem item : invoice.getItems()) {
                    // bkz. PROGRESS madde 173 - Konsinye Sat: bu kalem depo stoğundan DEĞİL,
                    // müşteride bekleyen konsinye bakiyesinden kapanıyor - depo yeterlilik
                    // kontrolüne dahil edilmez (kendi ayrı, konsinye-bakiyesi kontrolü var).
                    if (Boolean.TRUE.equals(item.getIsConsignmentSettlement())) {
                        continue;
                    }
                    Product product = productRepository
                            .findById(item.getProductId())
                            .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı: id=" + item.getProductId()));
                    BigDecimal need = baseUnitQuantity(item);
                    // bkz. PROGRESS madde 131 (test.md LOGIC-08) - siparişe bağlı OLMAYAN doğrudan
                    // fatura kalemi KULLANILABİLİR stoğa (current - reserved) göre kontrol edilir;
                    // siparişten gelen kalem (sourceOrderItemId dolu) zaten kendi rezervasyonunu
                    // taşıdığından fiziksel stok yeterliliği bakılır (çift-sayım önlenir).
                    boolean fromOrder = item.getSourceOrderItemId() != null;
                    // bkz. PROGRESS madde 184 - canlı bulgu: kit (BOM/set ürün) kaleminin KENDİ
                    // stok alanı tasarım gereği HER ZAMAN 0'dır (kit'in kendisi stoktan düşmez,
                    // bileşenleri düşer - bkz. aşağıdaki kit dalı); bu kontrol eskiden kit'in kendi
                    // stoğunu okuyup HER kit satışını (bileşenler yeterli olsa bile) reddediyordu.
                    if (kitComponentService.isKit(product)) {
                        kitComponentService.checkSufficiency(invoice.getCompanyId(), product.getId(), need, fromOrder);
                        continue;
                    }
                    BigDecimal reserved = product.getQtyReserved() == null ? BigDecimal.ZERO : product.getQtyReserved();
                    BigDecimal effective = fromOrder ? nz(product.getCurrentStock())
                            : nz(product.getCurrentStock()).subtract(reserved);
                    if (effective.compareTo(need) < 0) {
                        throw new BusinessRuleViolationException(
                                product.getProductName() + " icin " + (fromOrder ? "" : "kullanilabilir ") + "stok yetersiz (mevcut: "
                                        + effective + ", istenen: " + need + "). Fatura onaylanamadi.");
                    }
                }
            }
            for (InvoiceItem item : invoice.getItems()) {
                // bkz. PROGRESS madde 173 - canlı bulgu: Konsinye ("CONSIGNMENT"/OUT Stok Fişi ile
                // müşteriye sevk edilen) mal fiilen sevk anında zaten depodan ÇIKMIŞTI
                // (StockVoucherService#applyOut → gerçek stok hareketi); eskiden bu malı satmak
                // için TEK yol normal bir Satış Faturası kesmekti, bu da stoğu İKİNCİ KEZ
                // düşürüyordu (hayalet kayıp) VE ConsignmentBalance'ı hiç kapatmıyordu (kalıcı
                // olarak yanlış kalıyordu). "Konsinye Sat" akışı artık bu kalemleri açıkça
                // işaretliyor - burada depo stoğuna DOKUNULMAZ, yalnızca konsinye bakiyesi kapatılır.
                if (Boolean.TRUE.equals(item.getIsConsignmentSettlement())) {
                    settleConsignmentItem(invoice, item);
                    continue;
                }
                // bkz. PROGRESS madde 135 ([TC-DEPO-011]) - set/paket ürün: kit'in KENDİSİ stoktan
                // düşmez; BİLEŞENLERİ (BOM) düşer. Maliyet = bileşenlerin toplam maliyeti.
                // bkz. PROGRESS madde 184 - canlı bulgu: bu dal eskiden lot/seri takipli
                // bileşenlerde stockLotService.issue() HİÇ çağırmıyordu (aşağıdaki bloğun dışında
                // kalıp `continue` ediyordu) - stock_lots kalıcı olarak senkron dışı kalıyordu.
                // Artık ortak KitComponentService bileşen bazında lot/seri düşümünü de yapar.
                Product kitProd = productRepository.findById(item.getProductId()).orElse(null);
                if (kitComponentService.isKit(kitProd)) {
                    BigDecimal kitCost = kitComponentService.consumeOutbound(invoice.getCompanyId(), item.getProductId(),
                            baseUnitQuantity(item), invoice.getWarehouseId(), StockMovementType.FATURA_CIKIS,
                            invoice.getId(), "SALES_INVOICE", item.getId(), item.getComponentSerialSelectionsJson());
                    if (baseUnitQuantity(item).signum() > 0) {
                        item.setUnitCost(kitCost.divide(baseUnitQuantity(item), 2, java.math.RoundingMode.HALF_UP));
                    }
                    continue;
                }
                var outMovement = stockMovementService.recordOut(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_CIKIS,
                        invoice.getId(),
                        baseUnitQuantity(item),
                        item.getUnitPrice());
                // bkz. PROGRESS madde 171 - canlı bulgu: lokasyon takipli ama staging KAPALI bir
                // depoda bu çağrı eskiden hiç yapılmıyordu - stock_by_location hiç güncellenmiyordu.
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        invoice.getCompanyId(), invoice.getWarehouseId(), item.getProductId(), baseUnitQuantity(item).negate());
                // bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - SMM için gerçek maliyet
                // (FIFO / hareketli ortalama) satır snapshot'ına yazılır.
                if (outMovement != null && outMovement.getUnitCost() != null) {
                    item.setUnitCost(outMovement.getUnitCost());
                }
                // bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - lot/seri takipli üründe FEFO
                // çıkış + SKT geçmiş parti blokajı; seçilen lot(lar) kaleme yazılır.
                Product prod = productRepository.findById(item.getProductId()).orElse(null);
                if (stockLotService.isTracked(prod)) {
                    // bkz. PROGRESS madde 184 - canlı bulgu: SERIAL takipli kalemde miktar>1 ise
                    // tekil serialNo alanı yetersiz - madde 183'ten beri issue() tek çağrıda TEK
                    // seri tüketir; burada kullanıcının seçtiği listedeki HER seri için AYRI
                    // çağrı yapılır (StockLotService'in imzası değişmedi - döngü burada).
                    List<String> serials = parseSerialNumbers(item.getSerialNumbers());
                    if (!serials.isEmpty()) {
                        java.time.LocalDate lastExpiry = null;
                        for (String serial : serials) {
                            var consumed = stockLotService.issue(invoice.getCompanyId(), prod, invoice.getWarehouseId(),
                                    BigDecimal.ONE, null, serial);
                            if (!consumed.isEmpty()) {
                                lastExpiry = consumed.get(0).expiryDate();
                            }
                        }
                        item.setSerialNo(serials.get(0));
                        item.setExpiryDate(lastExpiry);
                    } else {
                        var consumed = stockLotService.issue(invoice.getCompanyId(), prod, invoice.getWarehouseId(),
                                baseUnitQuantity(item), item.getLotNo(), item.getSerialNo());
                        if (!consumed.isEmpty()) {
                            item.setLotNo(consumed.get(0).lotNo());
                            item.setSerialNo(consumed.get(0).serialNo());
                            item.setExpiryDate(consumed.get(0).expiryDate());
                        }
                    }
                }
            }
        } else if (stockAlreadyMovedByPos) {
            // POS fişi kesilirken stok zaten düştü; gün sonu faturası yalnızca COGS için güncel maliyeti kaydeder.
            for (InvoiceItem item : invoice.getItems()) {
                BigDecimal current = stockCostService.peekOutboundCost(invoice.getCompanyId(), item.getProductId(), invoice.getWarehouseId());
                if (current != null && current.signum() > 0) {
                    item.setUnitCost(current);
                }
            }
        } else if (deferredToWms) {
            // bkz. canlı bulgu (kullanıcı) - COGS (aşağıdaki postCogs) item.getUnitCost()'a bakar;
            // recordOut() burada HİÇ çağrılmadığından (Sevkiyat'a ertelendi) bu alan normalde
            // olduğu gibi GERÇEK maliyetle üzerine YAZILMIYORDU, satırın oluşturulduğu andaki
            // durgun product.purchasePrice snapshot'ında kalıp COGS'u yanlış tutarla kesiyordu.
            // Sevkiyat GERÇEKTEN tamamlandığında bile bu alana geri dönüp düzeltmenin bir yolu
            // olmadığından (WmsOutboundService'in fatura kalemine geri bağı yok), en isabetli an
            // burasıdır. bkz. PROGRESS madde 170 - canlı bulgu: ilk düzeltme (madde 168) yalnızca
            // şirket-geneli product.movingAvgCost'a bakıyordu; INV_COST_PER_WAREHOUSE açık bir
            // şirkette depolar farklı ortalama maliyete sahip olabildiğinden bu YANLIŞ depo
            // maliyetini kullanabiliyordu - StockCostService#peekOutboundCost gerçek
            // consumeOutbound()'un (depo-bazlı öncelikli) AYNI mantığını, FIFO katmanlarını
            // tüketmeden salt-okunur uygular.
            for (InvoiceItem item : invoice.getItems()) {
                BigDecimal current = stockCostService.peekOutboundCost(invoice.getCompanyId(), item.getProductId(), invoice.getWarehouseId());
                if (current != null && current.signum() > 0) {
                    item.setUnitCost(current);
                }
            }
            // bkz. PROGRESS madde 168 - kullanıcı fatura kaleminde önceden Lot No belirttiyse
            // Sevkiyat taslağına taşınır (boşsa WmsOutboundService#dispatch FEFO uygular).
            var lines = invoice.getItems().stream()
                    .map(it -> new com.serp.service.wms.WmsStagingGateService.InvoiceStagingLine(
                            it.getProductId(), baseUnitQuantity(it), it.getLotNo(), it.getSerialNo(),
                            null, it.getExpiryDate(), null, it.getSourceOrderItemId()))
                    .toList();
            wmsStagingGateService.ensureOutboundDraftForInvoice(invoice.getCompanyId(), approvedByUserId, wmsWarehouse,
                    DocumentChainService.SALES_INVOICE, invoice.getId(),
                    com.serp.domain.common.PartyType.CUSTOMER, invoice.getCustomerId(),
                    invoice.getInvoiceNumber(), lines);
        }

        postConsignmentMemo(invoice, approvedByUserId, false);
        invoice.setStatus(DocumentStatus.APPROVED);
        // bkz. GÖREV bölüm 11 (madde 63) - "Onayla" ve "GİB'e Gönder" ARTIK İKİ AYRI aksiyon
        // (eskiden `approve()` ikisini TEK ADIMDA yapıyordu - efaturaStatus burada ARTIK
        // DEĞİŞTİRİLMEZ, NONE'da kalır); "Onaylandı / Gönderime Hazır" (APPROVED+NONE) durumu
        // GİB'e Gönder butonuna basılana kadar SÜRER - bkz. {@link #sendToGib}. Yevmiye Fişi
        // hâlâ yalnızca GİB "Onaylandı" simülasyonunda (bkz. confirmEfatura) kesilir.
        invoiceRepository.save(invoice);
        // bkz. PROGRESS madde 143 FAZ 3 - kampanya kullanım sayacı: onayda +1 (iptalde -1, bkz.
        // cancelApproved). Belgede kullanılan her AYRI kampanya (satır + sepet) için bir kez.
        adjustCampaignUsage(invoice, +1);

        // bkz. PROGRESS.md madde 39 - musteri cari bakiyesi (Customer.balance) daha once HICBIR
        // yerde guncellenmiyordu (denetimde bulundu - her zaman 0 kaliyordu); fatura iptalinde
        // "cari borc dusmeli" gereksinimi ancak onayda ONCE dogru sekilde ARTIRILIRSA anlamli olur.
        if (invoice.getCustomerId() != null) {
            Customer customer = customerRepository.findById(invoice.getCustomerId()).orElse(null);
            if (customer != null) {
                // bkz. AUDIT_REPORT.md bulgu 1.1 - Customer.balance de Yevmiye Fişi ile AYNI
                // döviz hatasını taşıyordu (invoice.getGrandTotal() ham/dövizli tutar olarak
                // hiç çevrilmeden ekleniyordu) - artık TL karşılığı kullanılıyor, cari bakiye
                // ile Yevmiye Fişi'nin TL tutarları TUTARLI kalır.
                customer.setBalance(nz(customer.getBalance()).add(tlEquivalent(invoice)));
                customerRepository.save(customer);
            }
        }

        // bkz. PROGRESS madde 131 (test.md LOGIC-03) - SALES_INV_JOURNAL_MOMENT:
        //   ON_CONFIRM (varsayılan, geriye uyumlu) → yevmiye fişi yalnızca GİB onayında
        //     (confirmEfatura) kesilir; onay ile GİB-onay arasında yardımcı defter (cari) ≠
        //     büyük defter (120) penceresi oluşur.
        //   ON_APPROVE → yevmiye fişi ONAY anında kesilir (yardımcı defter = büyük defter
        //     senkron); confirmEfatura idempotent olduğundan tekrar kesmez.
        // bkz. PROGRESS madde 135 ([TC-MIZAN-003]) - varsayılan artık ON_APPROVE (yardımcı defter =
        // büyük defter senkron). Ayrıca e-Arşiv / kağıt faturada GİB "Onaylandı" adımı olmadığından
        // (confirmEfatura tetiklenmeyebilir) yevmiye DAİMA onay anında kesilir - aksi halde 120
        // ALICILAR mizana hiç yansımaz.
        String journalMoment = systemParameterService.getString(
                invoice.getCompanyId(), "SALES_INV_JOURNAL_MOMENT", "ON_APPROVE");
        boolean noGibConfirmStep = invoice.getInvoiceProfile() != null
                && (invoice.getInvoiceProfile().toUpperCase().contains("EARSIV")
                        || invoice.getInvoiceProfile().toUpperCase().contains("ARSIV")
                        || invoice.getInvoiceProfile().toUpperCase().contains("KAGIT"));
        if ("ON_APPROVE".equals(journalMoment) || noGibConfirmStep) {
            postApprovalJournalOnce(invoice, approvedByUserId);
        }

        if (invoice.getPaymentType() == PaymentType.CASH) {
            recordCashCollection(invoice, approvedByUserId);
        }

        // bkz. GÖREV bölüm 3.B (V48) - fatura APPROVED'a geçtiği anda AÇIK/KAPALI statüsü ilk
        // kez hesaplanır (bkz. sınıf yorumu InvoicePaymentStatusService - CASH faturalarda
        // recordCashCollection'ın az önce yarattığı doğrudan-eşlenmiş Payment burada otomatik
        // düşülüp fatura KAPALI'ya çeker; ayrıca bu müşterinin önceden bekleyen eşlenmemiş bir
        // tahsilat havuzu varsa YENİ onaylanan bu fatura da FIFO'ya dahil olur).
        invoicePaymentStatusService.recomputeForCustomer(invoice.getCompanyId(), invoice.getCustomerId());

        // bkz. PROGRESS madde 116 bölüm 14/15 - bağlı Satış Siparişi varsa invoiced_quantity
        // güncellenir; irsaliyesiz doğrudan sipariş→fatura ise rezervasyon da tüketilir.
        orderFulfillmentService.onSalesInvoiceApproved(invoice, fromDeliveryNote, deferredToWms);

        // Cagiran (controller) transaction/session disinda invoice.getItems()'i okuyacagi icin
        // (orn. irsaliyeden gelen faturada stok dongusu calismadigindan) burada kesin initialize edilir.
        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    /** bkz. kullanıcının "GİB'e Gönder butonuna basıldığında... sayfalarına yapılan
     * yönlendirmeleri kaldır... tam bir UBL-TR 2.1 XML paketleme motoru... entegratöre POST...
     * HTTP 200/Success yanıtına göre... güncellensin" talimatı - eskiden bu metod SADECE bir
     * statü geçişiydi (hiç ağa çıkmazdı); artık GERÇEK işi burada yapılır: faturanın UBL-TR
     * Invoice XML'i (VKN, Cari, Kalemler, Matrah, KDV, UUID) inşa edilir, {@link
     * EInvoiceIntegratorClient} ile yapılandırılmış entegratör adresine POST edilir. Başarılıysa
     * (HTTP 2xx) efaturaStatus PENDING'e geçer (Yevmiye Fişi HALA burada kesilmez - o {@link
     * #confirmEfatura}'da, GERÇEK GİB "Onaylandı" bildirimi henüz bu projede simüle edilen bir
     * webhook/anket akışı olmadığından Gelen/Giden e-Faturalar ekranındaki manuel simülasyon
     * BUTONUYLA tetiklenmeye devam eder). Başarısızsa efaturaStatus NONE'da KALIR (kullanıcı
     * aynı butona tekrar basarak yeniden deneyebilir), hata metni {@code efaturaSendError}'a
     * yazılıp fatura NORMAL (200) döner - istisna FIRLATILMAZ, çünkü bu iş kuralı ihlali değil,
     * dış bir sistemin geçici erişilemezliğidir (bkz. RabbitMqEventPublisher ile AYNI ilke). */
    @Transactional
    public Invoice sendToGib(Long invoiceId, Long sentByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + invoiceId));
        if (invoice.getStatus() != DocumentStatus.APPROVED || invoice.getEfaturaStatus() != EfaturaStatus.NONE) {
            throw new IllegalStateException("Sadece Onaylandı/Gönderime Hazır (APPROVED+NONE) durumundaki fatura GİB'e gönderilebilir: id=" + invoiceId);
        }

        // bkz. PROGRESS madde 153 - GİB Şematron: İADE tipli faturada iade edilen orijinal fatura
        // ZORUNLU (aksi halde "cac:BillingReference/cac:InvoiceDocumentReference eksik" ile RED).
        String returnedInvoiceSerialId = null;
        java.time.LocalDate returnedInvoiceDate = null;
        if (UblXmlBuilder.isReturnType(invoice.getInvoiceType())) {
            if (invoice.getOriginalInvoiceId() == null) {
                throw new IllegalStateException(
                        "İade tipli fatura GİB'e gönderilemez: iade edilen orijinal fatura seçilmemiş. "
                        + "Faturayı düzenleyip 'İade Edilen Fatura' alanını doldurun.");
            }
            Invoice original = invoiceRepository.findById(invoice.getOriginalInvoiceId()).orElseThrow(
                    () -> new IllegalStateException("İade edilen orijinal fatura bulunamadı: id=" + invoice.getOriginalInvoiceId()));
            returnedInvoiceSerialId = original.getGibInvoiceNumber() != null
                    ? original.getGibInvoiceNumber()
                    : UblXmlBuilder.gibInvoiceSerialId(original.getInvoiceNumber(), original.getInvoiceDate());
            returnedInvoiceDate = original.getInvoiceDate();
        }

        Company seller = companyRepository
                .findById(invoice.getCompanyId())
                .orElseThrow(() -> new IllegalStateException("Şirket kaydi bulunamadı: id=" + invoice.getCompanyId()));
        Customer customer = invoice.getCustomerId() == null ? null : customerRepository.findById(invoice.getCustomerId()).orElse(null);

        // bkz. GIB_GONDERIM_DENETIM_RAPORU.md BULGA-4 - Uyumsoft geçersiz VKN/TCKN'yi anlaşılmaz
        // "lütfen fatura alıcısını en az iki karakter olarak belirtiniz" hatasıyla reddediyor;
        // entegratöre gitmeden ÖNCE MOD-11/VKN sağlama basamağı yerelde doğrulanır, net Türkçe
        // hata `efaturaSendError`'a yazılıp (istisna FIRLATILMADAN, mevcut ilkeyle AYNI) erken
        // dönülür - hem gereksiz round-trip hem kafa karıştırıcı hata mesajı önlenir.
        if (customer != null && customer.getTaxNumber() != null) {
            String tn = customer.getTaxNumber().trim();
            if ((tn.matches("\\d{10}") || tn.matches("\\d{11}")) && !TcknValidator.isValidTcknOrVkn(tn)) {
                invoice.setEfaturaSendError(
                        "Alıcının VKN/TCKN'si (" + tn + ") geçersiz (sağlama/kontrol hanesi hatalı). "
                        + "GİB'e gönderilmeden önce müşteri kartındaki VKN/TCKN'yi düzeltin.");
                Invoice savedInvalid = invoiceRepository.save(invoice);
                // bkz. metodun sonundaki AYNI satır - controller'daki mapper transaction DIŞINDA
                // invoice.getItems()'ı okuyor, erken dönüşte de initialize edilmezse
                // LazyInitializationException (500 "Beklenmeyen bir sunucu hatası") fırlar.
                Hibernate.initialize(savedInvalid.getItems());
                return savedInvalid;
            }
        }

        PartyAddress billing = invoice.getBillingAddressId() == null
                ? null
                : partyAddressRepository
                        .findByIdAndCompanyIdAndIsDeletedFalse(invoice.getBillingAddressId(), invoice.getCompanyId())
                        .orElse(null);

        // bkz. PROGRESS madde 153 - GİB UBL-TR: satıcı (kendi firmamız) + il/ilçe/posta/iletişim + IBAN.
        UblXmlBuilder.Party sellerParty = new UblXmlBuilder.Party(
                seller.getTaxNumber(), seller.getName(), seller.getTaxOffice(), seller.getAddress(),
                // bkz. madde 159 (V165) - öncesinde hardcoded "Türkiye" idi.
                seller.getCountry(), seller.getCity(), seller.getDistrict(),
                seller.getPostalCode(), seller.getPhone(), seller.getFax(), seller.getEmail(), seller.getWebsite());
        UblXmlBuilder.Party customerParty = new UblXmlBuilder.Party(
                customer == null ? null : customer.getTaxNumber(),
                customer == null ? null : customer.getCompanyName(),
                customer == null ? null : customer.getTaxOffice(),
                billing == null ? null : billing.getFullAddress(),
                billing != null && billing.getCountry() != null ? billing.getCountry() : "Türkiye",
                billing == null ? null : billing.getCity(),
                billing == null ? null : billing.getDistrict(),
                billing == null ? null : billing.getPostalCode(),
                customer == null ? null : customer.getPhone(),
                null,
                customer == null ? null : customer.getEmail(),
                null);

        Map<Long, Product> productsById = new HashMap<>();
        for (InvoiceItem item : invoice.getItems()) {
            if (item.getProductId() != null && !productsById.containsKey(item.getProductId())) {
                productRepository.findById(item.getProductId()).ifPresent(p -> productsById.put(p.getId(), p));
            }
        }
        List<UblXmlBuilder.Line> lines = new ArrayList<>();
        for (InvoiceItem item : invoice.getItems()) {
            Product product = productsById.get(item.getProductId());
            PricingCalculator.LineTotals totals = PricingCalculator.computeLine(
                    item.getQuantity(), item.getUnitPrice(), item.getDiscount1(), item.getDiscount2(),
                    item.getDiscountAmount(), item.getVatRate(),
                    item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier());
            BigDecimal lineDiscount = PricingCalculator.computeLine(
                    item.getQuantity(), item.getUnitPrice(), BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, item.getVatRate(),
                    item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier())
                    .net().subtract(totals.net());
            lines.add(new UblXmlBuilder.Line(
                    product == null ? null : product.getStockCode(),
                    product == null ? null : product.getProductName(),
                    product == null ? null : unitService.eInvoiceUnit(invoice.getCompanyId(), product.getUnit()),
                    item.getQuantity(), item.getUnitPrice(), totals.net(), item.getVatRate(), totals.vat(),
                    lineDiscount.signum() > 0 ? lineDiscount : BigDecimal.ZERO,
                    item.getWithholdingCode(), item.getWithholdingNumerator(), item.getWithholdingDenominator(),
                    item.getWithholdingTaxAmount(),
                    item.getTaxExemptionReasonCode(), null, item.getGtipCode(), item.getOriginCountry()));
        }

        String uuid = invoice.getEfaturaUuid() != null ? invoice.getEfaturaUuid() : UblXmlBuilder.newUuid();
        String xml = ublXmlBuilder.buildInvoiceXml(new UblXmlBuilder.InvoiceUbl(
                invoice.getInvoiceNumber(), uuid, invoice.getInvoiceDate(),
                invoice.getInvoiceType() == null ? "SATIS" : invoice.getInvoiceType(),
                invoice.getInvoiceProfile(), invoice.getCurrency(),
                invoice.getExchangeRate(),
                sellerParty, customerParty, lines,
                invoice.getNetTotal(), invoice.getVatTotal(), invoice.getGrandTotal(),
                invoice.getWithholdingTaxTotal(), invoice.getHeaderDiscountAmount(),
                invoice.getPaymentMeansCode(), invoice.getDueDate(), seller.getIban(),
                ublDelivery(invoice), ublInternetSales(invoice),
                invoice.getOrderNumber(), null, invoice.getWaybillNumber(), invoice.getWaybillDate(),
                invoice.getNotes(),
                invoice.getSpecialTaxTotal(), invoice.getAccommodationTaxAmount(),
                returnedInvoiceSerialId, returnedInvoiceDate));

        EInvoiceIntegratorClient.IntegratorSendResult result = eInvoiceIntegratorClient.send(
                invoice.getCompanyId(), EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE,
                invoice.getInvoiceProfile(), xml);

        invoice.setEfaturaUuid(uuid);
        invoice.setEfaturaSentAt(LocalDateTime.now());
        if (result.success()) {
            invoice.setEfaturaStatus(EfaturaStatus.PENDING);
            invoice.setEfaturaSendError(null);
            invoice.setEfaturaProvider(
                    eInvoiceIntegratorClient.activeProviderCode(invoice.getCompanyId()));
            // bkz. PROGRESS madde 153 — GİB Şematron uyumlu kanonik seri no (XML'e yazılan ile AYNI);
            // yalnız BAŞARILI gönderimde yazılır (reddedilen faturada "GİB Fatura No" gösterilmesi
            // kullanıcıyı belge GİB'e ulaşmış gibi yanıltıyordu).
            invoice.setGibInvoiceNumber(
                    UblXmlBuilder.gibInvoiceSerialId(invoice.getInvoiceNumber(), invoice.getInvoiceDate()));
        } else {
            invoice.setEfaturaSendError(result.errorMessage());
        }
        // bkz. "Tüm e-Dönüşüm Modülleri" 1 - zengin entegrasyon detayı (ADDITIVE, statü yine efaturaStatus'ta)
        eDocumentDetailService.recordSend(invoice.getCompanyId(),
                com.serp.domain.edocument.EDocumentType.SALES_INVOICE, invoice.getId(),
                invoice.getInvoiceProfile(), eInvoiceIntegratorClient.activeProviderCode(invoice.getCompanyId()),
                uuid, xml, result);
        Invoice saved = invoiceRepository.save(invoice);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3/4 - "CEVAP_BEKLENIYOR: [Sorgula]":
     * entegratörden faturanın GERÇEK son durumunu çeker (GET .../status); ACCEPTED ise {@link
     * #confirmEfatura}, REJECTED ise {@link #rejectEfatura} çağrılır (Yevmiye Fişi/ters kayıt
     * mantığı DEĞİŞMEDEN, tek fark tetikleyicinin manuel simülasyon değil gerçek sorgu olması).
     * PENDING dönerse (entegratör hâlâ karar vermedi) hiçbir şey değişmeden fatura döner. */
    @Transactional
    public Invoice sorgula(Long invoiceId, Long userId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + invoiceId));
        if (invoice.getEfaturaStatus() != EfaturaStatus.PENDING) {
            throw new IllegalStateException("Sadece Cevap Bekleniyor (PENDING) durumundaki fatura sorgulanabilir: id=" + invoiceId);
        }
        String queryId = eDocumentDetailService.queryIdentifier(invoice.getCompanyId(),
                com.serp.domain.edocument.EDocumentType.SALES_INVOICE, invoiceId, invoice.getEfaturaUuid());
        EInvoiceIntegratorClient.IntegratorQueryResult result = eInvoiceIntegratorClient.query(
                invoice.getCompanyId(), EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE, queryId);
        if (!result.success()) {
            throw new BusinessRuleViolationException("Fatura sorgulanamadı: " + result.errorMessage());
        }
        // bkz. "Tüm e-Dönüşüm Modülleri" 2.B - GİB kodu + zarf bilgisi kaydedilir; sonuç ACCEPTED
        // ise resmi çıktı (imzalı XML + XSLT HTML) çekilip saklanır.
        eDocumentDetailService.recordQuery(invoice.getCompanyId(),
                com.serp.domain.edocument.EDocumentType.SALES_INVOICE, invoiceId, result);
        if ("ACCEPTED".equals(result.status())) {
            eDocumentDetailService.attachOfficialOutput(invoice.getCompanyId(),
                    com.serp.domain.edocument.EDocumentType.SALES_INVOICE, invoiceId,
                    eInvoiceIntegratorClient.fetchOfficialOutput(invoice.getCompanyId(),
                            EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE, queryId));
        }
        return switch (result.status()) {
            case "ACCEPTED" -> confirmEfatura(invoiceId, userId);
            case "REJECTED" -> rejectEfatura(invoiceId, userId);
            case "PENDING" -> invoice;
            default -> throw new BusinessRuleViolationException("Entegratörden bilinmeyen durum döndü: " + result.status());
        };
    }

    /** bkz. GÖREV bölüm 7.B.3 (madde 46) - "Fatura 'Onaylandı' Olduğu AN": Yevmiye Fişi
     * BURADA (GİB onay simülasyonunda) kesilir; efaturaStatus PENDING -&gt; CONFIRMED. */
    @Transactional
    public Invoice confirmEfatura(Long invoiceId, Long confirmedByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + invoiceId));
        if (invoice.getEfaturaStatus() != EfaturaStatus.PENDING) {
            throw new IllegalStateException(
                    "Sadece Onay Bekliyor (PENDING) durumundaki fatura GİB'de onaylanabilir: id=" + invoiceId);
        }

        // bkz. PROGRESS madde 131 (test.md LOGIC-03) - SALES_INV_JOURNAL_MOMENT=ON_APPROVE ise
        // yevmiye fişi zaten approve()'da kesildi; burada TEKRAR kesilmez (yardımcı defter =
        // büyük defter penceresi kapanmış olur).
        postApprovalJournalOnce(invoice, confirmedByUserId);

        invoice.setEfaturaStatus(EfaturaStatus.CONFIRMED);
        invoiceRepository.save(invoice);
        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    /**
     * bkz. PROGRESS madde 131 (test.md LOGIC-03) - Satış Faturası tahakkuk yevmiyesini (600/391/120)
     * kesip iskonto reklasifikasyonunu uygular. Bu fatura için zaten bir SALES_INVOICE_APPROVED
     * fişi varsa (ON_APPROVE momentinde approve() kesmiş) hiçbir şey yapmaz - idempotent.
     * Eşleşen aktif kural yoksa {@code @Transactional} rollback → 409 (madde 130 BUG-C-006).
     */
    private void postApprovalJournalOnce(Invoice invoice, Long userId) {
        boolean alreadyPosted = journalEntryRepository
                .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                        invoice.getCompanyId(), PostingEventType.SALES_INVOICE_APPROVED, invoice.getId())
                .isPresent();
        if (alreadyPosted) {
            return;
        }
        Map<String, Object> extraFields = new HashMap<>();
        if (invoice.getPaymentType() != null) {
            extraFields.put("payment_type", invoice.getPaymentType().name());
        }
        // bkz. PROGRESS madde 132 FAZ A - istisna faturası yevmiye kuralı koşulu.
        if (invoice.getInvoiceType() != null) {
            extraFields.put("invoice_type", invoice.getInvoiceType());
        }
        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.SALES_INVOICE_APPROVED)
                .source(invoice.getSource())
                .sourceDocumentId(invoice.getId())
                .netTotal(invoice.getNetTotal())
                .vatTotal(invoice.getVatTotal())
                .grandTotal(invoice.getGrandTotal())
                .withholdingVatTotal(invoice.getWithholdingTaxTotal())
                .vatBreakdown(vatBreakdownOf(invoice))
                .productAccountBreakdown(productAccountBreakdownOf(invoice))
                .currency(invoice.getCurrency())
                .partyType(com.serp.domain.common.PartyType.CUSTOMER)
                .partyId(invoice.getCustomerId())
                .entryDate(invoice.getInvoiceDate())
                .createdBy(userId)
                .description("Satış Faturası")
                .extraFields(extraFields)
                .build();
        journalPostingService.postOrWarn(context).ifPresentOrElse(
                entry -> pricingAccountingBridge.reclassifySalesDiscountsOnApproval(entry, invoice),
                () -> {
                    throw new BusinessRuleViolationException(
                            "Satış Faturası onaylanamadı: bu fatura için yevmiye kaydı oluşturulamadı"
                                    + " (tanımlı bir kayıt şablonu yok). Sistem yöneticinizle görüşün.");
                });
        postCogs(invoice, userId);
        postPromotionalGiftCogs(invoice, userId);
        postSpecialTax(invoice, userId, false);
    }

    /** bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV/konaklama vergisi
     * reklasifikasyonu (600.01 → 360.05/360.06). {@code cancelled=true} ise ters kayıt. */
    private void postSpecialTax(Invoice invoice, Long userId, boolean cancelled) {
        BigDecimal otv = nzTax(invoice.getSpecialTaxTotal());
        BigDecimal acc = nzTax(invoice.getAccommodationTaxAmount());
        if (otv.signum() <= 0 && acc.signum() <= 0) {
            return;
        }
        // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV Hesap Yönlendirmesi - eskiden TEK bir `otv`
        // sayısı 360.05'e yığılıyordu; artık kalemler HANGİ Özel Vergi Tanımı'ndan geldiğine göre
        // gruplanıp SpecialTaxAccountRouter'a bir kırılım olarak geçirilir (kırılım boşsa/tanımsız
        // kalemse davranış AYNEN eski gibi tek 360.05'e düşer - tam geriye uyumlu).
        List<com.serp.engine.SpecialTaxBreakdownLine> perLine = invoice.getItems().stream()
                .map(it -> new com.serp.engine.SpecialTaxBreakdownLine(it.getSpecialTaxCode(), it.getSpecialTaxAmount()))
                .toList();
        List<com.serp.engine.SpecialTaxBreakdownLine> breakdown = com.serp.engine.SpecialTaxBreakdownLine.group(perLine);
        PostingContext ctx = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(cancelled ? PostingEventType.SPECIAL_TAX_CANCELLED : PostingEventType.SPECIAL_TAX_POSTED)
                .sourceDocumentId(invoice.getId())
                .grandTotal(otv.add(acc))
                .specialTaxTotal(otv)
                .specialTaxBreakdown(breakdown)
                .accommodationTaxTotal(acc)
                .currency(invoice.getCurrency())
                .fxRateDate(invoice.getInvoiceDate())
                .entryDate(cancelled ? java.time.LocalDate.now() : invoice.getInvoiceDate())
                .createdBy(userId)
                .description((cancelled ? "İptal - " : "") + "Özel Vergiler (ÖTV/Konaklama) - Fatura " + invoice.getInvoiceNumber())
                .build();
        journalPostingService.postOrWarn(ctx);
    }

    private static BigDecimal nzTax(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - Satılan Malın Maliyeti fişi (621.01
     * borç / 153.01 alacak); maliyet satır snapshot'larından (StockCostService motoru) toplanır.
     * Kural yoksa/sıfırsa sessizce atlanır (defter kirlenmez). */
    private void postCogs(Invoice invoice, Long userId) {
        // bkz. PROGRESS madde 143 FAZ 4 - bedelsiz (hediye) kalemler bu fişten HARİÇ; maliyetleri
        // ayrı bir fişle 631'e (pazarlama gideri) atılır (bkz. postPromotionalGiftCogs).
        BigDecimal costTotal = invoice.getItems().stream()
                .filter(it -> !Boolean.TRUE.equals(it.getIsPromotionalGift()))
                .filter(it -> it.getUnitCost() != null && it.getUnitCost().signum() > 0)
                .map(it -> baseUnitQuantity(it).multiply(it.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        if (costTotal.signum() <= 0) {
            return;
        }
        PostingContext cogs = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.COGS_POSTED)
                .sourceDocumentId(invoice.getId())
                .costTotal(costTotal)
                // bkz. test.md BUG-0002 - 153.xx KDV oranı bazlı alt hesap kırılımı.
                .vatBreakdown(cogsBreakdownOf(invoice, false))
                .productAccountBreakdown(productCogsBreakdownOf(invoice, false))
                .entryDate(invoice.getInvoiceDate())
                .createdBy(userId)
                .description("Satılan Malın Maliyeti - Fatura " + invoice.getInvoiceNumber())
                .build();
        journalPostingService.postOrWarn(cogs);
    }

    /** bkz. test.md BUG-0001 - fatura iptalinde COGS fişinin BİREBİR tersi (COGS_CANCELLED:
     * {VAT_SUBACCOUNT_153} BORÇ / 621.01 ALACAK). Onay COGS'u hiç kesilmediyse (cost 0)
     * sessizce atlanır. */
    private void postCogsReversal(Invoice invoice, Long userId) {
        BigDecimal costTotal = invoice.getItems().stream()
                .filter(it -> !Boolean.TRUE.equals(it.getIsPromotionalGift()))
                .filter(it -> it.getUnitCost() != null && it.getUnitCost().signum() > 0)
                .map(it -> baseUnitQuantity(it).multiply(it.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        if (costTotal.signum() <= 0) {
            return;
        }
        journalPostingService.postOrWarn(PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.COGS_CANCELLED)
                .sourceDocumentId(invoice.getId())
                .costTotal(costTotal)
                .vatBreakdown(cogsBreakdownOf(invoice, false))
                .productAccountBreakdown(productCogsBreakdownOf(invoice, false))
                .entryDate(java.time.LocalDate.now())
                .fxRateDate(invoice.getInvoiceDate())
                .currency(invoice.getCurrency())
                .createdBy(userId)
                .description("İptal - Satılan Malın Maliyeti - Fatura " + invoice.getInvoiceNumber())
                .build());
    }

    /** bkz. test.md BUG-0001 - hediye ürün maliyeti fişinin iptalde ters kaydı. */
    private void postPromotionalGiftCogsReversal(Invoice invoice, Long userId) {
        BigDecimal giftCost = invoice.getItems().stream()
                .filter(it -> Boolean.TRUE.equals(it.getIsPromotionalGift()))
                .filter(it -> it.getUnitCost() != null && it.getUnitCost().signum() > 0)
                .map(it -> baseUnitQuantity(it).multiply(it.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        if (giftCost.signum() <= 0) {
            return;
        }
        journalPostingService.postOrWarn(PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.PROMO_GIFT_COGS_CANCELLED)
                .sourceDocumentId(invoice.getId())
                .costTotal(giftCost)
                .vatBreakdown(cogsBreakdownOf(invoice, true))
                .entryDate(java.time.LocalDate.now())
                .fxRateDate(invoice.getInvoiceDate())
                .currency(invoice.getCurrency())
                .createdBy(userId)
                .description("İptal - Kampanya Hediye Ürün Maliyeti - Fatura " + invoice.getInvoiceNumber())
                .build());
    }

    /** bkz. PROGRESS madde 143 FAZ 4 (ADIM 4) - kampanya bedelsiz (hediye) ürünlerinin maliyeti:
     * 631.01 PAZARLAMA SATIŞ DAĞITIM GİDERLERİ (Borç) / 153.01 TİCARİ MALLAR (Alacak); tutar
     * hediye kalemlerinin {@code unitCost} snapshot'ı × miktar. Kural yoksa/sıfırsa sessizce atlanır. */
    private void postPromotionalGiftCogs(Invoice invoice, Long userId) {
        BigDecimal giftCost = invoice.getItems().stream()
                .filter(it -> Boolean.TRUE.equals(it.getIsPromotionalGift()))
                .filter(it -> it.getUnitCost() != null && it.getUnitCost().signum() > 0)
                .map(it -> baseUnitQuantity(it).multiply(it.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        if (giftCost.signum() <= 0) {
            return;
        }
        PostingContext ctx = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.PROMO_GIFT_COGS_POSTED)
                .sourceDocumentId(invoice.getId())
                .costTotal(giftCost)
                // bkz. test.md BUG-0002 - 153.xx KDV oranı bazlı alt hesap kırılımı.
                .vatBreakdown(cogsBreakdownOf(invoice, true))
                .entryDate(invoice.getInvoiceDate())
                .createdBy(userId)
                .description("Kampanya Hediye Ürün Maliyeti - Fatura " + invoice.getInvoiceNumber())
                .build();
        journalPostingService.postOrWarn(ctx);
    }

    /** bkz. GÖREV bölüm 7.B.3 (madde 46) - "Fatura 'Reddedildi' Olduğu AN": Yevmiye Fişi
     * kesilmez (hiç kesilmemişti); iş onayının stok/cari/tahsilat etkisi ters kayıtla geri
     * alınır ve fatura DRAFT'a (Taslak) döner - bu sayede mevcut "yalnızca DRAFT
     * düzenlenebilir/silinebilir" guard'ı (bkz. SalesInvoiceController) otomatik olarak
     * doğru davranışı verir, ayrı bir guard eklemeye gerek YOKTUR. */
    @Transactional
    public Invoice rejectEfatura(Long invoiceId, Long rejectedByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + invoiceId));
        if (invoice.getEfaturaStatus() != EfaturaStatus.PENDING) {
            throw new IllegalStateException(
                    "Sadece Onay Bekliyor (PENDING) durumundaki fatura reddedilebilir: id=" + invoiceId);
        }

        // GİB reddi de onay yevmiyesinin tersini gerektirir: onay anında (SALES_INV_JOURNAL_MOMENT=
        // ON_APPROVE, varsayılan) fiş zaten kesilmişse stok/cari geri alınırken defter kayıtları
        // orada kalırsa mizan ile yardımcı defter (cari) ayrışır - cancelBeforeGibSend ile AYNI storno.
        boolean hasApprovalEntry = journalEntryRepository
                .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                        invoice.getCompanyId(), PostingEventType.SALES_INVOICE_APPROVED, invoice.getId())
                .isPresent();
        reverseBusinessEffects(invoice);
        if (hasApprovalEntry) {
            postApprovalReversal(invoice, rejectedByUserId);
        }
        // bkz. canlı bulgu (kullanıcı) - GİB REDDETTİ bir faturaya bağlı Sipariş, #cancelApproved/
        // #cancelBeforeGibSend'in AKSİNE burada HİÇ serbest bırakılmıyordu: invoicedQuantity/
        // dispatchedQuantity #approve()'da zaten artırılmıştı (reject, approve()'dan SONRA gelen
        // efaturaStatus=PENDING'den geçer), reddedilince geri alınmazsa sipariş "TAMAMLANDI"da
        // sıkışıp kalır ve kullanıcı aynı siparişi yeni bir faturaya bağlayamaz.
        boolean fromDeliveryNote = !invoiceDeliveryNoteRepository.findByIdInvoiceId(invoiceId).isEmpty();
        orderFulfillmentService.onSalesInvoiceReversed(invoice, fromDeliveryNote, isOutboundStockDeferredToWms(invoice, fromDeliveryNote));

        // bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - "GIB_REDDEDILDI: [Hata Mesajı
        // Gör], [Kopyala/Yenile]" - artık KALICI/TERMİNAL bir durumdur (eskiden burada status
        // DRAFT'a SIFIRLANIYOR, fatura sessizce yeniden düzenlenebilir hale geliyordu - gerçek
        // e-Fatura akışında reddedilen bir UUID bir daha KULLANILAMAZ, düzeltme YENİ bir belge
        // gerektirir). `status` BİLİNÇLİ olarak DEĞİŞTİRİLMEZ (APPROVED'da kalır) - DRAFT-only
        // Düzenle/Sil guard'ı (SalesInvoiceController) bu sayede otomatik olarak REJECTED bir
        // faturayı da engeller; ileri akış yalnızca "Kopyala/Yenile" (onDuplicate, frontend).
        invoice.setEfaturaStatus(EfaturaStatus.REJECTED);
        invoiceRepository.save(invoice);
        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    private void recordCashCollection(Invoice invoice, Long approvedByUserId) {
        CashBankAccount account =
                cashBankAccountResolverService.resolveSalesCashAccount(invoice.getCompanyId(), invoice.getSource());

        Payment payment = new Payment();
        payment.setCompanyId(invoice.getCompanyId());
        payment.setPaymentType(FinancePaymentType.TAHSILAT);
        payment.setPartyType(PartyType.CUSTOMER);
        payment.setPartyId(invoice.getCustomerId());
        payment.setCashBankAccountId(account.getId());
        // bkz. AUDIT_REPORT.md bulgu 1.1 - peşin (CASH) faturalarda kasa/banka bakiyesi de
        // TL karşılığıyla güncellenir (ham/dövizli tutar DEĞİL).
        BigDecimal tlAmount = tlEquivalent(invoice);
        payment.setAmount(tlAmount);
        payment.setPartyAppliedAmount(tlAmount);
        payment.setPaymentDate(invoice.getInvoiceDate());
        payment.setMatchedInvoiceId(invoice.getId());
        payment.setCreatedBy(approvedByUserId);
        payment.setCreatedAt(LocalDateTime.now());
        // bkz. PROGRESS madde 131 (test.md BUG-04) - eskiden status/paymentNumber set edilmiyordu →
        // "yetim" kayıt (iptal edilemez, filtrelerde görünmez). Artık PaymentController ile tutarlı.
        payment.setStatus("ACTIVE");
        payment.setPaymentMethod("NAKIT");
        try {
            payment.setPaymentNumber(numeratorService.generate(invoice.getCompanyId(), NumeratorObjectType.PAYMENT, null));
        } catch (RuntimeException ignore) {
            // numaratör tanımlı değil - numarasız devam (PaymentController.generatePaymentNumber ile aynı davranış)
        }
        paymentRepository.save(payment);

        // bkz. PROGRESS madde 131 (test.md CODE-07) - atomik bakiye artışı.
        cashBankAccountRepository.applyBalanceDelta(account.getId(), tlAmount);
    }

    /** bkz. AUDIT_REPORT.md bulgu 1.1 - faturanın `currency` alanı TRY dışıysa fatura
     * TARİHİNDEKİ TCMB satış kuruyla TL karşılığını döner; TRY ise (veya kur tanımsızsa)
     * `grandTotal`'ı olduğu gibi döner - geriye dönük tam uyumlu. */
    private BigDecimal tlEquivalent(Invoice invoice) {
        if (invoice.getCurrency() == null || "TRY".equalsIgnoreCase(invoice.getCurrency())) {
            return invoice.getGrandTotal();
        }
        BigDecimal rate = exchangeRateService.buyingRateInTry(invoice.getCompanyId(), invoice.getCurrency(), invoice.getInvoiceDate());
        return invoice.getGrandTotal().multiply(rate).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** bkz. GÖREV bölüm 11 (madde 63) - "Onaylandı / Gönderime Hazır" durumundaki (APPROVED +
     * efaturaStatus NONE, GİB'e HENÜZ hiç gönderilmemiş) bir faturanın "İptal Et" aksiyonu:
     * henüz kesilmiş bir Yevmiye Fişi OLMADIĞINDAN storno GEREKMEZ - {@link #rejectEfatura} ile
     * AYNI iş-onayı geri alma mantığını ({@link #reverseBusinessEffects}) kullanır, yalnızca
     * hedef statü DRAFT değil CANCELLED'dır (fatura tamamen iptal edilir, yeniden düzenlenemez -
     * "Reddet" ile KARIŞTIRILMASIN, o Taslak'a DÖNER). */
    @Transactional
    public Invoice cancelBeforeGibSend(Long invoiceId, Long cancelledByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + invoiceId));
        if (invoice.getStatus() != DocumentStatus.APPROVED || invoice.getEfaturaStatus() != EfaturaStatus.NONE) {
            throw new IllegalStateException(
                    "Sadece GİB'e henüz gönderilmemiş (Onaylandı/Gönderime Hazır) fatura bu şekilde iptal edilebilir: id=" + invoiceId);
        }
        // bkz. test.md BUG-0001 - iç onay (/approve) fatura GİB'e gönderilmemiş olsa bile GL'ye
        // YAZAR (SALES_INVOICE_APPROVED + COGS). Eskiden bu javadoc "henüz yevmiye kesilmedi"
        // varsayıyordu (satın alma modelinden kopya) ve storno HİÇ kesmiyordu → mizan/KDV/cari
        // kalıcı bozuluyordu. Artık bir onay fişi varsa cancelApproved ile AYNI storno kesilir.
        boolean hasApprovalEntry = journalEntryRepository
                .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                        invoice.getCompanyId(), PostingEventType.SALES_INVOICE_APPROVED, invoice.getId())
                .isPresent();

        reverseBusinessEffects(invoice);
        // bkz. PROGRESS madde 116 - bağlı Satış Siparişi karşılanma sayaçları geri alınır.
        boolean fromDeliveryNote = !invoiceDeliveryNoteRepository.findByIdInvoiceId(invoiceId).isEmpty();
        orderFulfillmentService.onSalesInvoiceReversed(invoice, fromDeliveryNote, isOutboundStockDeferredToWms(invoice, fromDeliveryNote));
        invoice.setStatus(DocumentStatus.CANCELLED);
        closePaymentStatusOnCancel(invoice);
        Invoice saved = invoiceRepository.save(invoice);
        // bkz. PROGRESS madde 143 FAZ 3 - onayda artırılan kampanya kullanım sayacı iptalde geri alınır.
        adjustCampaignUsage(invoice, -1);
        if (hasApprovalEntry) {
            postApprovalReversal(invoice, cancelledByUserId);
        }
        // bkz. izole ortamda bulunup düzeltilen gerçek hata - cancelApproved()'ın AKSİNE bu
        // metod items'i initialize ETMİYORDU, controller'ın (transaction dışındaki) toDto()
        // çağrısı LazyInitializationException ile patlıyordu.
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. GÖREV bölüm 3 (V48) - iptal edilen bir faturanın gerçek/tahsil edilecek bir
     * borcu MATEMATİKSEL OLARAK KALMAZ (cari bakiye zaten ters kayıtla sıfırlanır); bu yüzden
     * iptalde doğrudan KAPALI/0'a set edilir - artık APPROVED olmadığından {@link
     * InvoicePaymentStatusService}'in normal FIFO taraması bu satırı zaten KAPSAMAZ. */
    private void closePaymentStatusOnCancel(Invoice invoice) {
        invoice.setPaymentStatus(InvoicePaymentStatusService.KAPALI);
        invoice.setRemainingBalance(BigDecimal.ZERO);
    }

    /**
     * bkz. PROGRESS.md madde 39 - Onaylanmis (resmi) bir faturanin GiB Iptal/Itiraz akisi:
     * stok otomatik olarak ters kayitla (FATURA_IPTAL) geri deponaya eklenir, musteri cari
     * bakiyesi dusurulur ve orijinal yevmiye kaydinin BIREBIR tersi (SALES_INVOICE_CANCELLED
     * posting_rule'i, bkz. V18) islenir - DeliveryNoteService.cancel() ile ayni "otomatik ters
     * kayit, manuel duzeltme gerekmez" desenini izler (serp-spec.md ilke #10).
     * bkz. GÖREV bölüm 7.B.3 (madde 46) - artik yalnizca CONFIRMED (GİB onaylanmis, gercek bir
     * Yevmiye Fisi kesilmis) faturalar icin izinlidir - PENDING bir fatura REJECT akisindan gecer.
     */
    @Transactional
    public Invoice cancelApproved(Long invoiceId, Long cancelledByUserId) {
        Invoice invoice = invoiceRepository
                .findById(invoiceId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + invoiceId));
        if (invoice.getStatus() != DocumentStatus.APPROVED) {
            throw new IllegalStateException("Sadece APPROVED durumundaki fatura iptal edilebilir: id=" + invoiceId);
        }
        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-UI-050]) - SALES_INV_CANCEL_POLICY koda bağlandı:
        // DRAFT_DELETE_ONLY politikasında onaylanmış fatura storno ile de iptal edilemez.
        String cancelPolicy = systemParameterService.getString(invoice.getCompanyId(), "SALES_INV_CANCEL_POLICY", "REVERSAL_ENTRY");
        if ("DRAFT_DELETE_ONLY".equalsIgnoreCase(cancelPolicy)) {
            throw new BusinessRuleViolationException(
                    "Şirket ayarı (Fatura İptal Politikası = Sadece Taslak Silme) onaylanmış faturanın iptaline izin vermiyor.");
        }
        if (invoice.getEfaturaStatus() != EfaturaStatus.CONFIRMED) {
            throw new IllegalStateException(
                    "Sadece GİB Onaylandı (CONFIRMED) durumundaki fatura iptal edilebilir: id=" + invoiceId);
        }

        int earsivCancelDays = legalRateService.integer(invoice.getCompanyId(), "LEGAL_EARSIV_CANCEL_DAYS", null);
        // e-Arşiv faturada iptal, düzenleme tarihinden itibaren 7 gün içinde yapılabilir (GİB e-Arşiv İptal/İtiraz Kılavuzu); sonrası iade faturasıyla düzeltilir.
        if (invoice.getInvoiceProfile() != null && invoice.getInvoiceProfile().toUpperCase().contains("ARSIV")
                && invoice.getInvoiceDate() != null && invoice.getInvoiceDate().isBefore(java.time.LocalDate.now().minusDays(earsivCancelDays))) {
            throw new BusinessRuleViolationException("e-Arşiv fatura " + earsivCancelDays + " günden sonra iptal edilemez; iade faturası düzenleyin.");
        }

        boolean fromDeliveryNote = !invoiceDeliveryNoteRepository.findByIdInvoiceId(invoiceId).isEmpty();
        reverseBusinessEffects(invoice);
        // bkz. PROGRESS madde 116 - bağlı Satış Siparişi karşılanma sayaçları geri alınır.
        orderFulfillmentService.onSalesInvoiceReversed(invoice, fromDeliveryNote, isOutboundStockDeferredToWms(invoice, fromDeliveryNote));

        invoice.setStatus(DocumentStatus.CANCELLED);
        closePaymentStatusOnCancel(invoice);
        invoiceRepository.save(invoice);
        // bkz. PROGRESS madde 143 FAZ 3 - onayda artırılan kampanya kullanım sayacı iptalde geri alınır.
        adjustCampaignUsage(invoice, -1);

        postApprovalReversal(invoice, cancelledByUserId);

        Hibernate.initialize(invoice.getItems());
        return invoice;
    }

    /**
     * bkz. test.md BUG-0001 - onaylı bir satış faturasının iptalinde GL'nin TAM tersi. Hem
     * {@link #cancelApproved} (GİB-onaylı) hem {@link #cancelBeforeGibSend} (GİB'e gönderilmemiş
     * ama iç onayda GL'ye YAZMIŞ) bunu çağırır. Ters kaydeder:
     * <ul>
     *   <li>Gelir/KDV/Cari: {@code SALES_INVOICE_CANCELLED} posting_rule (600/391/120)</li>
     *   <li>İskonto: {@code reclassifySalesDiscountsOnCancellation} (611)</li>
     *   <li><b>STMM/COGS: {@code COGS_CANCELLED} / {@code PROMO_GIFT_COGS_CANCELLED} (621/631 ↔ 153.xx)</b></li>
     *   <li>ÖTV/Konaklama: {@code postSpecialTax(..., true)} (360.05/360.06)</li>
     * </ul>
     */
    private void postApprovalReversal(Invoice invoice, Long cancelledByUserId) {
        Map<String, Object> extraFields = new HashMap<>();
        if (invoice.getPaymentType() != null) {
            extraFields.put("payment_type", invoice.getPaymentType().name());
        }
        // bkz. PROGRESS madde 132 FAZ A - istisna faturası yevmiye kuralı koşulu.
        if (invoice.getInvoiceType() != null) {
            extraFields.put("invoice_type", invoice.getInvoiceType());
        }
        PostingContext context = PostingContext.builder()
                .companyId(invoice.getCompanyId())
                .eventType(PostingEventType.SALES_INVOICE_CANCELLED)
                .source(invoice.getSource())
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
                // bkz. AUDIT_REPORT.md v5 - JournalPostingService'in 120 satırına parti
                // damgalaması için (Muavin Defter/Cari Ekstre filtresi).
                .partyType(com.serp.domain.common.PartyType.CUSTOMER)
                .partyId(invoice.getCustomerId())
                .entryDate(java.time.LocalDate.now())
                // bkz. PROGRESS madde 131 (test.md LOGIC-06) - dövizli faturanın storno'su, onay
                // fişini TAM ters kaydeden bir kur kullansın diye FATURA TARİHİ kuruyla çevrilir
                // (fiş tarihi bugün kalır → dönem kilidi doğru).
                .fxRateDate(invoice.getInvoiceDate())
                .createdBy(cancelledByUserId)
                // bkz. GÖREV bölüm 2 - "Storno / İptal Prefix Kuralı": otomatik fiş resmi bir
                // belgenin iptal/ters kaydıysa açıklama "İptal - " ön ekiyle başlar.
                .description("İptal - Satış Faturası")
                .extraFields(extraFields)
                .build();
        // bkz. PROGRESS madde 130 (test.md BUG-C-006) - onay artık kuralsız geçemediğinden
        // burada kural DAİMA bulunur; yine de savunmacı olarak postOrWarn kullanılır ki eski
        // (madde 130 öncesi kesilmiş) kuralsız bir CONFIRMED fatura da iptal edilebilsin.
        com.serp.domain.accounting.JournalEntry reversalEntry =
                journalPostingService.postOrWarn(context).orElse(null);
        // bkz. PROGRESS madde 126 FAZ 7 (spec §8.1) - storno fişinde de iskonto reklasifikasyonu
        // (taraflar ters) uygulanır ki onay fişini tam olarak karşılasın.
        // Ters kayıt orijinal fişin BİREBİR aynası ise (reversalOfEntryId dolu - bkz. JournalPostingService#tryMirrorReversal)
        // orijinal fiş onayda zaten reklasifiye edilmiştir; ikinci kez reklasifiye edilmez (çift sayım olurdu).
        if (reversalEntry != null && reversalEntry.getReversalOfEntryId() == null) {
            pricingAccountingBridge.reclassifySalesDiscountsOnCancellation(reversalEntry, invoice);
        }

        // bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..."
        // master prompt bölüm 8/9 - Storno fişini ORİJİNAL onay fişine bağlar (reversalOfEntryId).
        if (reversalEntry != null) {
            journalEntryRepository
                    .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                            invoice.getCompanyId(), PostingEventType.SALES_INVOICE_APPROVED, invoice.getId())
                    .ifPresent(original -> {
                        reversalEntry.setReversalOfEntryId(original.getId());
                        journalEntryRepository.save(reversalEntry);
                    });
        }

        // bkz. test.md BUG-0001 - STMM/COGS fişinin de tersi (621/631 ↔ 153.xx).
        postCogsReversal(invoice, cancelledByUserId);
        postPromotionalGiftCogsReversal(invoice, cancelledByUserId);

        // bkz. PROGRESS madde 135 - ÖTV/konaklama reklasifikasyonunun ters kaydı.
        postSpecialTax(invoice, cancelledByUserId, true);
    }

    /** bkz. GÖREV bölüm 7 (madde 46) - {@link #rejectEfatura} ve {@link #cancelApproved}'in
     * PAYLAŞTIĞI iş-onayı geri alma mantığı (stok + cari bakiye + nakit tahsilat ters kaydı) -
     * ikisi de AYNI etkiyi geri alır, yalnızca Yevmiye Fişi ile ilgili adım (storno postalama)
     * farklıdır (reject hiç kesilmemiş bir fişi geri almaz, cancel gerçek bir stornoyu postalar). */
    private void reverseBusinessEffects(Invoice invoice) {
        var linkedDeliveryNotes = invoiceDeliveryNoteRepository.findByIdInvoiceId(invoice.getId());
        boolean fromDeliveryNote = !linkedDeliveryNotes.isEmpty();
        // bkz. #approve'daki AYNI karar - deferredToWms ise stok bu faturanın kendi FATURA_CIKIS
        // hareketiyle değil, ilişkili WMS Sevkiyat fişiyle azalmıştı (veya taslak hâlâ PENDING'se
        // hiç azalmamıştı); reversal da simetrik olarak WMS tarafına devredilir.
        var reverseWarehouse = wmsStagingGateService.findWarehouse(invoice.getCompanyId(), invoice.getWarehouseId());
        boolean deferredToWms = wmsStagingGateService.invoiceDeferred(reverseWarehouse, false, fromDeliveryNote);
        if (!fromDeliveryNote && !deferredToWms && !"POS".equals(String.valueOf(invoice.getSource())) && !wmsStagingGateService.invoiceSkipsStock(reverseWarehouse, false)) {
            for (InvoiceItem item : invoice.getItems()) {
                // bkz. PROGRESS madde 173 - Konsinye Sat kalemi iptalde depoya GERİ ALINMAZ (hiç
                // oradan çıkmamıştı) - kapatılan miktar konsinye bakiyesine geri eklenir (müşteride
                // yine bekliyor, satış geri alındı).
                if (Boolean.TRUE.equals(item.getIsConsignmentSettlement())) {
                    reverseConsignmentSettlement(invoice, item);
                    continue;
                }
                // bkz. PROGRESS madde 186 - canlı bulgu (bug-hunting fork'u): madde 185'in
                // ReturnService'te düzelttiği AYNI hata sınıfı burada da vardı - kit kalemi
                // iptalinde kit'in KENDİ (her zaman 0 olması gereken) stok alanına doğrudan giriş
                // yazılıyor, bileşenler asla geri yüklenmiyordu. KitComponentService.restoreInbound
                // (madde 185'in consumeOutbound simetriği) burada da AYNEN kullanılır.
                Product cancelledProduct = productRepository.findById(item.getProductId()).orElse(null);
                if (kitComponentService.isKit(cancelledProduct)) {
                    kitComponentService.restoreInbound(invoice.getCompanyId(), item.getProductId(), baseUnitQuantity(item),
                            invoice.getWarehouseId(), StockMovementType.FATURA_IPTAL, invoice.getId(), "SALES_INVOICE_CANCEL",
                            item.getId(), "SALES_INVOICE", item.getComponentSerialSelectionsJson());
                    continue;
                }
                stockMovementService.recordIn(
                        invoice.getCompanyId(),
                        item.getProductId(),
                        invoice.getWarehouseId(),
                        StockMovementType.FATURA_IPTAL,
                        invoice.getId(),
                        baseUnitQuantity(item),
                        returnCost(item, cancelledProduct));
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        invoice.getCompanyId(), invoice.getWarehouseId(), item.getProductId(), baseUnitQuantity(item));
                // bkz. PROGRESS madde 192 - canlı bulgu: kit-dışı (plain) lot/seri takipli kalemde
                // fatura iptali stockLotService'e HİÇ dokunmuyordu - madde 186 yalnızca KIT dalını
                // düzeltmişti, bu (çok daha sık kullanılan) düz kalem dalı hiç ele alınmamıştı.
                // current_stock doğru geri dönüyordu ama stock_lots kalıcı olarak bayat kalıyordu.
                // approve()'un issue() ile SİMETRİK: kalemde onay anında yazılan lotNo/serialNo(lar)/
                // expiryDate GERİ kullanılır (aynı fiziksel parti/birime geri yazılır).
                if (stockLotService.isTracked(cancelledProduct)) {
                    List<String> serials = parseSerialNumbers(item.getSerialNumbers());
                    if (!serials.isEmpty()) {
                        for (String serial : serials) {
                            stockLotService.receive(invoice.getCompanyId(), cancelledProduct, invoice.getWarehouseId(),
                                    BigDecimal.ONE, null, serial, null, item.getExpiryDate(), null);
                        }
                    } else if (item.getLotNo() != null || item.getSerialNo() != null) {
                        stockLotService.receive(invoice.getCompanyId(), cancelledProduct, invoice.getWarehouseId(),
                                baseUnitQuantity(item), item.getLotNo(), item.getSerialNo(), null, item.getExpiryDate(), null);
                    }
                }
            }
        } else if (deferredToWms) {
            wmsStagingGateService.cancelLinkedWmsDrafts(
                    invoice.getCompanyId(), DocumentChainService.SALES_INVOICE, invoice.getId());
        } else {
            // bkz. AUDIT_REPORT.md bulgu 1.2 - "İrsaliyeden Dönüştürülen Bir Fatura İptal
            // Edilince İrsaliye Kalıcı Olarak Askıda Kalıyor": stok zaten irsaliye ONAYINDA
            // (fiziksel sevkiyat anında) düşmüştü/arttı - o hâlâ GEÇERLİ (mal gerçekten
            // teslim edildi/alındı), bu yüzden burada TEKRAR dokunulmaz. Ama irsaliyenin
            // `status`u artık geçersiz bir (iptal edilmiş) faturaya işaret ediyordu ve
            // kullanıcının onu ne yeniden faturalandırmasına ne de iptal etmesine imkan
            // yoktu - kullanıcı talimatıyla artık OPEN'a döndürülüyor ki aynı sevkiyat
            // DOĞRU bir faturayla yeniden faturalandırılabilsin.
            // bkz. PROGRESS madde 162 FAZ 1 - artık DeliveryNoteInvoiceLinkService'in paylaşılan
            // (PurchaseInvoiceService#reactivateLinkedDeliveryNotes ile AYNI) tek kopyası çağrılır.
            linkedDeliveryNotes.forEach(link -> deliveryNoteInvoiceLinkService.reopenDeliveryNoteIfInvoiced(link.getId().getDeliveryNoteId()));
        }

        postConsignmentMemo(invoice, null, true);

        if (invoice.getCustomerId() != null) {
            Customer customer = customerRepository.findById(invoice.getCustomerId()).orElse(null);
            if (customer != null) {
                customer.setBalance(nz(customer.getBalance()).subtract(tlEquivalent(invoice)));
                customerRepository.save(customer);
            }
        }

        if (invoice.getPaymentType() == PaymentType.CASH) {
            CashBankAccount account =
                    cashBankAccountResolverService.resolveSalesCashAccount(invoice.getCompanyId(), invoice.getSource());
            // bkz. PROGRESS madde 131 (test.md CODE-07) - atomik bakiye azaltımı.
            cashBankAccountRepository.applyBalanceDelta(account.getId(), tlEquivalent(invoice).negate());

            // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu 1.1 - "Hayalet Tahsilat Kaydı": kasa/banka
            // bakiyesi yukarıda ters kaydedilse de, {@link #recordCashCollection}'ın yarattığı
            // `Payment` (TAHSILAT) satırı eskiden HİÇ dokunulmadan "ACTIVE" kalıyordu - hem gerçekte
            // artık geçersiz bir tahsilatı geçerliymiş gibi gösteriyor, hem de fatura tekrar
            // onaylanırsa (reject -> düzelt -> approve döngüsü) İKİNCİ bir Payment satırı daha
            // yaratılmasına (çift sayıma) yol açıyordu. `PaymentController.cancel()` ile AYNI,
            // doğru desen (status="CANCELLED") burada da uygulanır - gerçek bir DB yazması
            // gerekmez (Payment.reversalOfPaymentId burada set edilmez çünkü ayrı bir storno
            // Payment satırı YARATILMAZ, orijinal doğrudan iptal edilir - bu tahsilat zaten
            // Yevmiye Fişi'ne bağlı değildi, bkz. recordCashCollection yorumu).
            paymentRepository
                    .findByCompanyIdAndMatchedInvoiceIdAndStatus(invoice.getCompanyId(), invoice.getId(), "ACTIVE")
                    .forEach(payment -> {
                        payment.setStatus("CANCELLED");
                        paymentRepository.save(payment);
                    });
        }
    }

    /** bkz. PROGRESS madde 173 - "Konsinye Sat" akışıyla işaretlenmiş bir kalemi kapatır: gerçek
     * depo stoğuna DOKUNULMAZ (mal zaten CONSIGNMENT sevkinde depodan çıkmıştı,
     * {@code StockVoucherService#applyOut}), yalnızca {@code ConsignmentBalance.qtyOnHand}
     * kapatılan miktar kadar düşer. Maliyet, ConsignmentBalance'ın hangi spesifik sevkiyattan
     * geldiğini izlemediğinden (tek toplam bakiye - lot/parti bazlı değil) GERÇEK sevk anındaki
     * maliyete birebir geri dönülemiyor - en isabetli yaklaşıklık olarak ürünün GÜNCEL hareketli
     * ortalama maliyeti (yoksa alış fiyatı) kullanılır (madde 168/170'teki AYNI yaklaşıklık ilkesi). */
    private void settleConsignmentItem(Invoice invoice, InvoiceItem item) {
        BigDecimal need = baseUnitQuantity(item);
        Product product = productRepository.findById(item.getProductId()).orElse(null);
        String productName = product != null ? product.getProductName() : ("Ürün #" + item.getProductId());
        var balance = consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(
                        invoice.getCompanyId(), "OUT", "CUSTOMER", invoice.getCustomerId(), item.getProductId())
                .orElse(null);
        BigDecimal available = balance == null ? BigDecimal.ZERO : nz(balance.getQtyOnHand());
        if (balance == null || available.compareTo(need) < 0) {
            throw new BusinessRuleViolationException(
                    productName + " için müşteride yeterli konsinye bakiyesi yok (mevcut: " + available + ", istenen: " + need + ").");
        }
        // bkz. test.md STK-05 - nazım değer kapatılan miktar oranında düşer, kaleme yazılır (iptalde geri açılır).
        BigDecimal memoValue = ConsignmentMemoService.closingValue(balance, need);
        item.setConsignmentMemoValue(memoValue);
        balance.setMemoValue(nz(balance.getMemoValue()).subtract(memoValue));
        balance.setQtyOnHand(available.subtract(need));
        balance.setUpdatedAt(java.time.LocalDateTime.now());
        consignmentBalanceRepository.save(balance);

        if (product != null) {
            BigDecimal cost = nz(product.getMovingAvgCost()).signum() > 0 ? product.getMovingAvgCost() : nz(product.getPurchasePrice());
            if (cost.signum() > 0) {
                item.setUnitCost(cost);
            }
        }
    }

    /** bkz. {@link #settleConsignmentItem} - simetriği: fatura iptal/reddedilince kapatılan miktar
     * konsinye bakiyesine GERİ eklenir (depoya değil - hiç oradan çıkmamıştı). */
    private void reverseConsignmentSettlement(Invoice invoice, InvoiceItem item) {
        BigDecimal qty = baseUnitQuantity(item);
        var balance = consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(
                        invoice.getCompanyId(), "OUT", "CUSTOMER", invoice.getCustomerId(), item.getProductId())
                .orElseGet(() -> {
                    var b = new com.serp.domain.inventory.ConsignmentBalance();
                    b.setCompanyId(invoice.getCompanyId());
                    b.setDirection("OUT");
                    b.setPartyType("CUSTOMER");
                    b.setPartyId(invoice.getCustomerId());
                    b.setProductId(item.getProductId());
                    return b;
                });
        balance.setQtyOnHand(nz(balance.getQtyOnHand()).add(qty));
        balance.setMemoValue(nz(balance.getMemoValue()).add(nz(item.getConsignmentMemoValue())));
        balance.setUpdatedAt(java.time.LocalDateTime.now());
        consignmentBalanceRepository.save(balance);
    }

    /** bkz. test.md STK-05 - Konsinye Sat kalemlerinin konsinye nazım hesaptan kapattığı değer (kaleme yazılmış
     * {@code consignmentMemoValue} toplamı) tek kayıtla kapatılır; iptalde aynı tutar geri açılır ve kalem değeri
     * temizlenir (yeniden onayda bayat değer tekrar sayılmasın). */
    private void postConsignmentMemo(Invoice invoice, Long userId, boolean cancelled) {
        BigDecimal total = BigDecimal.ZERO;
        for (InvoiceItem item : invoice.getItems()) {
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
        consignmentMemoService.post(invoice.getCompanyId(), "OUT", cancelled, total,
                cancelled ? java.time.LocalDate.now() : invoice.getInvoiceDate(),
                cancelled ? PostingEventType.SALES_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED : PostingEventType.SALES_INVOICE_CONSIGNMENT_SETTLED,
                invoice.getId(), (cancelled ? "İptal - " : "") + "Konsinye Sat - " + invoice.getInvoiceNumber(), userId);
    }

    /** bkz. GÖREV bölüm 4 (madde 46) - stok DAİMA Ana Birim cinsinden hareket eder. */
    private static BigDecimal baseUnitQuantity(InvoiceItem item) {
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

    /** bkz. PROGRESS madde 197 - {@link #reverseBusinessEffects}'teki AYNI "deferredToWms" formülü
     * (satır ~1116) - üç reversal çağrı noktasının (rejectEfatura/cancelBeforeGibSend/
     * cancelApproved) her biri, {@code orderFulfillmentService.onSalesInvoiceReversed}'i
     * {@code reverseBusinessEffects}'in KULLANDIĞI AYNI staging kararıyla çağırmalı - aksi halde
     * staging açık depoda hiç serbest bırakılmamış bir rezervasyon üzerine fazladan bir tane daha
     * eklenir (çift rezervasyon). */
    private boolean isOutboundStockDeferredToWms(Invoice invoice, boolean fromDeliveryNote) {
        return wmsStagingGateService.invoiceDeferred(
                wmsStagingGateService.findWarehouse(invoice.getCompanyId(), invoice.getWarehouseId()), false, fromDeliveryNote);
    }

    /** bkz. PROGRESS madde 184 - kit-dışı SERIAL takipli kalemde miktar>1 için virgülle ayrılmış
     * seri no listesi (InvoiceItem.serialNumbers) ayrıştırılır. */
    private static List<String> parseSerialNumbers(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** bkz. PROGRESS madde 143 FAZ 3 - belgede kullanılan her AYRI kampanyanın (satır kalemlerinin
     * {@code appliedCampaignId}'leri + başlıktaki {@code basketCampaignId}) kullanım sayacını
     * {@code delta} kadar (+1 onay / -1 iptal) atomik günceller. Sayaç 0'ın altına düşmez. */
    private void adjustCampaignUsage(Invoice invoice, int delta) {
        java.util.Set<Long> campaignIds = new java.util.HashSet<>();
        if (invoice.getBasketCampaignId() != null) {
            campaignIds.add(invoice.getBasketCampaignId());
        }
        if (invoice.getItems() != null) {
            for (InvoiceItem it : invoice.getItems()) {
                if (it.getAppliedCampaignId() != null) {
                    campaignIds.add(it.getAppliedCampaignId());
                }
            }
        }
        for (Long id : campaignIds) {
            campaignRepository.adjustUsageCount(id, delta);
        }
    }

    /** bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - faturanın kalemlerini KDV oranına göre
     * gruplayıp matrah/KDV kırılımı üretir; {@link com.serp.engine.VatRateAccountRouter} yevmiye
     * fişinde 600.xx / 391.xx satırlarını doğru KDV alt hesabına böler. Onay (confirmEfatura) ve
     * iptal (cancelApproved) akışları AYNI kırılımı kullanır (simetri). */
    /** bkz. PROGRESS madde 132 FAZ A - UBL teslimat bloğu (Incoterms + taşıyıcı + plaka). */
    private UblXmlBuilder.Delivery ublDelivery(Invoice invoice) {
        boolean any = invoice.getDeliveryTerms() != null || invoice.getCarrierCompany() != null
                || invoice.getVehiclePlate() != null || invoice.getWaybillDate() != null;
        if (!any) {
            return null;
        }
        return new UblXmlBuilder.Delivery(
                invoice.getDeliveryTerms(), invoice.getCarrierCompany(), null,
                invoice.getVehiclePlate(), invoice.getWaybillDate());
    }

    /** bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-096]) - e-Arşiv internet satışı bloğu. */
    private UblXmlBuilder.InternetSales ublInternetSales(Invoice invoice) {
        if (invoice.getEarsivSiteUrl() == null || invoice.getEarsivSiteUrl().isBlank()) {
            return null;
        }
        return new UblXmlBuilder.InternetSales(
                invoice.getEarsivSiteUrl(), invoice.getEarsivPaymentMethod(), invoice.getEarsivPaymentAgent(),
                invoice.getEarsivPaymentDate(), invoice.getEarsivCarrierName(), invoice.getEarsivCarrierVkn(),
                invoice.getEarsivShipmentDate());
    }

    private java.util.List<com.serp.engine.VatBreakdownLine> vatBreakdownOf(Invoice invoice) {
        java.util.List<VatBreakdownFactory.Line> lines = new java.util.ArrayList<>();
        for (InvoiceItem it : invoice.getItems()) {
            PricingCalculator.LineTotals t = PricingCalculator.computeLine(
                    it.getQuantity(), it.getUnitPrice(), it.getDiscount1(), it.getDiscount2(),
                    it.getDiscountAmount(), it.getVatRate(),
                    it.getUnitMultiplier() == null ? BigDecimal.ONE : it.getUnitMultiplier());
            lines.add(new VatBreakdownFactory.Line(it.getVatRate(), t.net(), t.vat(), BigDecimal.ZERO));
        }
        return VatBreakdownFactory.from(lines);
    }

    /** İptalde stok, satırın satış anındaki MALİYETİYLE (COGS snapshot) geri girer; satış fiyatıyla girerse hareketli ortalama
     * şişer ve stok değeri yevmiyedeki 153 bakiyesinden ayrışır. Snapshot yoksa (eski fatura) güncel ortalama, o da yoksa fiyat. */
    private static BigDecimal returnCost(InvoiceItem item, Product product) {
        if (item.getUnitCost() != null && item.getUnitCost().signum() > 0) {
            return item.getUnitCost();
        }
        BigDecimal avg = product == null ? null : product.getMovingAvgCost();
        return avg != null && avg.signum() > 0 ? avg : item.getUnitPrice();
    }

    /** bkz. test.md BUG-0002 - COGS/STMM stok relief'ini ürünün KDV oranına göre 153.xx alt
     * hesabına bölmek için ({@code {VAT_SUBACCOUNT_153}} + COST_TOTAL). {@code giftLines=true}
     * hediye kalemleri, {@code false} normal kalemler. Kırılım boş dönerse router güvenle
     * 153.01'e düşer (eski davranış). */
    private java.util.List<com.serp.engine.VatBreakdownLine> cogsBreakdownOf(Invoice invoice, boolean giftLines) {
        java.util.List<VatBreakdownFactory.Line> lines = new java.util.ArrayList<>();
        for (InvoiceItem it : invoice.getItems()) {
            if (Boolean.TRUE.equals(it.getIsPromotionalGift()) != giftLines) {
                continue;
            }
            if (it.getUnitCost() == null || it.getUnitCost().signum() <= 0) {
                continue;
            }
            BigDecimal lineCost = baseUnitQuantity(it).multiply(it.getUnitCost());
            lines.add(new VatBreakdownFactory.Line(it.getVatRate(), BigDecimal.ZERO, BigDecimal.ZERO, lineCost));
        }
        return VatBreakdownFactory.from(lines);
    }

    /** bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - {@link #vatBreakdownOf} İLE AYNI kalem
     * döngüsü, farkı ürün/kategori bilgisini de taşıması ({@link ProductAccountRouter} önce
     * ürün/kategori override'ına bakar, yoksa KDV-oranı formülüne düşer). */
    private java.util.List<com.serp.engine.ProductAccountBreakdownLine> productAccountBreakdownOf(Invoice invoice) {
        Map<Long, Long> categoryByProductId = categoryByProductId(invoice);
        java.util.List<com.serp.engine.ProductAccountBreakdownLine> lines = new java.util.ArrayList<>();
        for (InvoiceItem it : invoice.getItems()) {
            PricingCalculator.LineTotals t = PricingCalculator.computeLine(
                    it.getQuantity(), it.getUnitPrice(), it.getDiscount1(), it.getDiscount2(),
                    it.getDiscountAmount(), it.getVatRate(),
                    it.getUnitMultiplier() == null ? BigDecimal.ONE : it.getUnitMultiplier());
            lines.add(new com.serp.engine.ProductAccountBreakdownLine(
                    it.getProductId(), categoryByProductId.get(it.getProductId()), it.getVatRate(),
                    t.net(), t.vat(), BigDecimal.ZERO));
        }
        return lines;
    }

    /** bkz. PROGRESS madde 235 - {@link #cogsBreakdownOf} İLE AYNI kalem döngüsü + filtre, ürün/
     * kategori bilgisini de taşır. PROMO_GIFT_* akışları (631, kapsam dışı) bu metodu ÇAĞIRMAZ. */
    private java.util.List<com.serp.engine.ProductAccountBreakdownLine> productCogsBreakdownOf(Invoice invoice, boolean giftLines) {
        Map<Long, Long> categoryByProductId = categoryByProductId(invoice);
        java.util.List<com.serp.engine.ProductAccountBreakdownLine> lines = new java.util.ArrayList<>();
        for (InvoiceItem it : invoice.getItems()) {
            if (Boolean.TRUE.equals(it.getIsPromotionalGift()) != giftLines) {
                continue;
            }
            if (it.getUnitCost() == null || it.getUnitCost().signum() <= 0) {
                continue;
            }
            BigDecimal lineCost = baseUnitQuantity(it).multiply(it.getUnitCost());
            lines.add(new com.serp.engine.ProductAccountBreakdownLine(
                    it.getProductId(), categoryByProductId.get(it.getProductId()), it.getVatRate(),
                    BigDecimal.ZERO, BigDecimal.ZERO, lineCost));
        }
        return lines;
    }

    /** bkz. PROGRESS madde 235 - N+1 önler (CustomerController.groupNameMap İLE AYNI ilke) -
     * faturadaki tüm ürünlerin kategorisini TEK sorguda toplu çeker. Kategorisi olmayan ürünler
     * haritada yer almaz (map.get() null döner - resolver bunu "kategori override yok" sayar). */
    private Map<Long, Long> categoryByProductId(Invoice invoice) {
        java.util.Set<Long> productIds = invoice.getItems().stream()
                .map(InvoiceItem::getProductId)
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
