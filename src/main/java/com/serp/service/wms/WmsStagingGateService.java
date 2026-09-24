package com.serp.service.wms;

import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.wms.WmsDocumentRelation;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsInboundStatus;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.domain.wms.WmsOutboundStatus;
import com.serp.domain.wms.WmsTriggerType;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Depo "Girişte Mal Kabul Zemini Var mı?" / "Çıkışta Sevkiyat Zemini Var mı?" bayraklarının TEK
 * gerçek karar noktası. Bu bayraklardan biri açıksa, İrsaliye/Fatura akışı KENDİ stok hareketini
 * (recordIn/recordOut) ÜRETMEZ - stok yalnızca {@link WmsInboundService#complete}/
 * {@link WmsOutboundService#dispatch}'te, depo görevlisinin fiilen Mal Kabul/Sevkiyat işlemini
 * TAMAMLAMASIYLA oluşur. Öncesinde bu iki karar noktası birbirinden habersizdi: İrsaliye onayı
 * (veya doğrudan Fatura'nın efatura/confirm/onay adımı) HER ZAMAN stoğu uyguluyordu, WMS
 * tamamlama/sevk de AYRICA uyguluyordu - aynı fiziki hareket iki kez sayılıyordu (çift artış/çift
 * azalış). Bu sınıf, hem İrsaliye kaynaklı (taslağı zaten {@link WmsAutoDraftListener} doğurmuştur)
 * hem doğrudan Fatura kaynaklı (taslağı burada idempotent olarak doğurur) akışlar için TEK karar
 * mantığını barındırır.
 */
@Service
public class WmsStagingGateService {

    private final WarehouseRepository warehouseRepository;
    private final WmsDocumentRelationRepository documentRelationRepository;
    private final WmsInboundService wmsInboundService;
    private final WmsOutboundService wmsOutboundService;

    public WmsStagingGateService(
            WarehouseRepository warehouseRepository,
            WmsDocumentRelationRepository documentRelationRepository,
            WmsInboundService wmsInboundService,
            WmsOutboundService wmsOutboundService) {
        this.warehouseRepository = warehouseRepository;
        this.documentRelationRepository = documentRelationRepository;
        this.wmsInboundService = wmsInboundService;
        this.wmsOutboundService = wmsOutboundService;
    }

    public Warehouse findWarehouse(Long companyId, Long warehouseId) {
        if (warehouseId == null) {
            return null;
        }
        return warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(warehouseId, companyId).orElse(null);
    }

    /** Girişte Mal Kabul zemini açık mı (belge türünden bağımsız; irsaliye/iade/stok fişi için). */
    public boolean isInboundDeferred(Warehouse warehouse) {
        return warehouse != null && Boolean.TRUE.equals(warehouse.getHasInboundStaging());
    }

    /** Çıkışta Sevkiyat zemini açık mı (belge türünden bağımsız). */
    public boolean isOutboundDeferred(Warehouse warehouse) {
        return warehouse != null && Boolean.TRUE.equals(warehouse.getHasOutboundStaging());
    }

    private static WmsTriggerType trigger(Warehouse warehouse, boolean inbound) {
        return inbound ? warehouse.getInboundTriggerType() : warehouse.getOutboundTriggerType();
    }

    /** Faturanın stoğu WMS fişine ertelemesi: zemin açıkken kural INVOICE ise her fatura, FIRST_DOCUMENT ise
     * irsaliyeye bağlı olmayan fatura WMS fişi doğurur; DELIVERY_NOTE kuralında fatura stok
     * hareketi üretmez ({@link #invoiceSkipsStock}). */
    public boolean invoiceDeferred(Warehouse warehouse, boolean inbound, boolean fromDeliveryNote) {
        if (warehouse == null || !(inbound ? isInboundDeferred(warehouse) : isOutboundDeferred(warehouse))) {
            return false;
        }
        return switch (trigger(warehouse, inbound)) {
            case INVOICE -> true;
            case FIRST_DOCUMENT, ORDER -> !fromDeliveryNote;
            case DELIVERY_NOTE -> false;
        };
    }

    /** Zemin açık ve kural DELIVERY_NOTE ise stok yalnız irsaliyeyle hareket eder; fatura hareket üretmez. */
    public boolean invoiceSkipsStock(Warehouse warehouse, boolean inbound) {
        return warehouse != null
                && (inbound ? isInboundDeferred(warehouse) : isOutboundDeferred(warehouse))
                && trigger(warehouse, inbound) == WmsTriggerType.DELIVERY_NOTE;
    }

    /** bkz. sınıf yorumu - İrsaliye kaynaklı akışta taslak {@link WmsAutoDraftListener}'da zaten
     * doğduğu için burada TEKRAR oluşturulmaz (idempotent kontrol); yalnızca DOĞRUDAN
     * (İrsaliyesiz) Satın Alma Faturası akışı için bir Mal Kabul taslağı doğurur. */
    public void ensureInboundDraftForInvoice(Long companyId, Long userId, Warehouse warehouse, String relatedDocumentType,
            Long relatedDocumentId, PartyType partyType, Long partyId, String docNumber, List<InvoiceStagingLine> lines) {
        if (alreadyLinked(relatedDocumentType, relatedDocumentId)) {
            return;
        }
        List<WmsInboundItem> items = lines.stream()
                .filter(l -> l.quantity() != null && l.quantity().signum() > 0)
                .map(l -> {
                    WmsInboundItem it = new WmsInboundItem();
                    it.setProductId(l.productId());
                    it.setExpectedQty(l.quantity());
                    // bkz. PROGRESS madde 168 - kaynak belgede zaten biliniyorsa (örn. Satın Alma
                    // Faturasında girilmiş Lot/SKT) Mal Kabul taslağına taşınır; depo görevlisi
                    // Mal Kabul ekranında da düzeltebilir/doldurabilir.
                    it.setLotNo(l.lotNo());
                    it.setSerialNo(l.serialNo());
                    it.setProductionDate(l.productionDate());
                    it.setExpiryDate(l.expiryDate());
                    it.setSupplierBatchRef(l.supplierBatchRef());
                    // bkz. PROGRESS madde 198 - GERÇEK mal kabul anında bağlı Sipariş'e ulaşmak için.
                    it.setSourceOrderItemId(l.sourceOrderItemId());
                    return it;
                })
                .toList();
        if (items.isEmpty()) {
            return;
        }
        WmsInboundHeader draft = new WmsInboundHeader();
        draft.setWarehouseId(warehouse.getId());
        draft.setPartyType(partyType);
        draft.setPartyId(partyId);
        draft.setNotes("Otomatik oluşturuldu - Fatura " + docNumber);
        wmsInboundService.create(companyId, userId, draft, items, relatedDocumentType, relatedDocumentId);
    }

    /** bkz. {@link #ensureInboundDraftForInvoice} - simetriği, doğrudan Satış Faturası için. */
    public void ensureOutboundDraftForInvoice(Long companyId, Long userId, Warehouse warehouse, String relatedDocumentType,
            Long relatedDocumentId, PartyType partyType, Long partyId, String docNumber, List<InvoiceStagingLine> lines) {
        if (alreadyLinked(relatedDocumentType, relatedDocumentId)) {
            return;
        }
        List<WmsOutboundItem> items = lines.stream()
                .filter(l -> l.quantity() != null && l.quantity().signum() > 0)
                .map(l -> {
                    WmsOutboundItem it = new WmsOutboundItem();
                    it.setProductId(l.productId());
                    it.setExpectedQty(l.quantity());
                    // bkz. PROGRESS madde 168 - kullanıcı önceden Lot No belirttiyse taşınır; boşsa
                    // WmsOutboundService#dispatch FEFO uygular.
                    it.setLotNo(l.lotNo());
                    // bkz. PROGRESS madde 197 - GERÇEK sevkiyat anında bağlı Sipariş'e ulaşmak için.
                    it.setSourceOrderItemId(l.sourceOrderItemId());
                    return it;
                })
                .toList();
        if (items.isEmpty()) {
            return;
        }
        WmsOutboundHeader draft = new WmsOutboundHeader();
        draft.setWarehouseId(warehouse.getId());
        draft.setPartyType(partyType);
        draft.setPartyId(partyId);
        draft.setNotes("Otomatik oluşturuldu - Fatura " + docNumber);
        wmsOutboundService.create(companyId, userId, draft, items, relatedDocumentType, relatedDocumentId);
    }

    private boolean alreadyLinked(String relatedDocumentType, Long relatedDocumentId) {
        return !documentRelationRepository
                .findByRelatedDocumentTypeAndRelatedDocumentId(relatedDocumentType, relatedDocumentId)
                .isEmpty();
    }

    /** bkz. DeliveryNoteService#cancel/#rejectApprovalInternal - İrsaliye'nin kendi stok hareketi
     * ERTELENMİŞSE (staging açık), o İrsaliye'nin reverseStock()'u ÇAĞRILMAMALI (zaten hiç
     * uygulanmamış bir hareketi "geri almak" hayali bir kayıt yaratırdı). Bunun yerine, İrsaliye'ye
     * bağlı WMS fişi ne durumda olursa olsun (PENDING → düz iptal, COMPLETED/PARTIAL/DISPATCHED →
     * WMS_IPTAL ile ters kayıt) kendi {@code cancel()}'i çağrılır - reversal mantığı tek yerde
     * ({@link WmsInboundService#cancel}/{@link WmsOutboundService#cancel}) kalır. */
    public void cancelLinkedWmsDrafts(Long companyId, String relatedDocumentType, Long relatedDocumentId) {
        List<WmsDocumentRelation> relations =
                documentRelationRepository.findByRelatedDocumentTypeAndRelatedDocumentId(relatedDocumentType, relatedDocumentId);
        for (WmsDocumentRelation rel : relations) {
            if (rel.getInboundId() != null) {
                WmsInboundHeader h = wmsInboundService.get(companyId, rel.getInboundId());
                if (h.getStatus() != WmsInboundStatus.CANCELLED) {
                    wmsInboundService.cancel(companyId, h.getId());
                }
            } else if (rel.getOutboundId() != null) {
                WmsOutboundHeader h = wmsOutboundService.get(companyId, rel.getOutboundId());
                if (h.getStatus() != WmsOutboundStatus.CANCELLED) {
                    wmsOutboundService.cancel(companyId, h.getId());
                }
            }
        }
    }

    /** bkz. PROGRESS madde 168 - lot/seri/SKT alanları opsiyoneldir; kaynak belge tipine göre
     * hangileri doluyor değişir (bkz. çağrı noktaları). 2/7 argümanlı kurucular geriye dönük
     * uyumluluk için korunur (lot bilgisi ve/veya {@code sourceOrderItemId} olmayan/uygulanamayan
     * çağrılar - {@code sourceOrderItemId} `null` kalır, {@link OrderFulfillmentService}'in WMS
     * köprüsü bu kalemi sessizce atlar).
     *
     * <p>bkz. PROGRESS madde 197/198 - canlı bulgu (bug-hunting fork'u, 26/27. tur): {@code
     * sourceOrderItemId} - madde 196'nın İrsaliye→WMS yolunda ({@link
     * com.serp.service.wms.WmsAutoDraftListener}) zaten taşıdığı bilgi, DOĞRUDAN (İrsaliyesiz)
     * Fatura→WMS yolunda hiç taşınmıyordu - bu yüzden gerçek WMS Sevkiyat/Mal Kabul anında bağlı
     * Sipariş'e HİÇ ulaşılamıyordu (köprü kopuktu). Hem {@link SalesInvoiceService} (madde 197)
     * hem {@link PurchaseInvoiceService} (madde 198) artık bu alanı doldurur - her iki tarafın
     * sipariş-köprüsü de staging açık depolarda WMS'in GERÇEK fiziksel anına taşındı (bkz.
     * `PurchaseInvoiceService#approve`'un artık `deferredToWms` iken bu köprüyü UYGULAMAMASI -
     * madde 197'nin burada bıraktığı "satın alma tasarım gereği fatura onayında kalır" kararı
     * madde 198'de YANLIŞ bulundu: gerekçesi yalnızca TAM WMS kabulünü kapsıyordu, kısmi kabul/
     * iptal senaryolarında `receivedQuantity` kalıcı olarak yanlış sabitleniyordu). */
    public record InvoiceStagingLine(Long productId, BigDecimal quantity, String lotNo, String serialNo,
            java.time.LocalDate productionDate, java.time.LocalDate expiryDate, String supplierBatchRef,
            Long sourceOrderItemId) {
        public InvoiceStagingLine(Long productId, BigDecimal quantity) {
            this(productId, quantity, null, null, null, null, null, null);
        }

        public InvoiceStagingLine(Long productId, BigDecimal quantity, String lotNo, String serialNo,
                java.time.LocalDate productionDate, java.time.LocalDate expiryDate, String supplierBatchRef) {
            this(productId, quantity, lotNo, serialNo, productionDate, expiryDate, supplierBatchRef, null);
        }
    }
}
