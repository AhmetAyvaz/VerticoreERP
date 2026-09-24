package com.serp.service.wms;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.domain.wms.WmsTriggerType;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventPublisher;
import com.serp.events.DomainEventType;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.service.DocumentChainService;
import java.math.BigDecimal;
import java.util.List;
import org.hibernate.Hibernate;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 141 FAZ 4 - Kritik uyarı: "mevcut çalışan Stok, Muhasebe ve Satın Alma /
 * Satış modülleri ASLA bozulmayacak". Bu sınıf {@link DomainEventPublisher}'ı implemente ederek
 * Spring'in zaten var olan {@code List<DomainEventPublisher>} otomatik toplama mekanizmasına
 * (bkz. {@code DomainEventDispatcher}) katılır - dispatcher'ın KENDİSİNE HİÇ dokunulmadı, ve
 * dispatcher her publisher'ı ayrı try/catch ile yalıttığından buradaki HERHANGİ bir hata
 * İrsaliye/muhasebe akışını ASLA etkilemez (best-effort, after-commit).
 *
 * <p>Yalnızca {@link DomainEventType#DELIVERY_NOTE_CREATED} ile ilgilenir: İrsaliye'nin deposunda
 * ilgili staging bayrağı (giriş yönünde {@code hasInboundStaging}, çıkış yönünde
 * {@code hasOutboundStaging}) VE tetikleme türü {@code INVOICE} ise, arka planda TASLAK bir
 * {@link WmsInboundHeader}/{@link WmsOutboundHeader} + İrsaliye'ye giden {@code
 * wms_document_relations} kaydı doğurur. Fiziki lokasyon bakiyesi bu noktada DEĞİL, depo
 * görevlisi WMS ekranında Kabul/Sevkiyat işlemini FİİLEN tamamladığında değişir (bkz.
 * {@link WmsInboundService#complete}/{@link WmsOutboundService#dispatch}) - bu dinleyici yalnızca
 * PENDING bir taslak doğurur, hiçbir stok/muhasebe etkisi YARATMAZ.
 */
@Component
public class WmsAutoDraftListener implements DomainEventPublisher {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final WarehouseRepository warehouseRepository;
    private final WmsDocumentRelationRepository documentRelationRepository;
    private final WmsInboundService wmsInboundService;
    private final WmsOutboundService wmsOutboundService;

    public WmsAutoDraftListener(
            DeliveryNoteRepository deliveryNoteRepository,
            WarehouseRepository warehouseRepository,
            WmsDocumentRelationRepository documentRelationRepository,
            // bkz. sınıf yorumu - WmsInboundService → StockMovementService → DomainEventDispatcher
            // → List<DomainEventPublisher> (bu sınıfı da içerir) zinciri DAİRESEL bağımlılık
            // yaratır; @Lazy proxy ile ilk gerçek kullanıma ertelenir (bootstrap SIRASI sorunu
            // - runtime davranışı ETKİLENMEZ).
            @Lazy WmsInboundService wmsInboundService,
            @Lazy WmsOutboundService wmsOutboundService) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.warehouseRepository = warehouseRepository;
        this.documentRelationRepository = documentRelationRepository;
        this.wmsInboundService = wmsInboundService;
        this.wmsOutboundService = wmsOutboundService;
    }

    @Override
    // bkz. test.md WARNING-10 - commit-sonrası dağıtımda taze işlem DomainEventDispatcher
    // tarafından sağlanır (dispatchInFreshTransaction); burada REQUIRED yeterli.
    @Transactional
    public void publish(DomainEvent event) {
        if (event.type() != DomainEventType.DELIVERY_NOTE_CREATED) {
            return;
        }
        Object rawId = event.payload().get("deliveryNoteId");
        if (rawId == null) {
            return;
        }
        Long deliveryNoteId = Long.valueOf(rawId.toString());
        DeliveryNote dn = deliveryNoteRepository.findById(deliveryNoteId).orElse(null);
        if (dn == null || dn.getWarehouseId() == null) {
            return;
        }
        // bkz. test.md 2. tur BUG-R2-008 - DELIVERY_NOTE_CREATED aynı irsaliye için birden çok kez
        // yayılırsa (retry / yeniden dispatch) İKİNCİ bir WMS taslağı doğuyordu → operatör her
        // ikisini de tamamlarsa ÇİFT stok girişi/çıkışı. Bu irsaliyeye bağlı bir WMS ilişkisi
        // zaten varsa hiçbir şey yapma (idempotent).
        if (!documentRelationRepository
                .findByRelatedDocumentTypeAndRelatedDocumentId(DocumentChainService.DELIVERY_NOTE, deliveryNoteId)
                .isEmpty()) {
            return;
        }
        Warehouse warehouse = warehouseRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(dn.getWarehouseId(), dn.getCompanyId())
                .orElse(null);
        if (warehouse == null) {
            return;
        }
        Hibernate.initialize(dn.getItems());

        switch (dn.getDirection()) {
            case PURCHASE -> {
                // bkz. sınıf yorumu - PURCHASE yönü (mal bize GELİYOR) = Mal Kabul.
                if (Boolean.TRUE.equals(warehouse.getHasInboundStaging()) && warehouse.getInboundTriggerType() != WmsTriggerType.INVOICE) {
                    WmsInboundHeader draft = new WmsInboundHeader();
                    draft.setWarehouseId(warehouse.getId());
                    draft.setPartyType(dn.getPartyType());
                    draft.setPartyId(dn.getPartyId());
                    draft.setNotes("Otomatik oluşturuldu - İrsaliye " + safeNumber(dn));
                    List<WmsInboundItem> items = dn.getItems().stream().map(this::toInboundItem).toList();
                    if (!items.isEmpty()) {
                        wmsInboundService.create(dn.getCompanyId(), dn.getCreatedBy(), draft, items,
                                com.serp.service.DocumentChainService.DELIVERY_NOTE, dn.getId());
                    }
                }
            }
            case SALES -> {
                // bkz. sınıf yorumu - SALES yönü (mal bizden ÇIKIYOR) = Sevkiyat.
                if (Boolean.TRUE.equals(warehouse.getHasOutboundStaging()) && warehouse.getOutboundTriggerType() != WmsTriggerType.INVOICE) {
                    WmsOutboundHeader draft = new WmsOutboundHeader();
                    draft.setWarehouseId(warehouse.getId());
                    draft.setPartyType(dn.getPartyType());
                    draft.setPartyId(dn.getPartyId());
                    draft.setNotes("Otomatik oluşturuldu - İrsaliye " + safeNumber(dn));
                    List<WmsOutboundItem> items = dn.getItems().stream().map(this::toOutboundItem).toList();
                    if (!items.isEmpty()) {
                        wmsOutboundService.create(dn.getCompanyId(), dn.getCreatedBy(), draft, items,
                                com.serp.service.DocumentChainService.DELIVERY_NOTE, dn.getId());
                    }
                }
            }
        }
    }

    private WmsInboundItem toInboundItem(DeliveryNoteItem src) {
        WmsInboundItem it = new WmsInboundItem();
        it.setProductId(src.getProductId());
        it.setExpectedQty(baseUnitQuantity(src));
        // bkz. PROGRESS madde 168 - canlı bulgu: İrsaliye kaleminde zaten biliniyorsa (örn. Mal
        // Kabul irsaliyesinde tedarikçi lotu girilmişse) taşınır; depo görevlisi Mal Kabul
        // ekranında düzeltebilir/doldurabilir.
        it.setLotNo(src.getLotNo());
        it.setSerialNo(src.getSerialNo());
        it.setExpiryDate(src.getExpiryDate());
        // bkz. PROGRESS madde 196 - fiili mal kabul anında sipariş rezervasyonunu/qty_on_way'ini
        // güncellemek için (İrsaliye onayında DEĞİL, staging açık depoda).
        it.setSourceOrderItemId(src.getSourceOrderItemId());
        return it;
    }

    private WmsOutboundItem toOutboundItem(DeliveryNoteItem src) {
        WmsOutboundItem it = new WmsOutboundItem();
        it.setProductId(src.getProductId());
        it.setExpectedQty(baseUnitQuantity(src));
        // bkz. PROGRESS madde 168 - kullanıcı önceden Lot No belirttiyse taşınır; boşsa dispatch()
        // FEFO uygular.
        it.setLotNo(src.getLotNo());
        // bkz. PROGRESS madde 196 - fiili sevkiyat anında sipariş rezervasyonunu güncellemek için
        // (İrsaliye onayında DEĞİL, staging açık depoda).
        it.setSourceOrderItemId(src.getSourceOrderItemId());
        return it;
    }

    /** bkz. PROGRESS madde 170 - canlı bulgu: bu taslak eskiden İrsaliye kaleminin GİRİLEN birimdeki
     * ({@code quantity}) ham değerini kullanıyordu - İkincil Birim (KOLİ vb, madde 46) veya değişken
     * tartılı (madde 134) bir satırda depo görevlisine YANLIŞ (küçük) bir "beklenen miktar"
     * gösteriyor, kabul edilirse gerçek stok GERÇEK miktarın 1/çarpan'ı kadar hatalı oluyordu.
     * {@code DeliveryNoteService#baseUnitQuantity} ile AYNI mantık (stok DAİMA Ana Birim cinsinden
     * hareket eder) - doğrudan Fatura kaynaklı taslaklar (PurchaseInvoiceService/SalesInvoiceService)
     * bunu zaten uyguluyordu, yalnızca bu İrsaliye kaynaklı yol atlanmıştı. */
    private static BigDecimal baseUnitQuantity(DeliveryNoteItem item) {
        BigDecimal qty = item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity();
        if (item.getCatchWeight() != null && item.getCatchWeight().signum() > 0) {
            return item.getCatchWeight();
        }
        BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
        return qty.multiply(multiplier);
    }

    private static String safeNumber(DeliveryNote dn) {
        return dn.getDeliveryNoteNumber() == null ? ("#" + dn.getId()) : dn.getDeliveryNoteNumber();
    }
}
