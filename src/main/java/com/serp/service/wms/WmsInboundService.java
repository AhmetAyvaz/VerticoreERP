package com.serp.service.wms;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.wms.WmsDocumentRelation;
import com.serp.domain.wms.WmsEntryType;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsInboundStatus;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import com.serp.repository.WmsInboundHeaderRepository;
import com.serp.repository.WmsInboundItemRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.OrderFulfillmentService;
import com.serp.service.OrderReferenceValidator;
import com.serp.service.StockLotService;
import com.serp.service.StockMovementService;
import com.serp.service.WarehouseLocationService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 141 FAZ 2 - WMS Mal Kabul (Inbound). Yaşam döngüsü, bu kod tabanının
 * her yerinde kurulu DRAFT→APPROVED→CANCELLED desenine (bkz. {@code StockVoucherService},
 * {@code ProfessionalReceiptService}) BİLİNÇLİ olarak UYARLANMIŞTIR: {@code PENDING} (=TASLAK,
 * hiçbir stok etkisi yok, miktarlar serbestçe düzenlenebilir) → {@code complete()} ile TEK SEFERDE
 * (=ONAY) stok uygulanır ve {@code COMPLETED}/{@code PARTIAL} (beklenen ile kabul edilen miktar
 * eşleşmiyorsa - salt bilgilendirici, ikisi de "tamamlandı" anlamına gelir, tekrar stok
 * uygulanmaz) durumuna geçilir → {@code cancel()} ters kayıtla geri alır. Bu, spesifikasyonun
 * "PARTIAL tekrar açılabilir" ifadesindeki çoklu-kademeli kısmi teslimat senaryosunu (bu kod
 * tabanında hiçbir belge türünde emsali olmayan bir mekanik) BİLİNÇLİ olarak basitleştirir - zaten
 * var olan, kanıtlanmış tek-adımlı onay ilkesiyle sıfır riskle tutarlı kalır.
 */
@Service
public class WmsInboundService {

    private static final String STAGING_CODE = "STAGING-IN";

    private final WmsInboundHeaderRepository headerRepository;
    private final WmsInboundItemRepository itemRepository;
    private final WmsDocumentRelationRepository documentRelationRepository;
    private final WarehouseRepository warehouseRepository;
    private final WarehouseLocationRepository warehouseLocationRepository;
    private final WarehouseLocationService warehouseLocationService;
    private final StockMovementService stockMovementService;
    private final ProductBarcodeRepository productBarcodeRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final ProductRepository productRepository;
    private final StockLotService stockLotService;
    private final OrderReferenceValidator orderReferenceValidator;
    private final OrderFulfillmentService orderFulfillmentService;

    public WmsInboundService(
            WmsInboundHeaderRepository headerRepository,
            WmsInboundItemRepository itemRepository,
            WmsDocumentRelationRepository documentRelationRepository,
            WarehouseRepository warehouseRepository,
            WarehouseLocationRepository warehouseLocationRepository,
            WarehouseLocationService warehouseLocationService,
            StockMovementService stockMovementService,
            ProductBarcodeRepository productBarcodeRepository,
            DocumentNumberGenerator documentNumberGenerator,
            ProductRepository productRepository,
            StockLotService stockLotService,
            OrderReferenceValidator orderReferenceValidator,
            OrderFulfillmentService orderFulfillmentService) {
        this.headerRepository = headerRepository;
        this.itemRepository = itemRepository;
        this.documentRelationRepository = documentRelationRepository;
        this.warehouseRepository = warehouseRepository;
        this.warehouseLocationRepository = warehouseLocationRepository;
        this.warehouseLocationService = warehouseLocationService;
        this.stockMovementService = stockMovementService;
        this.productBarcodeRepository = productBarcodeRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.productRepository = productRepository;
        this.stockLotService = stockLotService;
        this.orderReferenceValidator = orderReferenceValidator;
        this.orderFulfillmentService = orderFulfillmentService;
    }

    // ─────────────────────────────── sorgular ───────────────────────────────

    public List<WmsInboundHeader> list(Long companyId) {
        return headerRepository.findByCompanyIdOrderByIdDesc(companyId);
    }

    public WmsInboundHeader get(Long companyId, Long id) {
        return headerRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Mal Kabul fişi bulunamadı: id=" + id));
    }

    public List<WmsDocumentRelation> relations(Long inboundId) {
        return documentRelationRepository.findByInboundId(inboundId);
    }

    // ─────────────────────────────── PENDING CRUD ───────────────────────────────

    @Transactional
    public WmsInboundHeader create(Long companyId, Long userId, WmsInboundHeader draft, List<WmsInboundItem> items,
            String relatedDocumentType, Long relatedDocumentId) {
        Warehouse warehouse = warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(draft.getWarehouseId(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Depo bulunamadı: id=" + draft.getWarehouseId()));
        if (items == null || items.isEmpty()) {
            throw new BusinessRuleViolationException("Fişte en az bir kalem olmalıdır.");
        }
        orderReferenceValidator.requireProducts(companyId,
                items.stream().map(WmsInboundItem::getProductId).toList());
        draft.setId(null);
        draft.setCompanyId(companyId);
        draft.setCreatedBy(userId);
        draft.setStatus(WmsInboundStatus.PENDING);
        draft.setCompletedAt(null);
        // bkz. sınıf yorumu - depo ayarı, fişin "doğuş anında" donar; depo ayarı sonradan
        // değişse bile bu fiş tutarlı kalır.
        draft.setEntryType(warehouse.getInboundEntryType() == null ? WmsEntryType.MANUAL : warehouse.getInboundEntryType());
        draft.setCreatedAt(LocalDateTime.now());
        draft.setInboundNo(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.WMS_INBOUND, "WMS_INBOUND_NUMBERING_FORMAT", "MKB", "WMS_INBOUND"));
        draft.getItems().clear();
        WmsInboundHeader saved = headerRepository.save(draft);
        for (WmsInboundItem it : items) {
            if (it.getProductId() == null || it.getExpectedQty() == null || it.getExpectedQty().signum() <= 0) {
                throw new BusinessRuleViolationException("Her kalemde ürün ve sıfırdan büyük beklenen miktar zorunludur.");
            }
            it.setId(null);
            it.setHeader(saved);
            if (it.getAcceptedQty() == null) {
                it.setAcceptedQty(BigDecimal.ZERO);
            }
            itemRepository.save(it);
            saved.getItems().add(it);
        }
        if (relatedDocumentType != null && !relatedDocumentType.isBlank() && relatedDocumentId != null) {
            WmsDocumentRelation rel = new WmsDocumentRelation();
            rel.setInboundId(saved.getId());
            rel.setRelatedDocumentType(relatedDocumentType);
            rel.setRelatedDocumentId(relatedDocumentId);
            documentRelationRepository.save(rel);
        }
        return get(companyId, saved.getId());
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        WmsInboundHeader h = get(companyId, id);
        requirePending(h);
        headerRepository.delete(h);
    }

    // ─────────────────────────────── miktar girişi ───────────────────────────────

    /** MANUAL modda kullanıcının klavyeden girdiği kesin (mutlak) kabul miktarı. */
    @Transactional
    public WmsInboundHeader setAcceptedQuantity(Long companyId, Long headerId, Long itemId, BigDecimal quantity) {
        return setAcceptedQuantity(companyId, headerId, itemId, quantity, null, null, null, null, null);
    }

    /** bkz. PROGRESS madde 168 - canlı bulgu: lot/seri/SKT takipli bir ürün, kaynak belgede bu
     * bilgi yoksa depo görevlisi Mal Kabul ekranında kabul miktarıyla BİRLİKTE girebilsin diye
     * (aksi halde {@link #complete} lot zorunluluğunu buraya kadar hiç sormadan reddederdi). */
    @Transactional
    public WmsInboundHeader setAcceptedQuantity(Long companyId, Long headerId, Long itemId, BigDecimal quantity,
            String lotNo, String serialNo, java.time.LocalDate productionDate, java.time.LocalDate expiryDate,
            String supplierBatchRef) {
        WmsInboundHeader h = get(companyId, headerId);
        requirePending(h);
        // bkz. UI/UX Yeniden Tasarım Paketi madde 10 - manuel miktar girişi artık `entryType`'tan
        // BAĞIMSIZ her zaman kullanılabilir (barkod okutmayla BİRLİKTE); eski "yalnızca MANUAL
        // modu" kısıtı kaldırıldı.
        if (quantity == null || quantity.signum() < 0) {
            throw new BusinessRuleViolationException("Kabul edilen miktar negatif olamaz.");
        }
        WmsInboundItem item = h.getItems().stream().filter(it -> it.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Fiş kalemi bulunamadı: id=" + itemId));
        item.setAcceptedQty(quantity);
        if (lotNo != null && !lotNo.isBlank()) {
            item.setLotNo(lotNo);
        }
        if (serialNo != null && !serialNo.isBlank()) {
            item.setSerialNo(serialNo);
        }
        if (productionDate != null) {
            item.setProductionDate(productionDate);
        }
        if (expiryDate != null) {
            item.setExpiryDate(expiryDate);
        }
        if (supplierBatchRef != null && !supplierBatchRef.isBlank()) {
            item.setSupplierBatchRef(supplierBatchRef);
        }
        itemRepository.save(item);
        return get(companyId, headerId);
    }

    /** bkz. PROGRESS madde 180 - canlı bulgu: barkod okutmanın {@code expectedQty}'ye karşı ÜST
     * SINIRI hiç yoktu - bir sensör/tarayıcı çift tetiklemesi (yaygın donanım artefaktı) sessizce
     * gerçek stoğu şişiriyordu. Varsayılan çağrı (override YOK) bu overload'a düşer - sert engel
     * uygulanır. */
    @Transactional
    public WmsInboundHeader scanBarcode(Long companyId, Long headerId, String barcode) {
        return scanBarcode(companyId, headerId, barcode, false);
    }

    /** BARKOD modda her okutma: ürünü barkoddan çözer, o kalemin kabul miktarını +1 artırır (bkz.
     * "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master promptundaki AYNI "okutma = +1" ilkesi).
     * bkz. PROGRESS madde 180 - {@code allowOverReceipt=false} (varsayılan) iken kalemin kabul
     * edilen miktarı beklenen miktarı AŞACAKSA reddedilir (sert engel - yanlışlıkla fazla okutmayı
     * KAYNAĞINDA engeller). Depoya GERÇEKTEN fazla mal geldiyse, depo görevlisi bunu bilerek
     * {@code allowOverReceipt=true} ile açıkça onaylayıp devam edebilir - bu durumda fiş
     * {@link #complete}'te COMPLETED yerine {@link WmsInboundStatus#OVER_RECEIVED} olarak
     * işaretlenir (PARTIAL'ın - eksik teslimat - simetriği, sessizce COMPLETED'a katılmaz). */
    @Transactional
    public WmsInboundHeader scanBarcode(Long companyId, Long headerId, String barcode, boolean allowOverReceipt) {
        WmsInboundHeader h = get(companyId, headerId);
        requirePending(h);
        // bkz. UI/UX Yeniden Tasarım Paketi madde 10 - barkod okutma artık `entryType`'tan BAĞIMSIZ
        // her zaman kullanılabilir (manuel miktar girişiyle BİRLİKTE); eski "yalnızca BARCODE modu"
        // kısıtı kaldırıldı.
        var pb = productBarcodeRepository.findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, barcode)
                .orElseThrow(() -> new BusinessRuleViolationException("Barkod tanımlı değil: " + barcode));
        WmsInboundItem item = h.getItems().stream().filter(it -> it.getProductId().equals(pb.getProductId())).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Bu ürün fişte tanımlı değil: " + barcode));
        BigDecimal next = item.getAcceptedQty().add(BigDecimal.ONE);
        if (!allowOverReceipt && next.compareTo(item.getExpectedQty()) > 0) {
            throw new BusinessRuleViolationException(
                    "Beklenen miktar zaten karşılandı - fazla okutma engellendi (beklenen: " + item.getExpectedQty()
                            + "). Depoya gerçekten fazla mal geldiyse 'Fazla Kabul' onayıyla devam edin.");
        }
        item.setAcceptedQty(next);
        itemRepository.save(item);
        if (allowOverReceipt && next.compareTo(item.getExpectedQty()) > 0) {
            h.setNotes((h.getNotes() == null ? "" : h.getNotes() + " | ")
                    + "Fazla Kabul onayı: " + pb.getProductId() + " ürünü için beklenenden fazla okutuldu (" + next + "/" + item.getExpectedQty() + ").");
            headerRepository.save(h);
        }
        return get(companyId, headerId);
    }

    // ─────────────────────────────── COMPLETE / CANCEL ───────────────────────────────

    @Transactional
    public WmsInboundHeader complete(Long companyId, Long id) {
        WmsInboundHeader h = get(companyId, id);
        requirePending(h);
        if (h.getItems().stream().noneMatch(it -> it.getAcceptedQty() != null && it.getAcceptedQty().signum() > 0)) {
            throw new BusinessRuleViolationException("Hiçbir kalemde kabul edilen miktar girilmedi.");
        }
        Warehouse warehouse = warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(h.getWarehouseId(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Depo bulunamadı: id=" + h.getWarehouseId()));
        Long stagingLocationId = Boolean.TRUE.equals(warehouse.getIsLocationRequired())
                ? getOrCreateStagingLocation(companyId, warehouse.getId(), STAGING_CODE) : null;

        boolean fullyMatched = true;
        // bkz. PROGRESS madde 180 - canlı bulgu: PARTIAL'ın (eksik teslimat) simetriği - en az bir
        // kalemde kabul edilen miktar beklenen miktarı AŞTIYSA (yalnızca allowOverReceipt=true ile
        // scanBarcode'dan veya MANUAL modda elle girilen bir değerden gelebilir) fiş COMPLETED'a
        // sessizce katılmaz, ayrı ve görünür bir durumda (OVER_RECEIVED) kalır.
        boolean anyOverReceived = false;
        for (WmsInboundItem it : h.getItems()) {
            if (it.getAcceptedQty() == null || it.getAcceptedQty().signum() <= 0) {
                if (it.getExpectedQty().signum() > 0) {
                    fullyMatched = false;
                }
                continue;
            }
            stockMovementService.recordIn(companyId, it.getProductId(), h.getWarehouseId(),
                    StockMovementType.WMS_KABUL, h.getId(), it.getAcceptedQty(), BigDecimal.ZERO);
            // bkz. PROGRESS madde 168 - canlı bulgu: lot/seri/SKT takipli ürünlerde bu çağrı
            // eskiden hiç yapılmıyordu (staging'e ertelenen mal kabullerinde lot bilgisi tamamen
            // kayboluyordu) - kaynak belgeden taşınan veya depo görevlisinin (setAcceptedQuantity
            // ile birlikte) girdiği lot/seri/SKT burada, GERÇEK giriş anında uygulanır.
            Product product = productRepository.findById(it.getProductId()).orElse(null);
            if (stockLotService.isTracked(product)) {
                stockLotService.receive(companyId, product, h.getWarehouseId(), it.getAcceptedQty(),
                        it.getLotNo(), it.getSerialNo(), it.getProductionDate(), it.getExpiryDate(), it.getSupplierBatchRef());
            }
            if (stagingLocationId != null) {
                warehouseLocationService.adjustBalance(companyId, stagingLocationId, it.getProductId(), it.getAcceptedQty());
            }
            int cmp = it.getAcceptedQty().compareTo(it.getExpectedQty());
            if (cmp < 0) {
                fullyMatched = false;
            } else if (cmp > 0) {
                anyOverReceived = true;
            }
        }
        h.setStatus(anyOverReceived ? WmsInboundStatus.OVER_RECEIVED
                : fullyMatched ? WmsInboundStatus.COMPLETED : WmsInboundStatus.PARTIAL);
        h.setCompletedAt(LocalDateTime.now());
        WmsInboundHeader saved = headerRepository.save(h);
        // bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): bağlı bir Satın
        // Alma Siparişi varsa, received_quantity/qty_on_way artık İrsaliye onayında DEĞİL, TAM
        // BURADA (GERÇEK fiziksel mal kabul anında, GERÇEKTEN kabul edilen miktarla) güncellenir.
        orderFulfillmentService.onWmsInboundCompleted(saved);
        return saved;
    }

    @Transactional
    public WmsInboundHeader cancel(Long companyId, Long id) {
        WmsInboundHeader h = get(companyId, id);
        if (h.getStatus() == WmsInboundStatus.CANCELLED) {
            throw new BusinessRuleViolationException("Fiş zaten iptal edilmiş.");
        }
        boolean stockWasApplied = h.getStatus() == WmsInboundStatus.COMPLETED || h.getStatus() == WmsInboundStatus.PARTIAL
                || h.getStatus() == WmsInboundStatus.OVER_RECEIVED;
        if (stockWasApplied) {
            Warehouse warehouse = warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(h.getWarehouseId(), companyId)
                    .orElse(null);
            Long stagingLocationId = warehouse != null && Boolean.TRUE.equals(warehouse.getIsLocationRequired())
                    ? warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(companyId, warehouse.getId(), STAGING_CODE)
                            .map(WarehouseLocation::getId).orElse(null)
                    : null;
            for (WmsInboundItem it : h.getItems()) {
                if (it.getAcceptedQty() == null || it.getAcceptedQty().signum() <= 0) {
                    continue;
                }
                stockMovementService.recordOut(companyId, it.getProductId(), h.getWarehouseId(),
                        StockMovementType.WMS_IPTAL, h.getId(), it.getAcceptedQty(), BigDecimal.ZERO);
                // bkz. PROGRESS madde 192 - canlı bulgu: complete()'in receive()'ıyla SİMETRİK
                // issue() burada hiç çağrılmıyordu - Mal Kabul iptalinde current_stock doğru
                // geri düşse de stock_lots kalıcı olarak hayalet fazla stok göstermeye devam
                // ediyordu (sistemde gerçekte var olmayan lot/seri satılabilir/sevk edilebilir
                // durumda kalıyordu).
                Product product = productRepository.findById(it.getProductId()).orElse(null);
                if (stockLotService.isTracked(product)) {
                    stockLotService.issue(companyId, product, h.getWarehouseId(), it.getAcceptedQty(),
                            it.getLotNo(), it.getSerialNo());
                }
                // bkz. PROGRESS madde 172 - canlı bulgu: STAGING-IN, depo başına TEK PAYLAŞILAN bir
                // havuz (header'a özel değil). Bu kalem putaway() ile zaten GERÇEK bir rafa
                // taşınmışsa (targetLocationId dolu), STAGING-IN'den bu kalem için zaten düşülmüştü
                // - iptalde STAGING-IN'i TEKRAR düşürmek ya yanlışlıkla negatife düşüp geçerli bir
                // iptali engeller ya da (havuzda BAŞKA fişlerin henüz yerleştirilmemiş stoğu varsa)
                // o stoğu sessizce tüketip current_stock/lokasyon tutarlılığını bozar. Putaway
                // edilmiş kalem GERÇEK raf lokasyonundan geri alınmalı, STAGING-IN'den değil.
                if (it.getTargetLocationId() != null) {
                    warehouseLocationService.adjustBalance(companyId, it.getTargetLocationId(), it.getProductId(), it.getAcceptedQty().negate());
                } else if (stagingLocationId != null) {
                    warehouseLocationService.adjustBalance(companyId, stagingLocationId, it.getProductId(), it.getAcceptedQty().negate());
                }
            }
            // bkz. PROGRESS madde 196 - complete()'in onWmsInboundCompleted()'ıyla SİMETRİK geri
            // alma: bağlı Satın Alma Siparişi varsa received_quantity/qty_on_way geri alınır.
            orderFulfillmentService.onWmsInboundCancelled(h);
        }
        h.setStatus(WmsInboundStatus.CANCELLED);
        return headerRepository.save(h);
    }

    // ─────────────────────────────── Lokasyon Yerleştirme (/wms/putaway) ───────────────────────────────

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - başlık (Mal Kabul fişi) bazında gruplu özet;
     * liste→detay akışının ÜST (liste) seviyesi. */
    public record PutawayHeaderSummary(WmsInboundHeader header, int pendingItemCount, BigDecimal pendingQtyTotal) {}

    /** bkz. PROGRESS madde 141 - staging'deki kabul edilmiş miktarı gerçek rafa (hedef lokasyona)
     * taşır; genel depo stoğu/stock_movements/yevmiye ETKİLENMEZ (LOCATION_TRANSFER stok fişinin
     * AYNI ilkesi, bkz. StockVoucherService).
     *
     * <p>bkz. UI/UX Yeniden Tasarım Paketi madde 10 - KISMİ yerleştirme: {@code quantity} kalemin
     * tam {@code acceptedQty}'sinden AZ verilirse, kalem ikiye BÖLÜNÜR - orijinal satır yalnızca
     * yerleştirilen miktarı temsil eder ({@code targetLocationId} dolu, "tamamlandı"), kalan miktar
     * için AYNI başlığa bağlı YENİ bir satır oluşturulur ({@code targetLocationId=null}, "bekliyor"
     * listesinde görünmeye devam eder). Mevcut tek-hedef-lokasyon modeline (dolayısıyla {@code
     * cancel()}/{@code complete()}'e) HİÇ dokunulmadan çalışır - her satır kendi başına atomik ve
     * bağımsız izlenebilir kalır (bkz. WmsInboundItem'a dışarıdan FK YOK - bölmek güvenli). */
    @Transactional
    public void putaway(Long companyId, Long itemId, Long targetLocationId) {
        putaway(companyId, itemId, targetLocationId, null);
    }

    @Transactional
    public void putaway(Long companyId, Long itemId, Long targetLocationId, BigDecimal quantity) {
        WmsInboundItem item = itemRepository.findById(itemId)
                .orElseThrow(() -> new BusinessRuleViolationException("Fiş kalemi bulunamadı: id=" + itemId));
        WmsInboundHeader h = get(companyId, item.getHeader().getId());
        if (h.getStatus() != WmsInboundStatus.COMPLETED && h.getStatus() != WmsInboundStatus.PARTIAL
                && h.getStatus() != WmsInboundStatus.OVER_RECEIVED) {
            throw new BusinessRuleViolationException("Yalnızca tamamlanmış Mal Kabul fişinin kalemleri yerleştirilebilir.");
        }
        if (item.getTargetLocationId() != null) {
            throw new BusinessRuleViolationException("Bu kalem zaten bir lokasyona yerleştirilmiş.");
        }
        BigDecimal qty = quantity == null ? item.getAcceptedQty() : quantity;
        if (qty.signum() <= 0 || qty.compareTo(item.getAcceptedQty()) > 0) {
            throw new BusinessRuleViolationException(
                    "Geçersiz miktar: yerleştirilecek miktar 0'dan büyük ve kalem miktarını ("
                            + item.getAcceptedQty() + ") aşmamalıdır.");
        }
        Long stagingLocationId = warehouseLocationRepository
                .findByCompanyIdAndWarehouseIdAndCode(companyId, h.getWarehouseId(), STAGING_CODE)
                .map(WarehouseLocation::getId)
                .orElseThrow(() -> new BusinessRuleViolationException("Bu depoda Mal Kabul Zemini lokasyonu bulunamadı."));
        warehouseLocationService.assertCapacity(companyId, targetLocationId, qty);
        warehouseLocationService.adjustBalance(companyId, stagingLocationId, item.getProductId(), qty.negate());
        warehouseLocationService.adjustBalance(companyId, targetLocationId, item.getProductId(), qty);
        warehouseLocationService.adjustLotBalance(companyId, targetLocationId, item.getProductId(), item.getLotNo(), item.getExpiryDate(), qty);

        if (qty.compareTo(item.getAcceptedQty()) == 0) {
            item.setTargetLocationId(targetLocationId);
            itemRepository.save(item);
        } else {
            WmsInboundItem remainder = new WmsInboundItem();
            remainder.setHeader(item.getHeader());
            remainder.setProductId(item.getProductId());
            remainder.setExpectedQty(item.getExpectedQty());
            remainder.setAcceptedQty(item.getAcceptedQty().subtract(qty));
            remainder.setUnit(item.getUnit());
            remainder.setLotNo(item.getLotNo());
            remainder.setSerialNo(item.getSerialNo());
            remainder.setProductionDate(item.getProductionDate());
            remainder.setExpiryDate(item.getExpiryDate());
            remainder.setSupplierBatchRef(item.getSupplierBatchRef());
            remainder.setSourceOrderItemId(item.getSourceOrderItemId());
            itemRepository.save(remainder);

            item.setAcceptedQty(qty);
            item.setTargetLocationId(targetLocationId);
            itemRepository.save(item);
        }
    }

    /** bkz. madde 10 - barkod okutmalı atama: (a) ürün barkodu bu kalemin ürününe ait DEĞİLSE
     * reddedilir, (b) lokasyon barkodu çözülemez veya bu fişin deposuna ait DEĞİLSE reddedilir. */
    @Transactional
    public void putawayByBarcode(Long companyId, Long itemId, String productBarcode, String locationBarcode, BigDecimal quantity) {
        WmsInboundItem item = itemRepository.findById(itemId)
                .orElseThrow(() -> new BusinessRuleViolationException("Fiş kalemi bulunamadı: id=" + itemId));
        var scannedBarcode = productBarcodeRepository.findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, productBarcode)
                .orElseThrow(() -> new BusinessRuleViolationException("Bu barkoda ait bir ürün bulunamadı: " + productBarcode));
        if (!scannedBarcode.getProductId().equals(item.getProductId())) {
            throw new BusinessRuleViolationException("Okutulan ürün barkodu bu kalemin ürünüyle eşleşmiyor - lütfen doğru ürünü okutun.");
        }
        WarehouseLocation location = warehouseLocationRepository.findByCompanyIdAndBarcode(companyId, locationBarcode)
                .orElseThrow(() -> new BusinessRuleViolationException("Bu barkoda ait bir lokasyon bulunamadı: " + locationBarcode));
        WmsInboundHeader h = get(companyId, item.getHeader().getId());
        if (!location.getWarehouseId().equals(h.getWarehouseId())) {
            throw new BusinessRuleViolationException("Okutulan lokasyon bu Mal Kabul fişinin deposuna ait değil: " + location.getCode());
        }
        putaway(companyId, itemId, location.getId(), quantity);
    }

    @Transactional(readOnly = true)
    public List<WmsInboundItem> pendingPutaway(Long companyId) {
        return itemRepository.findPendingPutawayByCompanyId(companyId);
    }

    /** bkz. madde 10 - liste→detay akışının ALT (detay) seviyesi: tek bir başlığın bekleyen kalemleri. */
    @Transactional(readOnly = true)
    public List<WmsInboundItem> pendingPutawayByHeader(Long companyId, Long headerId) {
        return itemRepository.findPendingPutawayByCompanyIdAndHeaderId(companyId, headerId);
    }

    /** bkz. madde 10 - liste→detay akışının ÜST (liste) seviyesi: başlık bazında gruplu özet. */
    @Transactional(readOnly = true)
    public List<PutawayHeaderSummary> pendingPutawayHeaders(Long companyId) {
        java.util.LinkedHashMap<Long, List<WmsInboundItem>> byHeader = new java.util.LinkedHashMap<>();
        for (WmsInboundItem it : pendingPutaway(companyId)) {
            byHeader.computeIfAbsent(it.getHeader().getId(), k -> new java.util.ArrayList<>()).add(it);
        }
        List<PutawayHeaderSummary> out = new java.util.ArrayList<>();
        for (List<WmsInboundItem> items : byHeader.values()) {
            BigDecimal total = items.stream().map(WmsInboundItem::getAcceptedQty).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add(new PutawayHeaderSummary(items.get(0).getHeader(), items.size(), total));
        }
        return out;
    }

    // ─────────────────────────────── yardımcılar ───────────────────────────────

    private Long getOrCreateStagingLocation(Long companyId, Long warehouseId, String code) {
        return warehouseLocationRepository.findByCompanyIdAndWarehouseIdAndCode(companyId, warehouseId, code)
                .map(WarehouseLocation::getId)
                .orElseGet(() -> {
                    WarehouseLocation loc = new WarehouseLocation();
                    loc.setCompanyId(companyId);
                    loc.setWarehouseId(warehouseId);
                    loc.setCode(code);
                    loc.setLocationType("ZONE");
                    loc.setIsPickable(false);
                    return warehouseLocationRepository.save(loc).getId();
                });
    }

    private static void requirePending(WmsInboundHeader h) {
        if (h.getStatus() != WmsInboundStatus.PENDING) {
            throw new BusinessRuleViolationException("Bu işlem yalnızca BEKLEMEDE durumundaki fişte yapılabilir.");
        }
    }
}
