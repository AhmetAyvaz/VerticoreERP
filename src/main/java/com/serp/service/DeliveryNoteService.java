package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.company.Company;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.CompanyRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.PartyAddressRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.einvoice.UblXmlBuilder;
import com.serp.service.einvoice.UyumsoftEInvoiceClient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.Hibernate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Acik irsaliye onayi (stok hareketi) ve iptali (otomatik ters stok kaydi)
 * (bkz. serp-spec.md SS1.7, SS2.6 ve SS15 madde 4b). delivery_notes
 * semasinda ayri bir DRAFT/APPROVED durumu yoktur (durum OPEN olarak
 * baslar); bu nedenle "onay", irsaliyenin olusturuldugu anda stok
 * hareketiyle birlikte uygulanir.
 */
@Service
public class DeliveryNoteService {

    @org.springframework.beans.factory.annotation.Autowired
    private UnitService unitService;

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final StockMovementService stockMovementService;
    private final SalesRuleValidationService salesRuleValidationService;
    private final DocumentNumberingService documentNumberingService;
    private final CompanyRepository companyRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final PartyAddressRepository partyAddressRepository;
    private final UblXmlBuilder ublXmlBuilder;
    private final EInvoiceIntegratorClient eInvoiceIntegratorClient;
    /** bkz. PROGRESS madde 116 - İrsaliye onayı/geri alması bir Satış/Satın Alma Siparişine
     * bağlıysa {@code dispatched/received_quantity} + rezervasyon/{@code qty_on_way} etkisi. */
    private final OrderFulfillmentService orderFulfillmentService;
    private final StockLotService stockLotService;
    // bkz. PROGRESS madde 141 - WMS otomatik taslak tetikleme (bkz. DomainEventType.DELIVERY_NOTE_CREATED).
    private final DomainEventDispatcher domainEventDispatcher;
    private final WorkflowEngine workflowEngine;
    private final com.serp.service.edocument.EDocumentDetailService eDocumentDetailService;
    // bkz. WmsStagingGateService sınıf yorumu - "Mal Kabul Zemini"/"Sevkiyat Zemini" checkbox'ları
    // açıkken bu İrsaliye'nin KENDİ stok hareketini üretmesini engelleyen TEK karar noktası.
    private final com.serp.service.wms.WmsStagingGateService wmsStagingGateService;
    private final WarehouseLocationService warehouseLocationService;
    // bkz. PROGRESS madde 181 - canlı bulgu (bug-hunting fork'u): pasif (is_active=false) ürün
    // kontrolü (madde 130 BUG-C-005) yalnızca Sipariş/Fatura'da vardı - İrsaliye bundan tamamen
    // habersizdi, pasif bir ürünle doğrudan onaylanabilen bir irsaliye oluşturulabiliyordu.
    private final OrderReferenceValidator orderReferenceValidator;
    private final KitComponentService kitComponentService;
    private final com.serp.repository.InvoiceRepository invoiceRepository;
    private final com.serp.repository.InboundEDocumentRepository inboundEDocumentRepository;
    private final com.serp.repository.PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final SystemParameterService systemParameterService;

    private static final String DOC_TYPE = "DELIVERY_NOTE";

    public DeliveryNoteService(
            DeliveryNoteRepository deliveryNoteRepository,
            StockMovementService stockMovementService,
            SalesRuleValidationService salesRuleValidationService,
            DocumentNumberingService documentNumberingService,
            CompanyRepository companyRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            PartyAddressRepository partyAddressRepository,
            UblXmlBuilder ublXmlBuilder,
            EInvoiceIntegratorClient eInvoiceIntegratorClient,
            OrderFulfillmentService orderFulfillmentService,
            StockLotService stockLotService,
            DomainEventDispatcher domainEventDispatcher,
            WorkflowEngine workflowEngine,
            com.serp.service.edocument.EDocumentDetailService eDocumentDetailService,
            com.serp.service.wms.WmsStagingGateService wmsStagingGateService,
            WarehouseLocationService warehouseLocationService,
            OrderReferenceValidator orderReferenceValidator,
            KitComponentService kitComponentService,
            com.serp.repository.InvoiceRepository invoiceRepository,
            com.serp.repository.PurchaseInvoiceRepository purchaseInvoiceRepository,
            SystemParameterService systemParameterService,
            com.serp.repository.InboundEDocumentRepository inboundEDocumentRepository) {
        this.kitComponentService = kitComponentService;
        this.inboundEDocumentRepository = inboundEDocumentRepository;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.systemParameterService = systemParameterService;
        this.eDocumentDetailService = eDocumentDetailService;
        this.workflowEngine = workflowEngine;
        this.stockLotService = stockLotService;
        this.domainEventDispatcher = domainEventDispatcher;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.salesRuleValidationService = salesRuleValidationService;
        this.documentNumberingService = documentNumberingService;
        this.companyRepository = companyRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.partyAddressRepository = partyAddressRepository;
        this.ublXmlBuilder = ublXmlBuilder;
        this.eInvoiceIntegratorClient = eInvoiceIntegratorClient;
        this.orderFulfillmentService = orderFulfillmentService;
        this.wmsStagingGateService = wmsStagingGateService;
        this.warehouseLocationService = warehouseLocationService;
        this.orderReferenceValidator = orderReferenceValidator;
    }

    /** Yeni irsaliye HER ZAMAN {@code TASLAK} olarak doğar ve stok HİÇ hareket ETMEZ - stok,
     * akışın tek adımlık onay noktası olan {@link #submitForApproval}de (TASLAK -&gt;
     * GONDERIME_HAZIR, bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 1)
     * uygulanır. */
    @Transactional
    public DeliveryNote create(DeliveryNote deliveryNote) {
        if (deliveryNote.getDirection() == Direction.SALES) {
            salesRuleValidationService.validateDeliveryNoteDeadline(
                    deliveryNote.getCompanyId(), deliveryNote.getPartyId(), Direction.SALES);
        }
        orderReferenceValidator.requireProducts(deliveryNote.getCompanyId(),
                deliveryNote.getItems().stream().map(DeliveryNoteItem::getProductId).toList());
        deliveryNote.setStatus(DeliveryNoteStatus.OPEN);
        deliveryNote.setState(DeliveryNoteState.TASLAK);
        deliveryNote.setCreatedAt(LocalDateTime.now());
        // bkz. master prompt bölüm 4.5 - resmi GİB e-İrsaliye şablonunun ETTN'i, kayıt anında
        // üretilip hiç değişmez (invoices.efatura_uuid ile AYNI ilke).
        deliveryNote.setEttn(java.util.UUID.randomUUID().toString());
        DeliveryNote saved = deliveryNoteRepository.save(deliveryNote);
        domainEventDispatcher.publish(DomainEvent.of(DomainEventType.DELIVERY_NOTE_CREATED, saved.getCompanyId(),
                Map.of("deliveryNoteId", saved.getId())));
        return saved;
    }

    /**
     * Irsaliye iptali: stok otomatik olarak ters kayitla (IRSALIYE_IPTAL)
     * duzeltilir - manuel duzeltme gerekmez (bkz. SS1.7 [YENI]).
     * bkz. {@link #create} - artık stok yalnızca {@link #approveInternal}de (ONAY_BEKLIYOR ->
     * GONDERIME_HAZIR) uygulanır; TASLAK/ONAY_BEKLIYOR durumundaki bir irsaliyenin HİÇ
     * uygulanmamış stoğu yoktur - bu iki durumda iptal edilirse ters kayıt AT ILMAZ (aksi halde
     * hiç düşürülmemiş stoğu "geri ekleyen" hayali bir harekete yol açardı, bkz. PROGRESS.md
     * madde 67'de bulunan gerçek hata).
     */
    @Transactional
    public DeliveryNote cancel(Long deliveryNoteId) {
        DeliveryNote deliveryNote = deliveryNoteRepository
                .findById(deliveryNoteId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadı: id=" + deliveryNoteId));
        if (deliveryNote.getStatus() != DeliveryNoteStatus.OPEN) {
            throw new IllegalStateException("Sadece OPEN durumundaki irsaliye iptal edilebilir: id=" + deliveryNoteId);
        }
        // bkz. PROGRESS madde 161 FAZ 4 - kısmi faturalanmış (madde 155 FAZ 3 / madde 161 FAZ 1-2
        // "Belge Çağır" ile bazı kalemleri zaten faturalanmış, geri kalanı OPEN kalan) bir
        // irsaliye TAMAMEN iptal edilemez - aksi halde zaten kesilmiş faturanın kaynak izi
        // (source_delivery_note_item_id) geçersiz bir irsaliyeye işaret eder, stok/miktar takibi
        // bozulur. Yalnızca HİÇ faturalanmamış (tüm kalemlerin invoiced_quantity=0) irsaliyeler
        // iptal edilebilir; kısmen faturalanmış irsaliyenin kalan (faturalanmamış) kısmı için
        // "Kısmi İptal" ayrı bir özellik (henüz yok) gerektirir.
        boolean anyInvoiced = deliveryNote.getItems().stream()
                .anyMatch(i -> i.getInvoicedQuantity() != null && i.getInvoicedQuantity().signum() > 0);
        if (anyInvoiced) {
            throw new BusinessRuleViolationException(
                    "Kısmen de olsa faturalanmış bir irsaliye tamamen iptal edilemez: id=" + deliveryNoteId
                            + ". Yalnızca faturalanmamış kalemleri olan irsaliyeler iptal edilebilir.");
        }
        // bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 1 - yeni 5
        // statülük modelde TEK stoksuz durum TASLAK'tır (eskiden TASLAK+ONAY_BEKLIYOR ikisi de
        // stoksuzdu, ONAY_BEKLIYOR artık ayrı bir statü olarak YOK - bkz. DeliveryNoteState).
        // bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): bu satır eskiden
        // "canlı bulgu (kullanıcı)" notuyla BİLİNÇLİ olarak staging'den BAĞIMSIZ, koşulsuz
        // çağrılıyordu - o zaman WMS servisleri sipariş-bağlantısına hiç dokunmadığından, gate
        // edilirse staging açık depoda bağlı Sipariş HİÇ serbest kalmazdı. Artık bu SORUMLULUK
        // WmsOutboundService#cancel/WmsInboundService#cancel'e taşındı (onWmsOutboundCancelled/
        // onWmsInboundCancelled, bkz. wmsStagingGateService.cancelLinkedWmsDrafts aşağıda) - bu
        // yüzden burası da approve() ile AYNI gate'i kullanabilir/kullanmalı (aksi halde staging
        // açık depoda, İrsaliye onayında forward hiç uygulanmadığı için burada TEKRAR "reverseForReversal"
        // çağrılması FAZLADAN bir rezervasyon yaratırdı - çift-rezervasyon).
        boolean wasApproved =
                deliveryNote.getState() != DeliveryNoteState.TASLAK && deliveryNote.getState() != DeliveryNoteState.KAYDEDILDI;
        if (wasApproved) {
            if (!isStockDeferredToWms(deliveryNote)) {
                reverseStock(deliveryNote);
                orderFulfillmentService.onDeliveryNoteReversed(deliveryNote);
            }
        }
        // bkz. WmsStagingGateService#cancelLinkedWmsDrafts - stok ERTELENMİŞSE (staging açık) bu
        // İrsaliye'nin kendi ters kaydı üretilmez; bunun yerine bağlı Mal Kabul/Sevkiyat fişi
        // (PENDING taslak veya zaten tamamlanmış) kendi reversal mantığıyla iptal edilir. Staging
        // kapalıysa bağlı fiş zaten yoktur, bu çağrı sessizce hiçbir şey yapmaz.
        wmsStagingGateService.cancelLinkedWmsDrafts(deliveryNote.getCompanyId(), DOC_TYPE, deliveryNote.getId());
        deliveryNote.setStatus(DeliveryNoteStatus.CANCELLED);
        return deliveryNoteRepository.save(deliveryNote);
    }

    /**
     * bkz. PROGRESS.md madde 39/66 - Irsaliye Listesi "Duzenle" aksiyonu: GÖREV'in Action
     * Matrix'ine göre Düzenleme YALNIZCA TASLAK durumunda "Açık"tır (diğer 6 durumun tümü
     * "Kapalı"). bkz. {@link #create} - artık TASLAK'ta stok HİÇ uygulanmadığından, bu metot
     * artık reverseStock()/applyStock() ÇAĞIRMAZ (eskiden "oluşturulunca stok anında hareket
     * eder" varsayımıyla önce-geri-al-sonra-tekrar-uygula yapıyordu - bu varsayım artık GEÇERSİZ).
     */
    @Transactional
    public DeliveryNote update(Long deliveryNoteId, DeliveryNote updated) {
        DeliveryNote existing = deliveryNoteRepository
                .findById(deliveryNoteId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadı: id=" + deliveryNoteId));
        if (existing.getStatus() != DeliveryNoteStatus.OPEN) {
            throw new IllegalStateException("Sadece OPEN durumundaki irsaliye duzenlenebilir: id=" + deliveryNoteId);
        }
        if (existing.getState() != DeliveryNoteState.TASLAK) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yalnızca Taslak durumundaki irsaliye düzenlenebilir: id=" + deliveryNoteId);
        }
        orderReferenceValidator.requireProducts(existing.getCompanyId(),
                updated.getItems().stream().map(DeliveryNoteItem::getProductId).toList());

        existing.setPartyType(updated.getPartyType());
        existing.setPartyId(updated.getPartyId());
        existing.setWarehouseId(updated.getWarehouseId());
        existing.setDeliveryDate(updated.getDeliveryDate());
        existing.setShippingAddressId(updated.getShippingAddressId());
        existing.setActualShipDate(updated.getActualShipDate());
        existing.setVehiclePlate(updated.getVehiclePlate());
        existing.setCarrierTaxNumber(updated.getCarrierTaxNumber());
        existing.setDriverName(updated.getDriverName());
        existing.getItems().clear();
        for (DeliveryNoteItem item : updated.getItems()) {
            item.setDeliveryNote(existing);
            existing.getItems().add(item);
        }

        return deliveryNoteRepository.save(existing);
    }

    /** bkz. WmsStagingGateService sınıf yorumu - depo "Mal Kabul Zemini"/"Sevkiyat Zemini"
     * bayrağı açıkken (VE tetikleme türü INVOICE ise) TRUE döner; bu durumda İrsaliye'nin kendi
     * stok hareketi üretilmez, stok yalnızca WMS Kabul/Sevkiyat tamamlandığında oluşur (taslak
     * WMS fişi zaten {@link com.serp.service.wms.WmsAutoDraftListener}'da bu İrsaliye
     * oluşturulduğu anda doğmuştur). */
    /** Fatura önce geldi ve stoğu zaten hareket ettirdiyse aynı sipariş kalemi için irsaliye ikinci hareket üretmez: onay engellenir. */
    private void assertNoDoubleMovementWithInvoice(DeliveryNote dn) {
        var warehouse = wmsStagingGateService.findWarehouse(dn.getCompanyId(), dn.getWarehouseId());
        boolean sales = dn.getDirection() == Direction.SALES;
        boolean staged = sales ? wmsStagingGateService.isOutboundDeferred(warehouse) : wmsStagingGateService.isInboundDeferred(warehouse);
        var rule = warehouse == null ? null : sales ? warehouse.getOutboundTriggerType() : warehouse.getInboundTriggerType();
        if (staged && rule != com.serp.domain.wms.WmsTriggerType.FIRST_DOCUMENT) {
            return;
        }
        boolean invoiceMovesStock = sales
                ? !"ON_DELIVERY_NOTE".equals(systemParameterService.getString(dn.getCompanyId(), "SALES_INV_STOCK_DEDUCT_MOMENT", "ON_APPROVE"))
                : systemParameterService.getBoolean(dn.getCompanyId(), "PURCH_INV_AUTO_STOCK_ENTRY", true);
        var orderItemIds = dn.getItems().stream().map(DeliveryNoteItem::getSourceOrderItemId)
                .filter(java.util.Objects::nonNull).toList();
        if (!invoiceMovesStock || orderItemIds.isEmpty()) {
            return;
        }
        boolean covered = sales ? invoiceRepository.existsApprovedDirectInvoiceForOrderItems(orderItemIds)
                : purchaseInvoiceRepository.existsApprovedDirectInvoiceForOrderItems(orderItemIds);
        if (covered) {
            throw new BusinessRuleViolationException("Bu siparişin kalemleri için stok hareketi daha önce irsaliyesiz onaylanan bir faturayla yapılmış; "
                    + "irsaliye onaylanırsa stok ikinci kez hareket eder. Faturayı iptal edip irsaliyeden yeniden oluşturun.");
        }
    }

    private boolean isStockDeferredToWms(DeliveryNote dn) {
        Warehouse warehouse = wmsStagingGateService.findWarehouse(dn.getCompanyId(), dn.getWarehouseId());
        return dn.getDirection() == Direction.SALES
                ? wmsStagingGateService.isOutboundDeferred(warehouse)
                : wmsStagingGateService.isInboundDeferred(warehouse);
    }

    private void applyStock(DeliveryNote saved) {
        if (isStockDeferredToWms(saved)) {
            return;
        }
        StockMovementType movementType =
                saved.getDirection() == Direction.SALES ? StockMovementType.IRSALIYE_CIKIS : StockMovementType.IRSALIYE_GIRIS;
        for (DeliveryNoteItem item : saved.getItems()) {
            if (saved.getDirection() == Direction.SALES) {
                // bkz. PROGRESS madde 184 - canlı bulgu: kit (BOM/set ürün) kalemi burada eskiden
                // yalnızca kit'in KENDİ (her zaman 0 olan) stok alanına doğrudan `recordOut`
                // uyguluyordu - bileşenlere hiç dokunulmuyordu (SalesInvoiceService'in AKSİNE, o
                // serviste madde 135'ten beri kit desteği vardı, burada hiç yoktu). Ortak
                // KitComponentService artık bileşen bazında stok/lokasyon/lot-seri düşümünü yapar.
                var prodForKitCheck = productRepository.findById(item.getProductId()).orElse(null);
                if (kitComponentService.isKit(prodForKitCheck)) {
                    kitComponentService.consumeOutbound(saved.getCompanyId(), item.getProductId(), baseUnitQuantity(item),
                            saved.getWarehouseId(), movementType, saved.getId(), "DELIVERY_NOTE", item.getId(),
                            item.getComponentSerialSelectionsJson());
                    continue;
                }
                stockMovementService.recordOut(
                        saved.getCompanyId(), item.getProductId(), saved.getWarehouseId(), movementType, saved.getId(),
                        baseUnitQuantity(item), item.getUnitPrice());
                // bkz. PROGRESS madde 171 - canlı bulgu: lokasyon takipli ama staging KAPALI bir
                // depoda bu çağrı eskiden hiç yapılmıyordu - stock_by_location hiç güncellenmiyordu.
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        saved.getCompanyId(), saved.getWarehouseId(), item.getProductId(), baseUnitQuantity(item).negate());
            } else {
                stockMovementService.recordIn(
                        saved.getCompanyId(), item.getProductId(), saved.getWarehouseId(), movementType, saved.getId(),
                        baseUnitQuantity(item), item.getUnitPrice());
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        saved.getCompanyId(), saved.getWarehouseId(), item.getProductId(), baseUnitQuantity(item));
            }
            // bkz. PROGRESS madde 133 FAZ B ([TC-DEPO-001] carryover) - lot/seri takipli üründe
            // irsaliye çıkışında FEFO + SKT blokajı; girişte parti kaydı.
            var prod = productRepository.findById(item.getProductId()).orElse(null);
            if (stockLotService.isTracked(prod)) {
                if (saved.getDirection() == Direction.SALES) {
                    // bkz. PROGRESS madde 184 - kit-dışı SERIAL takipli kalemde miktar>1 için
                    // seçilen seri listesindeki HER seri ayrı tüketilir (bkz. SalesInvoiceService
                    // eşleniği).
                    List<String> serials = parseSerialNumbers(item.getSerialNumbers());
                    if (!serials.isEmpty()) {
                        LocalDate lastExpiry = null;
                        for (String serial : serials) {
                            var consumed = stockLotService.issue(saved.getCompanyId(), prod, saved.getWarehouseId(),
                                    BigDecimal.ONE, null, serial);
                            if (!consumed.isEmpty()) {
                                lastExpiry = consumed.get(0).expiryDate();
                            }
                        }
                        item.setSerialNo(serials.get(0));
                        item.setExpiryDate(lastExpiry);
                    } else {
                        var consumed = stockLotService.issue(saved.getCompanyId(), prod, saved.getWarehouseId(),
                                baseUnitQuantity(item), item.getLotNo(), item.getSerialNo());
                        if (!consumed.isEmpty()) {
                            item.setLotNo(consumed.get(0).lotNo());
                            item.setSerialNo(consumed.get(0).serialNo());
                            item.setExpiryDate(consumed.get(0).expiryDate());
                        }
                    }
                } else {
                    stockLotService.receive(saved.getCompanyId(), prod, saved.getWarehouseId(),
                            baseUnitQuantity(item), item.getLotNo(), item.getSerialNo(), null, item.getExpiryDate(), null);
                }
            }
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.StockMovementRepository stockMovementRepository;

    /** Satış irsaliyesi iptalinde stok, çıkışın MALİYETİYLE geri girer (satış fiyatıyla girerse hareketli ortalama şişer ve stok değeri
     * 153 bakiyesinden ayrışır): önce bu irsaliyenin çıkış hareketinin maliyeti, yoksa güncel ortalama, o da yoksa fiyat. */
    private java.math.BigDecimal returnCost(DeliveryNote deliveryNote, DeliveryNoteItem item, Product product) {
        if (stockMovementRepository != null) {
            for (var m : stockMovementRepository.findBySourceDocumentIdAndMovementType(deliveryNote.getId(), StockMovementType.IRSALIYE_CIKIS)) {
                if (item.getProductId().equals(m.getProductId()) && m.getUnitCost() != null && m.getUnitCost().signum() > 0) {
                    return m.getUnitCost();
                }
            }
        }
        java.math.BigDecimal avg = product == null ? null : product.getMovingAvgCost();
        return avg != null && avg.signum() > 0 ? avg : item.getUnitPrice();
    }

    /** Orijinal hareket SALES ise stok cikisiydi -> ters kayit giris; PURCHASE ise tam tersi. */
    private void reverseStock(DeliveryNote deliveryNote) {
        for (DeliveryNoteItem item : deliveryNote.getItems()) {
            Product cancelledProduct = productRepository.findById(item.getProductId()).orElse(null);
            if (deliveryNote.getDirection() == Direction.SALES) {
                // bkz. PROGRESS madde 187 - canlı bulgu (bug-hunting fork'u): madde 185/186'nın
                // düzelttiği AYNI hata sınıfı burada da vardı - kit kalemli bir SALES irsaliyesi
                // iptal/reddedilince kit'in KENDİ stok alanına hayalet giriş yazılıyor, bileşenler
                // asla geri yüklenmiyordu (madde 184'ün applyStock'taki kit dalı buraya hiç
                // yansımamıştı).
                if (kitComponentService.isKit(cancelledProduct)) {
                    kitComponentService.restoreInbound(deliveryNote.getCompanyId(), item.getProductId(), baseUnitQuantity(item),
                            deliveryNote.getWarehouseId(), StockMovementType.IRSALIYE_IPTAL, deliveryNote.getId(),
                            "DELIVERY_NOTE_CANCEL", item.getId(), "DELIVERY_NOTE", item.getComponentSerialSelectionsJson());
                    continue;
                }
                stockMovementService.recordIn(
                        deliveryNote.getCompanyId(), item.getProductId(), deliveryNote.getWarehouseId(),
                        StockMovementType.IRSALIYE_IPTAL, deliveryNote.getId(), baseUnitQuantity(item),
                        returnCost(deliveryNote, item, cancelledProduct));
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        deliveryNote.getCompanyId(), deliveryNote.getWarehouseId(), item.getProductId(), baseUnitQuantity(item));
                // bkz. PROGRESS madde 192 - canlı bulgu: kit-dışı (plain) lot/seri takipli SALES
                // kalemde irsaliye iptali/reddi stockLotService'e HİÇ dokunmuyordu (madde 187
                // yalnızca KIT dalını düzeltmişti) - applyStock'un issue()'ıyla SİMETRİK receive().
                if (stockLotService.isTracked(cancelledProduct)) {
                    List<String> serials = parseSerialNumbers(item.getSerialNumbers());
                    if (!serials.isEmpty()) {
                        for (String serial : serials) {
                            stockLotService.receive(deliveryNote.getCompanyId(), cancelledProduct, deliveryNote.getWarehouseId(),
                                    BigDecimal.ONE, null, serial, null, item.getExpiryDate(), null);
                        }
                    } else if (item.getLotNo() != null || item.getSerialNo() != null) {
                        stockLotService.receive(deliveryNote.getCompanyId(), cancelledProduct, deliveryNote.getWarehouseId(),
                                baseUnitQuantity(item), item.getLotNo(), item.getSerialNo(), null, item.getExpiryDate(), null);
                    }
                }
            } else {
                stockMovementService.recordOut(
                        deliveryNote.getCompanyId(), item.getProductId(), deliveryNote.getWarehouseId(),
                        StockMovementType.IRSALIYE_IPTAL, deliveryNote.getId(), baseUnitQuantity(item), item.getUnitPrice());
                warehouseLocationService.adjustBalanceIfLocationRequired(
                        deliveryNote.getCompanyId(), deliveryNote.getWarehouseId(), item.getProductId(), baseUnitQuantity(item).negate());
                // bkz. PROGRESS madde 192 - AYNI bug PURCHASE yönünde de vardı: applyStock'un
                // receive()'ıyla SİMETRİK issue() ile alınan parti/seri geri düşülür.
                if (stockLotService.isTracked(cancelledProduct)
                        && (item.getLotNo() != null || item.getSerialNo() != null)) {
                    stockLotService.issue(deliveryNote.getCompanyId(), cancelledProduct, deliveryNote.getWarehouseId(),
                            baseUnitQuantity(item), item.getLotNo(), item.getSerialNo());
                }
            }
        }
    }

    /** bkz. GÖREV bölüm 4 (madde 46) - stok DAİMA Ana Birim cinsinden hareket eder; İkincil
     * Birim (orn. KOLİ) seçilen bir satırda gerçek stok etkisi Miktar × Çarpan kadardır. */
    private BigDecimal baseUnitQuantity(DeliveryNoteItem item) {
        // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartili üründe stok FiiLi AĞIRLIKTAN düşer.
        if (item.getCatchWeight() != null && item.getCatchWeight().signum() > 0) {
            return item.getCatchWeight();
        }
        BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
        return item.getQuantity().multiply(multiplier);
    }

    /** bkz. PROGRESS madde 184 - kit-dışı SERIAL takipli kalemde miktar>1 için virgülle ayrılmış
     * seri no listesi (bkz. SalesInvoiceService'deki aynı yardımcı). */
    private static List<String> parseSerialNumbers(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    // =========================================================================================
    // bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
    // prompt bölüm 12/13 - e-İrsaliye Statü ve Lojistik Yönetimi State Machine.
    // =========================================================================================

    private DeliveryNote get(Long id) {
        return deliveryNoteRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadı: id=" + id));
    }

    /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - "TASLAK: [Kaydet]" / "KAYDEDILDI:
     * [Onayla],[Reddet]" satırları: eski "TEK adımlı Onaya Gönder+Onayla birleşik" tasarımı
     * (bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master promptu) bu yeni, daha ayrıntılı
     * durum haritasıyla BİLİNÇLİ olarak GERİ AYRIŞTIRILDI - "Kaydet" artık STOĞA DOKUNMAZ,
     * yalnızca TASLAK -&gt; KAYDEDILDI (onay bekliyor) geçişidir; stok uygulaması {@link
     * #approve}'a taşındı (Invoice'un mevcut submitForApproval/approve ikilisiyle SİMETRİK). */
    @Transactional
    public DeliveryNote submitForApproval(Long id) {
        return transitionTo(id, DeliveryNoteState.KAYDEDILDI);
    }

    /** bkz. {@link #submitForApproval} javadoc'u - "Onayla": KAYDEDILDI -&gt; ONAYLANDI, stok
     * BURADA (bu akışın TEK ve gerçek giriş noktası) uygulanır; devamındaki hiçbir aşama
     * (sendToGib) stoğu TEKRAR etkilemez. */
    @Transactional
    public DeliveryNote approve(Long id) {
        assertNoDoubleMovementWithInvoice(get(id));
        DeliveryNote saved = transitionTo(id, DeliveryNoteState.ONAYLANDI);
        applyStock(saved);
        // bkz. PROGRESS madde 116 bölüm 10/11/18 - bağlı sipariş varsa: satışta rezervasyon
        // çözülür + dispatched_quantity artar (available_stock DEĞİŞMEZ); satın almada qty_on_way
        // azalır + received_quantity artar. Bağlı sipariş yoksa hiçbir etkisi olmaz.
        // bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): bu çağrı eskiden
        // staging'den (applyStock'un AKSİNE) BAĞIMSIZ, HER ZAMAN koşulsuz yapılıyordu - staging
        // açık depolarda fiziksel sevkiyat/kabul WMS'te henüz PENDING'ken sipariş rezervasyonu
        // ZATEN çözülüyordu (kanıtlanmış aşırı satış riski). Artık applyStock ile AYNI gate
        // kullanılır - staging açık depolarda bu köprü artık WmsOutboundService#dispatch /
        // WmsInboundService#complete'in GERÇEK fiziksel an çağırdığı
        // onWmsOutboundDispatched/onWmsInboundCompleted üzerinden çalışır.
        if (!isStockDeferredToWms(saved)) {
            orderFulfillmentService.onDeliveryNoteApproved(saved);
        }
        return saved;
    }

    /** bkz. sınıf yorumu - "Taslağa Geri Al"/"Reddet": KAYDEDILDI'dan (stok HENÜZ YOK) ya da
     * ONAYLANDI/HATA_ALINDI'dan (stok VAR) TASLAK'a döner - stok yalnızca İKİNCİ durumda ters
     * kayıtla geri alınır (bkz. {@link #cancel}'daki AYNI "stockWasApplied" ilkesi). */
    @Transactional
    public DeliveryNote rejectApprovalInternal(Long id, String reason) {
        DeliveryNote dn = get(id);
        workflowEngine.assertTransition(dn.getCompanyId(), DOC_TYPE, dn.getState().name(), DeliveryNoteState.TASLAK.name(), dn);
        // bkz. #cancel'daki AYNI düzeltme (madde 196) - staging açık depoda sipariş-bağlantısı
        // sorumluluğu artık WmsOutboundService/WmsInboundService#cancel'e taşındı.
        boolean wasApproved = dn.getState() != DeliveryNoteState.KAYDEDILDI;
        if (wasApproved) {
            if (!isStockDeferredToWms(dn)) {
                reverseStock(dn);
                orderFulfillmentService.onDeliveryNoteReversed(dn);
            }
        }
        dn.setState(DeliveryNoteState.TASLAK);
        dn.setApprovalRejectionReason(reason);
        return deliveryNoteRepository.save(dn);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static void assertSalesDirection(DeliveryNote dn, String message) {
        if (dn.getDirection() != Direction.SALES) {
            throw new BusinessRuleViolationException(message);
        }
    }

    /** Alış irsaliyesinde alıcı (biz) yanıtı: ACCEPT / PARTIAL / REJECT. Miktarlar kullanıcının girdiği gerçek değerlerdir;
     * reddedilen miktar onayla girmiş stoktan geri çıkar (WMS zemini açık depoda stok zaten girmediği için dokunulmaz). */
    @Transactional
    public DeliveryNote respondToReceipt(Long id, String decision, java.util.Map<Long, BigDecimal> acceptedByItemId) {
        DeliveryNote dn = get(id);
        if (dn.getDirection() != Direction.PURCHASE) {
            throw new BusinessRuleViolationException("Alıcı yanıtı yalnızca gelen (alış) irsaliyede verilir.");
        }
        if (dn.getState() != DeliveryNoteState.ONAYLANDI) {
            throw new BusinessRuleViolationException("Yalnızca Onaylandı durumundaki irsaliyeye yanıt verilir.");
        }
        boolean reject = "REJECT".equals(decision);
        if (!reject && !"ACCEPT".equals(decision) && !"PARTIAL".equals(decision)) {
            throw new BusinessRuleViolationException("Geçersiz karar: " + decision);
        }
        boolean anyRejected = false;
        boolean deferred = isStockDeferredToWms(dn);
        for (DeliveryNoteItem item : dn.getItems()) {
            BigDecimal accepted = reject ? BigDecimal.ZERO
                    : "ACCEPT".equals(decision) ? item.getQuantity()
                    : acceptedByItemId.getOrDefault(item.getId(), item.getQuantity());
            if (accepted.signum() < 0 || accepted.compareTo(item.getQuantity()) > 0) {
                throw new BusinessRuleViolationException("Kabul edilen miktar 0 ile irsaliye miktarı arasında olmalıdır.");
            }
            BigDecimal rejected = item.getQuantity().subtract(accepted);
            item.setAcceptedQuantity(accepted);
            item.setRejectedQuantity(rejected);
            if (rejected.signum() > 0) {
                anyRejected = true;
                if (!deferred) {
                    BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
                    stockMovementService.recordOut(dn.getCompanyId(), item.getProductId(), dn.getWarehouseId(),
                            StockMovementType.IRSALIYE_IPTAL, dn.getId(), rejected.multiply(multiplier), item.getUnitPrice());
                }
            }
        }
        sendReceiptAdviceToSupplier(dn, reject);
        dn.setState(reject ? DeliveryNoteState.GIB_REDDEDILDI : anyRejected ? DeliveryNoteState.KISMI_ONAYLANDI : DeliveryNoteState.GIB_ONAYLANDI);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** Entegratörden gelen (içe aktarılmış) irsaliyeyse alıcı yanıtı tedarikçiye iletilir; elle girilmiş irsaliyede yalnızca yerel kayıt tutulur.
     * Entegratör tanımlı değilse yerel işlem sürer, tanımlı ama iletim başarısızsa işlem geri alınır. */
    private void sendReceiptAdviceToSupplier(DeliveryNote dn, boolean reject) {
        if (dn.getEttn() == null || inboundEDocumentRepository.findByCompanyIdAndIntegratorUuid(dn.getCompanyId(), dn.getEttn()).isEmpty()) {
            return;
        }
        java.util.List<UyumsoftEInvoiceClient.ReceiptLine> lines = new java.util.ArrayList<>();
        int no = 1;
        for (DeliveryNoteItem it : dn.getItems()) {
            lines.add(new UyumsoftEInvoiceClient.ReceiptLine(String.valueOf(no++), nz(it.getAcceptedQuantity()), nz(it.getRejectedQuantity())));
        }
        var result = eInvoiceIntegratorClient.respondToDespatch(dn.getCompanyId(), dn.getEttn(), dn.getDeliveryNoteNumber(),
                reject ? "Alıcı tarafından reddedildi" : null, java.time.LocalDateTime.now(), lines);
        if (result != null && !result.success() && !EInvoiceIntegratorClient.NOT_CONFIGURED_MSG.equals(result.errorMessage())) {
            throw new BusinessRuleViolationException("İrsaliye yanıtı tedarikçiye iletilemedi: " + result.errorMessage());
        }
    }

    /** bkz. kullanıcının "GİB'e Gönder... tam bir UBL-TR 2.1 XML paketleme motoru...
     * entegratöre POST... HTTP 200/Success yanıtına göre... güncellensin" talimatı (V65) - bkz.
     * DeliveryNoteState.java javadoc'u "İş akışı sadeleşmesi" notu: eski TEK-SENKRON-adım
     * (gönder+rastgele-sonuç-üret birleşik) tasarımı, gerçek bir dış entegrasyon olmadığı
     * varsayımına dayanıyordu - artık bu varsayım geçersiz. Bu metod ARTIK SADECE gerçek
     * entegratör gönderimini yapar: UBL-TR DespatchAdvice XML'i (Taraf VKN/Unvan, Kalemler,
     * UUID) inşa edilir, {@link EInvoiceIntegratorClient} ile POST edilir. Başarılıysa
     * (HTTP 2xx) state GONDERIME_HAZIR'da KALIR ({@code integratorSentAt} doldurulmuş olması
     * "gönderildi, alıcı sonucu bekleniyor" alt-durumunu ayırt eder - bkz.
     * DeliveryNoteListPage.tsx), başarısızsa HATA_ALINDI'ya düşer ve hata {@code
     * gibErrorMessage}'a yazılır - state HATA_ALINDI'dan da (stok TEKRAR uygulanmadan) tekrar
     * çağrılabilir (yeniden deneme). Alıcının GERÇEKTEN kabul/red kararı - bu projede hâlâ
     * gerçek bir alıcı-sistemi webhook'u olmadığından - ayrı, manuel {@link
     * #simulateBuyerResponse} çağrısıyla (eski rastgele Kabul/Kısmi Kabul/Red mantığı DEĞİŞMEDEN
     * oraya taşındı) simüle edilmeye devam eder. */
    @Transactional
    public DeliveryNote sendToGib(Long id) {
        DeliveryNote dn = get(id);
        assertSalesDirection(dn, "Gelen (alış) irsaliye GİB'e gönderilmez; mal alan taraf yalnızca alıcı yanıtı (kabul/kısmi kabul/red) verir.");
        if (dn.getState() != DeliveryNoteState.ONAYLANDI && dn.getState() != DeliveryNoteState.HATA_ALINDI) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Yalnızca Onaylandı veya Hata Alındı durumundaki irsaliye GİB'e gönderilebilir: id=" + id);
        }

        Company company = companyRepository
                .findById(dn.getCompanyId())
                .orElseThrow(() -> new IllegalStateException("Şirket kaydi bulunamadı: id=" + dn.getCompanyId()));
        // bkz. madde 159 (V165) - öncesinde 4-arg kurucu kullanılıyordu (il/ilçe YOK, ülke
        // sabit "Türkiye" hardcoded). Artık şirket profilindeki gerçek alanlar kullanılıyor.
        UblXmlBuilder.Party companyParty =
                new UblXmlBuilder.Party(company.getTaxNumber(), company.getName(), company.getTaxOffice(),
                        company.getAddress(), company.getCountry(), company.getCity(), company.getDistrict());
        UblXmlBuilder.Party counterpartyParty = resolveCounterparty(dn);

        // bkz. GIB_GONDERIM_DENETIM_RAPORU.md BULGA-4 - Sales/PurchaseInvoiceService#sendToGib
        // ile AYNI ön-kontrol: Uyumsoft geçersiz VKN/TCKN'yi anlaşılmaz bir hatayla reddeder;
        // entegratöre gitmeden önce yerelde MOD-11/VKN sağlama basamağı doğrulanır.
        if (counterpartyParty != null && counterpartyParty.taxNumber() != null) {
            String tn = counterpartyParty.taxNumber().trim();
            if ((tn.matches("\\d{10}") || tn.matches("\\d{11}")) && !TcknValidator.isValidTcknOrVkn(tn)) {
                dn.setState(DeliveryNoteState.HATA_ALINDI);
                dn.setGibErrorMessage(
                        "Karşı tarafın VKN/TCKN'si (" + tn + ") geçersiz (sağlama/kontrol hanesi hatalı). "
                        + "GİB'e gönderilmeden önce cari karttaki VKN/TCKN'yi düzeltin.");
                DeliveryNote savedInvalid = deliveryNoteRepository.save(dn);
                // bkz. yukarıdaki normal akışın sonundaki AYNI satır - mapper controller'da
                // TRANSACTION DIŞINDA `dn.getItems()`i okuyor, erken dönüşte de initialize
                // edilmezse LazyInitializationException (500) fırlar.
                Hibernate.initialize(savedInvalid.getItems());
                return savedInvalid;
            }
        }

        Map<Long, Product> productsById = new HashMap<>();
        for (DeliveryNoteItem item : dn.getItems()) {
            if (item.getProductId() != null && !productsById.containsKey(item.getProductId())) {
                productRepository.findById(item.getProductId()).ifPresent(p -> productsById.put(p.getId(), p));
            }
        }
        List<UblXmlBuilder.Line> lines = new ArrayList<>();
        for (DeliveryNoteItem item : dn.getItems()) {
            Product product = productsById.get(item.getProductId());
            lines.add(new UblXmlBuilder.Line(
                    product == null ? null : product.getStockCode(),
                    product == null ? null : product.getProductName(),
                    product == null ? null : unitService.eInvoiceUnit(dn.getCompanyId(), product.getUnit()),
                    item.getQuantity(), item.getUnitPrice(), null, null, null));
        }

        String uuid = dn.getEttn() != null ? dn.getEttn() : UblXmlBuilder.newUuid();
        boolean weAreSender = dn.getDirection() == Direction.SALES;
        // bkz. PROGRESS madde 153 — GİB "İrsaliye sevk tarihi bulunamadı": fiili sevk tarihi
        // (yoksa irsaliye tarihi) <cac:Despatch>/<cbc:ActualDespatchDate> olarak yazılır.
        java.time.LocalDate actualDespatch = dn.getActualShipDate() != null
                ? dn.getActualShipDate().toLocalDate()
                : dn.getDeliveryDate();
        String xml = ublXmlBuilder.buildDespatchAdviceXml(
                dn.getDeliveryNoteNumber(), uuid, dn.getDeliveryDate(), "TRY",
                weAreSender ? companyParty : counterpartyParty,
                weAreSender ? counterpartyParty : companyParty,
                lines, actualDespatch);

        EInvoiceIntegratorClient.IntegratorSendResult result = eInvoiceIntegratorClient.send(
                dn.getCompanyId(), EInvoiceIntegratorClient.DocumentKind.DESPATCH_ADVICE, "TEMELIRSALIYE", xml);

        dn.setEttn(uuid);
        dn.setIntegratorSentAt(LocalDateTime.now());
        if (result.success()) {
            dn.setState(DeliveryNoteState.ONAYLANDI);
            dn.setGibErrorMessage(null);
        } else {
            dn.setState(DeliveryNoteState.HATA_ALINDI);
            dn.setGibErrorMessage(result.errorMessage());
        }
        eDocumentDetailService.recordSend(dn.getCompanyId(),
                com.serp.domain.edocument.EDocumentType.DESPATCH_ADVICE, dn.getId(), "TEMELIRSALIYE",
                eInvoiceIntegratorClient.activeProviderCode(dn.getCompanyId()), uuid, xml, result);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. {@code DeliveryNote.partyType/partyId}'e göre karşı tarafı (Müşteri/Tedarikçi)
     * UBL {@code Party} şekline çözer - {@link #sendToGib}'in hem SALES hem PURCHASE yönü için
     * ORTAK kullandığı yardımcı. */
    private UblXmlBuilder.Party resolveCounterparty(DeliveryNote dn) {
        if (dn.getPartyType() == PartyType.CUSTOMER) {
            Customer customer = dn.getPartyId() == null ? null : customerRepository.findById(dn.getPartyId()).orElse(null);
            String address = dn.getShippingAddressId() == null
                    ? null
                    : partyAddressRepository
                            .findByIdAndCompanyIdAndIsDeletedFalse(dn.getShippingAddressId(), dn.getCompanyId())
                            .map(com.serp.domain.common.PartyAddress::getFullAddress)
                            .orElse(null);
            return new UblXmlBuilder.Party(
                    customer == null ? null : customer.getTaxNumber(),
                    customer == null ? null : customer.getCompanyName(),
                    customer == null ? null : customer.getTaxOffice(),
                    address);
        }
        Supplier supplier = dn.getPartyId() == null ? null : supplierRepository.findById(dn.getPartyId()).orElse(null);
        return new UblXmlBuilder.Party(
                supplier == null ? null : supplier.getTaxNumber(),
                supplier == null ? null : supplier.getCompanyName(),
                supplier == null ? null : supplier.getTaxOffice(),
                null);
    }

    /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 4 - "[Sorgula]: Entegratörden belgenin
     * son UUID durumunu çeker; statüyü GIB_ONAYLANDI, GIB_REDDEDILDI veya KISMI_ONAYLANDI olarak
     * günceller." Eski rastgele simülasyon (bkz. git geçmişi - %70/%15/%15) YERİNE artık GERÇEK
     * bir {@link EInvoiceIntegratorClient#query} çağrısı yapılır; entegratör yapılandırılmamışsa
     * (bkz. {@link #sendToGib} ile AYNI ilke) hata döner - sessiz simülasyona DÖNÜLMEDİ. Yalnızca
     * GERÇEKTEN gönderilmiş (integratorSentAt dolu) bir belge için anlamlıdır. */
    @Transactional
    public DeliveryNote sorgula(Long id) {
        DeliveryNote dn = get(id);
        assertSalesDirection(dn, "Gelen (alış) irsaliye sorgulanmaz; alıcı yanıtını siz verirsiniz.");
        if (dn.getState() != DeliveryNoteState.ONAYLANDI || dn.getIntegratorSentAt() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Yalnızca gerçekten gönderilmiş (Onaylandı + entegratöre iletilmiş) irsaliye sorgulanabilir: id=" + id);
        }
        String queryId = eDocumentDetailService.queryIdentifier(dn.getCompanyId(),
                com.serp.domain.edocument.EDocumentType.DESPATCH_ADVICE, id, dn.getEttn());
        EInvoiceIntegratorClient.IntegratorQueryResult result =
                eInvoiceIntegratorClient.query(dn.getCompanyId(), EInvoiceIntegratorClient.DocumentKind.DESPATCH_ADVICE, queryId);
        if (!result.success()) {
            throw new BusinessRuleViolationException("İrsaliye sorgulanamadı: " + result.errorMessage());
        }
        eDocumentDetailService.recordQuery(dn.getCompanyId(),
                com.serp.domain.edocument.EDocumentType.DESPATCH_ADVICE, id, result);
        if ("ACCEPTED".equals(result.status())) {
            eDocumentDetailService.attachOfficialOutput(dn.getCompanyId(),
                    com.serp.domain.edocument.EDocumentType.DESPATCH_ADVICE, id,
                    eInvoiceIntegratorClient.fetchOfficialOutput(dn.getCompanyId(),
                            EInvoiceIntegratorClient.DocumentKind.DESPATCH_ADVICE, queryId));
        }
        DeliveryNote saved = applyRemoteStatus(dn, result.status());
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. {@link #sorgula} javadoc'u - ORTAK statü-uygulama mantığı; {@link
     * com.serp.web.EInvoiceWebhookController} tarafından da (entegratörün kendi PUSH ettiği
     * webhook bildirimi için) kullanılır - tek fark tetikleyicinin kendi ÇEKtiğimiz bir sorgu mu
     * yoksa entegratörün İTTİĞİ bir webhook mu olması; iş sonucu (state geçişi, Karantina stok
     * hareketi) BİREBİR AYNIDIR. */
    public DeliveryNote applyRemoteStatus(DeliveryNote dn, String status) {
        // bkz. EInvoiceWebhookController#applyInvoiceStatus ile AYNI - "ACCEPTED"/"APPROVED"
        // gerçek dünyada entegratöre göre değişen eşanlamlı sözcükler.
        return switch (status) {
            case "ACCEPTED", "APPROVED" -> resolveAccepted(dn, true);
            case "PARTIAL" -> resolveAccepted(dn, false);
            case "REJECTED" -> resolveRejected(dn);
            case "PENDING" -> deliveryNoteRepository.save(dn);
            default -> throw new BusinessRuleViolationException("Entegratörden bilinmeyen durum döndü: " + status);
        };
    }

    /** bkz. {@link com.serp.web.EInvoiceWebhookController} - webhook'un ETTN ile bulduğu belgeyi
     * (halihazırda ONAYLANDI + gönderilmiş olmalı) sonuca uygular; zaten sonuçlanmışsa (idempotency,
     * bkz. controller) buraya hiç ÇAĞRILMAZ. */
    @Transactional
    public DeliveryNote receiveWebhookStatus(Long id, String status) {
        DeliveryNote dn = get(id);
        DeliveryNote saved = applyRemoteStatus(dn, status);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    private DeliveryNote transitionTo(Long id, DeliveryNoteState target) {
        DeliveryNote dn = get(id);
        workflowEngine.assertTransition(dn.getCompanyId(), DOC_TYPE, dn.getState().name(), target.name(), dn);
        dn.setState(target);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. {@link #sorgula} javadoc'u - Tam Kabul (fullAcceptance=true) -&gt; GIB_ONAYLANDI,
     * Kısmi Kabul (false) -&gt; KISMI_ONAYLANDI (bkz. DeliveryNoteState "KISMI_ONAYLANDI'nın
     * geri gelmesi" notu - V45'te KESINLESTI'ye birleştirilmişti, bu master promptla AYRIŞTI);
     * kalem-bazlı accepted/rejected miktar ve Karantina stok hareketi mantığı DEĞİŞMEDEN çalışır. */
    private DeliveryNote resolveAccepted(DeliveryNote dn, boolean fullAcceptance) {
        dn.setState(fullAcceptance ? DeliveryNoteState.GIB_ONAYLANDI : DeliveryNoteState.KISMI_ONAYLANDI);
        if (fullAcceptance) {
            for (DeliveryNoteItem item : dn.getItems()) {
                item.setAcceptedQuantity(item.getQuantity());
                item.setRejectedQuantity(BigDecimal.ZERO);
            }
            return deliveryNoteRepository.save(dn);
        }
        return applyPartialAcceptance(dn);
    }

    /** bkz. sınıf yorumu - "Sorgula" simülasyonu: Tam Red - "Mal Geri Dönüyor". Çıkışı yapılmış
     * stok SATILABİLİR stoğa değil Karantina'ya (bkz. StockMovementService#recordToQuarantine)
     * döner; SATIN ALMA (Direction.PURCHASE) yönünde ise (biz GÖNDEREN değil ALAN taraf
     * olduğumuzdan) ilgili mantık simetriktir ama bu görevde yalnızca SATIŞ (mal bize geri
     * dönüyor) senaryosu somut olarak ele alınmıştır (Satın Alma tarafında "iade" zaten ayrı,
     * mevcut İade modülüyle - bkz. madde 61 - yönetilir). */
    private DeliveryNote resolveRejected(DeliveryNote dn) {
        dn.setState(DeliveryNoteState.GIB_REDDEDILDI);
        if (dn.getDirection() == Direction.SALES) {
            for (DeliveryNoteItem item : dn.getItems()) {
                item.setRejectedQuantity(item.getQuantity());
                item.setAcceptedQuantity(BigDecimal.ZERO);
                item.setRejectionReason("Alıcı tarafından reddedildi");
                stockMovementService.recordToQuarantine(
                        dn.getCompanyId(), item.getProductId(), dn.getWarehouseId(),
                        StockMovementType.IRSALIYE_RED_KARANTINA, dn.getId(), baseUnitQuantity(item), item.getUnitPrice());
            }
        }
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        // bkz. PROGRESS madde 129 BUG-4 - GİB TAM RED: bağlı sipariş(ler)de dispatched_quantity
        // geri düşer, rezervasyon yeniden kurulur ve sipariş statüsü APPROVED/PARTIALLY_FULFILLED'a
        // yeniden hesaplanır (askıda FULFILLED kalmaz). Sipariş bağı yoksa no-op.
        orderFulfillmentService.onDeliveryNoteReversed(saved);
        return saved;
    }

    /** bkz. sınıf yorumu - "GİB'e Gönder / Sorgula" simülasyonu: Kısmi Kabul (state artık
     * KESINLESTI - bkz. {@link #resolveAccepted}) - EN AZ 1 kalemde gerçek bir eksik olacak
     * şekilde rastgele kalem(ler) seçilir, o kalemlerin %10-%50'si arası eksik/hasarlı sayılır;
     * fark (SALES yönünde) tek bir ACID transaction içinde Karantina'ya yazılır. */
    /** Entegratör kısmi kabul durumunu bildirir ama kalem miktarlarını vermez; miktar UYDURULMAZ. Kalemler tam kabul görünür,
     * gerçek miktarlar alıcının irsaliye yanıtına bakılarak {@link #recordBuyerQuantities} ile girilir. */
    private DeliveryNote applyPartialAcceptance(DeliveryNote dn) {
        for (DeliveryNoteItem item : dn.getItems()) {
            item.setAcceptedQuantity(item.getQuantity());
            item.setRejectedQuantity(BigDecimal.ZERO);
            item.setRejectionReason(null);
        }
        return deliveryNoteRepository.save(dn);
    }

    /** Satış irsaliyesinde kısmi kabul sonrası alıcının bildirdiği gerçek kabul miktarlarını işler: reddedilen fark karantinaya alınır,
     * bağlı siparişte sevk miktarı düşer. Yalnızca bir kez (miktar henüz girilmemişken) yapılabilir. */
    @Transactional
    public DeliveryNote recordBuyerQuantities(Long id, java.util.Map<Long, BigDecimal> acceptedByItemId, String reason) {
        DeliveryNote dn = get(id);
        if (dn.getDirection() != Direction.SALES || dn.getState() != DeliveryNoteState.KISMI_ONAYLANDI) {
            throw new BusinessRuleViolationException("Kabul miktarları yalnızca Kısmi Onaylı giden irsaliyede girilir.");
        }
        if (dn.getItems().stream().anyMatch(it -> nz(it.getRejectedQuantity()).signum() > 0)) {
            throw new BusinessRuleViolationException("Bu irsaliyenin kabul miktarları zaten girilmiş.");
        }
        boolean any = false;
        for (DeliveryNoteItem item : dn.getItems()) {
            BigDecimal accepted = acceptedByItemId.getOrDefault(item.getId(), item.getQuantity());
            if (accepted.signum() < 0 || accepted.compareTo(item.getQuantity()) > 0) {
                throw new BusinessRuleViolationException("Kabul edilen miktar 0 ile irsaliye miktarı arasında olmalıdır.");
            }
            BigDecimal rejected = item.getQuantity().subtract(accepted);
            item.setAcceptedQuantity(accepted);
            item.setRejectedQuantity(rejected);
            item.setRejectionReason(rejected.signum() > 0 ? (reason == null || reason.isBlank() ? "Alıcı eksik/hasarlı bildirdi" : reason) : null);
            if (rejected.signum() > 0) {
                any = true;
                BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
                stockMovementService.recordToQuarantine(dn.getCompanyId(), item.getProductId(), dn.getWarehouseId(),
                        StockMovementType.KISMI_KABUL_KARANTINA, dn.getId(), rejected.multiply(multiplier), item.getUnitPrice());
            }
        }
        if (!any) {
            throw new BusinessRuleViolationException("Kısmi kabul için en az bir kalemde reddedilen miktar olmalıdır.");
        }
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        orderFulfillmentService.onDeliveryNotePartiallyRejected(saved);
        Hibernate.initialize(saved.getItems());
        return saved;
    }


    /** bkz. GÖREV bölüm 3 "Aksiyon Detayları" - "REDDEDILDI (Yeni İrsaliye Oluştur)": eski
     * reddedilen belge DEĞİŞTİRİLMEDEN kopyalanır, {@code originalDeliveryNoteId} ilişkisi
     * kurularak TASLAK statüsünde YENİ bir irsaliye oluşturulur - stok hareketi BURADA
     * TEKRAR OLUŞMAZ (orijinal belgenin reddi zaten Karantina'ya kayıt düşürmüştü, bkz.
     * {@link #resolveRejected}; bu YENİ taslak yalnızca İÇERİK kopyasıdır, henüz gerçek bir
     * sevkiyat değildir - stok, bu taslak Onayla/GİB akışından TEKRAR geçtiğinde normal
     * şekilde hareket eder, bkz. {@link #create}/state machine). */
    @Transactional
    public DeliveryNote copyAsNewDraft(Long originalId) {
        DeliveryNote original = get(originalId);
        // bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - "[Kopyala/Yenile]" hem
        // GIB_REDDEDILDI hem IPTAL_EDILDI (status=CANCELLED) satırlarında listeleniyor.
        boolean copyable = original.getState() == DeliveryNoteState.GIB_REDDEDILDI
                || original.getStatus() == DeliveryNoteStatus.CANCELLED;
        if (!copyable) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Yalnızca GİB Reddedildi veya İptal Edildi durumundaki irsaliye kopyalanabilir: id=" + originalId);
        }
        DeliveryNote copy = new DeliveryNote();
        copy.setCompanyId(original.getCompanyId());
        copy.setDirection(original.getDirection());
        copy.setDeliveryNoteNumber(nextDraftCopyNumber(original));
        copy.setPartyType(original.getPartyType());
        copy.setPartyId(original.getPartyId());
        copy.setWarehouseId(original.getWarehouseId());
        copy.setDeliveryDate(java.time.LocalDate.now());
        copy.setShippingAddressId(original.getShippingAddressId());
        copy.setVehiclePlate(original.getVehiclePlate());
        copy.setCarrierTaxNumber(original.getCarrierTaxNumber());
        copy.setDriverName(original.getDriverName());
        copy.setSource(original.getSource());
        copy.setStatus(DeliveryNoteStatus.OPEN);
        copy.setState(DeliveryNoteState.TASLAK);
        copy.setOriginalDeliveryNoteId(original.getId());
        copy.setCreatedAt(LocalDateTime.now());
        // bkz. #create - bir kopya, orijinalinden BAĞIMSIZ yeni bir belgedir, kendi ETTN'ini alır.
        copy.setEttn(java.util.UUID.randomUUID().toString());
        List<DeliveryNoteItem> copiedItems = new ArrayList<>();
        for (DeliveryNoteItem src : original.getItems()) {
            DeliveryNoteItem item = new DeliveryNoteItem();
            item.setDeliveryNote(copy);
            item.setProductId(src.getProductId());
            // bkz. GÖREV bölüm 3 - reddedilen İÇERİK aynen kopyalanır (miktar/fiyat DEĞİŞMEZ);
            // kabul/red alanları YENİ taslakta anlamsız olduğundan sıfırlanır.
            item.setQuantity(src.getQuantity());
            item.setUnitPrice(src.getUnitPrice());
            item.setUnitMultiplier(src.getUnitMultiplier());
            item.setIsSecondaryUnit(src.getIsSecondaryUnit());
            item.setNotes(src.getNotes());
            copiedItems.add(item);
        }
        copy.getItems().addAll(copiedItems);
        // bkz. {@link #create} yorumu - kök nedeni düzeltildikten SONRA (stok artık YALNIZCA
        // {@link #approveInternal}de uygulanır, create()'te DEĞİL) bu metot da DOĞAL olarak
        // tutarlı hale geldi: kopya TASLAK'ta doğar, stok HİÇ uygulanmaz - kopya kendi
        // Onaya Gönder/Onayla akışından geçtiğinde stok DOĞRU noktada (approveInternal)
        // uygulanacaktır. (Eskiden burada geçici bir "applyStock() çağır" düzeltmesi vardı -
        // o, kök nedeni değil SEMPTOMU gideren bir yamaydı; kök neden düzeltilince gereksiz
        // kaldığından KALDIRILDI - bkz. PROGRESS.md.)
        DeliveryNote saved = deliveryNoteRepository.save(copy);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    private String nextDraftCopyNumber(DeliveryNote original) {
        String numberingFormatKey = original.getDirection() == Direction.SALES ? "SALES_DN_NUMBERING_FORMAT" : "PURCH_DN_NUMBERING_FORMAT";
        return documentNumberingService.generate(original.getCompanyId(), numberingFormatKey, "IRS", deliveryNoteRepository.count() + 1);
    }
}
