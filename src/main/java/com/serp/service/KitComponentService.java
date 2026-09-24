package com.serp.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.inventory.KitComponentConsumption;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.StockMovementType;
import com.serp.repository.KitComponentConsumptionRepository;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.web.dto.ComponentSerialSelectionDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 184 - canlı bulgu (bug-hunting fork'u, 14. tur): kit/BOM (set/paket ürün,
 * madde 135) bileşen düşürme mantığı {@link SalesInvoiceService}'de tek başına, tekrarlanan ve
 * eksik (lot/seri deftrei senkron değil, yetersiz-stok ön-kontrolü kit'in kendi - her zaman 0
 * olan - stok alanını okuyordu) bir şekilde yazılmıştı. Bu servis o mantığı TEK yerde toplar ve
 * {@link SalesInvoiceService}, {@code DeliveryNoteService}, {@code StockVoucherService}'in ÜÇÜNDE
 * de AYNI şekilde kullanılır - yalnızca ÇIKIŞ (OUT) yönlü doğrudan (WMS'e ertelenmemiş) stok
 * hareketlerinde (bkz. plan dosyası "Kapsam Dışı" bölümü - WMS'e ertelenen kit satışları ve kit'in
 * IN yönünde alınması/sayılması bilinçli olarak kapsam dışı bırakıldı).
 */
@Service
public class KitComponentService {

    private final ProductKitComponentRepository productKitComponentRepository;
    private final KitComponentConsumptionRepository kitComponentConsumptionRepository;
    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final WarehouseLocationService warehouseLocationService;
    private final StockLotService stockLotService;
    private final StockLotRepository stockLotRepository;
    private final ObjectMapper objectMapper;
    private final StockReservationService stockReservationService;

    public KitComponentService(
            ProductKitComponentRepository productKitComponentRepository,
            KitComponentConsumptionRepository kitComponentConsumptionRepository,
            ProductRepository productRepository,
            StockMovementService stockMovementService,
            WarehouseLocationService warehouseLocationService,
            StockLotService stockLotService,
            StockLotRepository stockLotRepository,
            ObjectMapper objectMapper,
            StockReservationService stockReservationService) {
        this.productKitComponentRepository = productKitComponentRepository;
        this.kitComponentConsumptionRepository = kitComponentConsumptionRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.warehouseLocationService = warehouseLocationService;
        this.stockLotService = stockLotService;
        this.stockLotRepository = stockLotRepository;
        this.objectMapper = objectMapper;
        this.stockReservationService = stockReservationService;
    }

    /** bkz. PROGRESS madde 191 - canlı bulgu (bug-hunting fork'u, 21. tur): {@link
     * StockReservationService}'in `reserve`/`release`/`reserveForReversal` metodları kit
     * kalemlerinde KENDİ (her zaman 0 olması gereken) stok alanına yazılıyordu - iki farklı
     * Sipariş aynı bileşeni çakışmadan tekrar rezerve edebiliyordu (aşırı satış riski). Bu üç
     * metod {@link SalesOrderService}/{@code OrderFulfillmentService}'in TÜM SALES yönlü
     * rezervasyon çağrı noktalarında `stockReservationService` YERİNE kullanılır - kit ise BOM'a
     * göre bileşenlere (ölçeklenmiş miktarla) uygulanır, değilse doğrudan ürüne (davranış
     * değişmez). PURCHASE yönü (addOnWay/releaseOnWay) bilinçli olarak KAPSAM DIŞI - kit'in IN
     * yönünde alınması madde 184'ten beri zaten desteklenmiyor. */
    public void reserve(Long companyId, Long productId, BigDecimal qty, String productLabel) {
        Product product = productRepository.findById(productId).orElse(null);
        if (!isKit(product)) {
            stockReservationService.reserve(companyId, productId, qty, productLabel);
            return;
        }
        for (ProductKitComponent comp : productKitComponentRepository.findByCompanyIdAndKitProductId(companyId, productId)) {
            Product component = productRepository.findById(comp.getComponentProductId()).orElse(null);
            String label = component != null ? component.getProductName() : ("#" + comp.getComponentProductId());
            stockReservationService.reserve(companyId, comp.getComponentProductId(), comp.getQuantity().multiply(qty), label);
        }
    }

    public void release(Long productId, BigDecimal qty) {
        Product product = productRepository.findById(productId).orElse(null);
        if (!isKit(product)) {
            stockReservationService.release(productId, qty);
            return;
        }
        for (ProductKitComponent comp : productKitComponentRepository.findByCompanyIdAndKitProductId(product.getCompanyId(), productId)) {
            stockReservationService.release(comp.getComponentProductId(), comp.getQuantity().multiply(qty));
        }
    }

    public void reserveForReversal(Long productId, BigDecimal qty) {
        Product product = productRepository.findById(productId).orElse(null);
        if (!isKit(product)) {
            stockReservationService.reserveForReversal(productId, qty);
            return;
        }
        for (ProductKitComponent comp : productKitComponentRepository.findByCompanyIdAndKitProductId(product.getCompanyId(), productId)) {
            stockReservationService.reserveForReversal(comp.getComponentProductId(), comp.getQuantity().multiply(qty));
        }
    }

    /** bkz. sınıf yorumu - {@code componentSerialSelections} kalem üzerinde JSON olarak saklanır
     * (params_json/progress_json kalıbı); create()/update() anında yazan taraf bunu çağırır. */
    public String serializeSelections(List<ComponentSerialSelectionDto> selections) {
        if (selections == null || selections.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(selections);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Kit bileseni secimleri (JSON) yazilamadi: " + e.getMessage());
        }
    }

    public List<ComponentSerialSelectionDto> parseSelections(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<ComponentSerialSelectionDto>>() {});
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Kit bileseni secimleri (JSON) okunamadi: " + e.getMessage());
        }
    }

    public boolean isKit(Product product) {
        return product != null && Boolean.TRUE.equals(product.getIsKit());
    }

    /** bkz. sınıf yorumu - BLOCK politikası ön-kontrolü kit'in KENDİ (her zaman 0) stok alanı
     * yerine bunu çağırır. {@code fromOrder} true ise (mevcut LOGIC-08 kuralıyla aynı) rezervasyon
     * düşülmeden fiziksel stoğa bakılır - siparişten gelen kalem zaten kendi rezervasyonunu taşır. */
    public void checkSufficiency(Long companyId, Long kitProductId, BigDecimal parentQty, boolean fromOrder) {
        for (ProductKitComponent comp : productKitComponentRepository.findByCompanyIdAndKitProductId(companyId, kitProductId)) {
            Product component = productRepository.findById(comp.getComponentProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı: id=" + comp.getComponentProductId()));
            BigDecimal need = comp.getQuantity().multiply(parentQty);
            BigDecimal reserved = component.getQtyReserved() == null ? BigDecimal.ZERO : component.getQtyReserved();
            BigDecimal current = component.getCurrentStock() == null ? BigDecimal.ZERO : component.getCurrentStock();
            BigDecimal effective = fromOrder ? current : current.subtract(reserved);
            if (effective.compareTo(need) < 0) {
                throw new BusinessRuleViolationException(
                        component.getProductName() + " (kit bileseni) için " + (fromOrder ? "" : "kullanilabilir ")
                                + "stok yetersiz (mevcut: " + effective + ", istenen: " + need + "). Fatura onaylanamadi.");
            }
        }
    }

    /** bkz. sınıf yorumu - kit satırının ÇIKIŞ (OUT) yönlü stok hareketini bileşenlere göre
     * uygular: her bileşen için stok hareketi + lokasyon senkronu + (takip ediliyorsa) lot/seri
     * düşümü + izlenebilirlik kaydı ({@link KitComponentConsumption}). Toplam bileşen maliyetini
     * döndürür (kit kaleminin {@code unitCost} alanına yazılmak üzere). */
    @Transactional
    public BigDecimal consumeOutbound(Long companyId, Long kitProductId, BigDecimal parentQty, Long warehouseId,
            StockMovementType movementType, Long sourceDocumentId, String sourceType, Long sourceItemId,
            String componentSerialSelectionsJson) {
        List<ComponentSerialSelectionDto> selections = parseSelections(componentSerialSelectionsJson);
        Map<Long, ComponentSerialSelectionDto> selectionByComponent = selections.stream()
                .filter(s -> s.getComponentProductId() != null)
                .collect(Collectors.toMap(ComponentSerialSelectionDto::getComponentProductId, Function.identity(), (a, b) -> a));

        BigDecimal totalCost = BigDecimal.ZERO;
        for (ProductKitComponent comp : productKitComponentRepository.findByCompanyIdAndKitProductId(companyId, kitProductId)) {
            Product component = productRepository.findById(comp.getComponentProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı: id=" + comp.getComponentProductId()));
            BigDecimal compQty = comp.getQuantity().multiply(parentQty);

            var movement = stockMovementService.recordOut(companyId, component.getId(), warehouseId, movementType,
                    sourceDocumentId, compQty, null);
            warehouseLocationService.adjustBalanceIfLocationRequired(companyId, warehouseId, component.getId(), compQty.negate());
            if (movement != null && movement.getUnitCost() != null) {
                totalCost = totalCost.add(compQty.multiply(movement.getUnitCost()));
            }

            if (stockLotService.isTracked(component)) {
                ComponentSerialSelectionDto selection = selectionByComponent.get(component.getId());
                consumeComponentLots(companyId, warehouseId, component, compQty, selection,
                        sourceType, sourceItemId, kitProductId);
            }
        }
        return totalCost;
    }

    /** bkz. PROGRESS madde 185 - canlı bulgu (bug-hunting fork'u, 15. tur): {@link
     * ReturnService}'in SALES yönlü iade onayı, kit satırında {@code consumeOutbound}'un TAM
     * SİMETRİĞİ olan bu metodu ÇAĞIRMIYORDU - iade edilen kit'in KENDİ (her zaman 0 olması gereken)
     * stok alanına doğrudan giriş yazıyordu VE bileşenler asla geri yüklenmiyordu (satıştaki
     * birimler kalıcı olarak kayboluyordu). Bu metod: kit'in kendi stoğuna HİÇ DOKUNMAZ, bileşenleri
     * BOM'a göre geri yükler. SERIAL bileşende seçilen HER seri, GERÇEKTEN bu kit'in bir satışında
     * tüketilmiş olmalıdır (rastgele seri ile iade fabrikasyonu engellenir). LOT/LOT_EXPIRY
     * bileşende Lot No ZORUNLUDUR (FEFO girişte anlamsız); LOT_EXPIRY'de o lot zaten var olmalı
     * (SKT bilgisi oradan çözülür - yeni bir SKT'siz lot oluşturulmaz).
     *
     * <p>bkz. PROGRESS madde 186 - canlı bulgu (bug-hunting fork'u, 16. tur): fatura İPTALİ
     * (kısmi değil, TAM tersine çevirme) kullanıcıdan yeni bir seçim istemeden - orijinal
     * {@code consumeOutbound} çağrısının KENDİ kalem id'siyle ({@code originalSourceType},
     * sourceItemId) kaydettiği {@link KitComponentConsumption} satırlarından OTOMATİK çözülür
     * (FEFO'nun birden fazla lota böldüğü durumlar dahil - her kayıt ayrı ayrı geri yüklenir). Bu
     * otomatik eşleşme yalnızca çağıranın {@code sourceItemId} olarak orijinal ÇIKIŞ anındaki AYNI
     * kalem id'sini geçtiği durumda (belge iptali - fatura/irsaliye/stok fişi kendi kalemini iptal
     * eder) bulunur - İade'de {@code sourceItemId} farklı bir tabloya (CreditNoteItem) ait
     * olduğundan bu otomatik yol hiç eşleşmez, kullanıcı seçimi ZORUNLU kalmaya devam eder.
     *
     * <p>bkz. PROGRESS madde 187 - canlı bulgu (bug-hunting fork'u, 17. tur): bu otomatik eşleşme
     * madde 186'da yalnızca {@code SALES_INVOICE} ile hardcode edilmişti - {@code
     * DeliveryNoteService}/{@code StockVoucherService}'in kendi iptal/ters-kayıt yolları
     * ({@code reverseStock}/{@code reverseOut}) da AYNI hata sınıfını taşıyordu ve kendi
     * {@code consumeOutbound} çağrılarını (sırasıyla {@code DELIVERY_NOTE}/{@code STOCK_VOUCHER}
     * etiketiyle) hiç geri alamıyordu. {@code originalSourceType} artık çağıran tarafından açıkça
     * geçilir - her servis KENDİ consumeOutbound'unda kullandığı etiketi burada da kullanır. */
    @Transactional
    public void restoreInbound(Long companyId, Long kitProductId, BigDecimal parentQty, Long warehouseId,
            StockMovementType movementType, Long sourceDocumentId, String sourceType, Long sourceItemId,
            String originalSourceType, String componentSerialSelectionsJson) {
        List<ComponentSerialSelectionDto> selections = parseSelections(componentSerialSelectionsJson);
        Map<Long, ComponentSerialSelectionDto> selectionByComponent = selections.stream()
                .filter(s -> s.getComponentProductId() != null)
                .collect(Collectors.toMap(ComponentSerialSelectionDto::getComponentProductId, Function.identity(), (a, b) -> a));

        for (ProductKitComponent comp : productKitComponentRepository.findByCompanyIdAndKitProductId(companyId, kitProductId)) {
            Product component = productRepository.findById(comp.getComponentProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı: id=" + comp.getComponentProductId()));
            BigDecimal compQty = comp.getQuantity().multiply(parentQty);

            stockMovementService.recordIn(companyId, component.getId(), warehouseId, movementType,
                    sourceDocumentId, compQty, null);
            warehouseLocationService.adjustBalanceIfLocationRequired(companyId, warehouseId, component.getId(), compQty);

            if (stockLotService.isTracked(component)) {
                ComponentSerialSelectionDto selection = selectionByComponent.get(component.getId());
                restoreComponentLots(companyId, warehouseId, component, compQty, selection,
                        sourceType, sourceItemId, kitProductId, originalSourceType);
            }
        }
    }

    private void restoreComponentLots(Long companyId, Long warehouseId, Product component, BigDecimal compQty,
            ComponentSerialSelectionDto selection, String sourceType, Long sourceItemId, Long kitProductId,
            String originalSourceType) {
        // bkz. sınıf yorumu (madde 186/187) - önce orijinal ÇIKIŞ işleminin KENDİ kalem id'siyle
        // kaydettiği tüketim satırlarına otomatik eşleşme denenir (belge iptalinde kullanıcı
        // girdisi gerektirmez, FEFO'nun birden fazla lota bölmesi dahil doğru şekilde geri alınır).
        var exactOriginalConsumptions = kitComponentConsumptionRepository
                .findBySourceTypeAndSourceItemIdAndKitProductIdAndComponentProductId(
                        originalSourceType, sourceItemId, kitProductId, component.getId());
        if (!exactOriginalConsumptions.isEmpty()) {
            for (KitComponentConsumption original : exactOriginalConsumptions) {
                LocalDate expiryDate = null;
                if ("LOT_EXPIRY".equals(component.getTrackingType()) && original.getLotNo() != null) {
                    expiryDate = stockLotRepository.findIdentity(companyId, component.getId(), warehouseId, original.getLotNo(), null)
                            .map(StockLot::getExpiryDate).orElse(null);
                }
                StockLot restored = stockLotService.receive(companyId, component, warehouseId, original.getQuantity(),
                        original.getLotNo(), original.getSerialNo(), null, expiryDate, null);
                recordRestoration(companyId, sourceType, sourceItemId, kitProductId, component.getId(),
                        restored.getLotNo(), restored.getSerialNo(), restored.getExpiryDate(), original.getQuantity());
            }
            return;
        }

        String type = component.getTrackingType();
        if ("SERIAL".equals(type)) {
            if (compQty.stripTrailingZeros().scale() > 0) {
                throw new BusinessRuleViolationException(
                        "Kit bileseni '" + component.getProductName() + "' için gereken miktar (" + compQty
                                + ") tam sayi değil - seri no takipli bilesende kesirli miktar desteklenmez.");
            }
            List<String> serials = selection == null ? null : selection.getSerialNumbers();
            if (serials == null || serials.size() != compQty.intValue()) {
                throw new BusinessRuleViolationException(
                        "Kit bileseni '" + component.getProductName() + "' için iade edilen Seri No secimi zorunludur (gereken: "
                                + compQty + " adet).");
            }
            for (String serial : serials) {
                if (!kitComponentConsumptionRepository.existsByKitProductIdAndComponentProductIdAndSerialNoAndSourceType(
                        kitProductId, component.getId(), serial, "SALES_INVOICE")) {
                    throw new BusinessRuleViolationException(
                            "'" + serial + "' seri no'lu birim bu kit'in bir satisinda tuketilmemis - iade edilemez.");
                }
                StockLot restored = stockLotService.receive(companyId, component, warehouseId, BigDecimal.ONE, null, serial,
                        null, null, null);
                recordRestoration(companyId, sourceType, sourceItemId, kitProductId, component.getId(),
                        restored.getLotNo(), restored.getSerialNo(), restored.getExpiryDate(), BigDecimal.ONE);
            }
        } else {
            String lotNo = selection == null ? null : selection.getLotNo();
            if (lotNo == null || lotNo.isBlank()) {
                throw new BusinessRuleViolationException(
                        "Kit bileseni '" + component.getProductName() + "' için iade edilen Lot/Parti No secimi zorunludur.");
            }
            LocalDate expiryDate = null;
            if ("LOT_EXPIRY".equals(type)) {
                expiryDate = stockLotRepository.findIdentity(companyId, component.getId(), warehouseId, lotNo, null)
                        .map(StockLot::getExpiryDate)
                        .orElseThrow(() -> new BusinessRuleViolationException(
                                "'" + lotNo + "' lotu bulunamadı - SKT takipli bileşende var olmayan bir lota iade yapılamaz."));
            }
            StockLot restored = stockLotService.receive(companyId, component, warehouseId, compQty, lotNo, null,
                    null, expiryDate, null);
            recordRestoration(companyId, sourceType, sourceItemId, kitProductId, component.getId(),
                    restored.getLotNo(), restored.getSerialNo(), restored.getExpiryDate(), compQty);
        }
    }

    private void recordRestoration(Long companyId, String sourceType, Long sourceItemId, Long kitProductId,
            Long componentProductId, String lotNo, String serialNo, LocalDate expiryDate, BigDecimal quantity) {
        KitComponentConsumption row = new KitComponentConsumption();
        row.setCompanyId(companyId);
        row.setSourceType(sourceType);
        row.setSourceItemId(sourceItemId);
        row.setKitProductId(kitProductId);
        row.setComponentProductId(componentProductId);
        row.setLotNo(lotNo);
        row.setSerialNo(serialNo);
        row.setExpiryDate(expiryDate);
        row.setQuantity(quantity);
        kitComponentConsumptionRepository.save(row);
    }

    private void consumeComponentLots(Long companyId, Long warehouseId, Product component, BigDecimal compQty,
            ComponentSerialSelectionDto selection, String sourceType, Long sourceItemId, Long kitProductId) {
        String type = component.getTrackingType();
        if ("SERIAL".equals(type)) {
            if (compQty.stripTrailingZeros().scale() > 0) {
                throw new BusinessRuleViolationException(
                        "Kit bileseni '" + component.getProductName() + "' için gereken miktar (" + compQty
                                + ") tam sayi değil - seri no takipli bilesende kesirli miktar desteklenmez.");
            }
            List<String> serials = selection == null ? null : selection.getSerialNumbers();
            if (serials == null || serials.size() != compQty.intValue()) {
                throw new BusinessRuleViolationException(
                        "Kit bileseni '" + component.getProductName() + "' için Seri No secimi zorunludur (gereken: " + compQty + " adet).");
            }
            for (String serial : serials) {
                var consumed = stockLotService.issue(companyId, component, warehouseId, BigDecimal.ONE, null, serial);
                recordConsumptions(companyId, sourceType, sourceItemId, kitProductId, component.getId(), consumed);
            }
        } else {
            String lotNo = selection == null ? null : selection.getLotNo();
            var consumed = stockLotService.issue(companyId, component, warehouseId, compQty, lotNo, null);
            recordConsumptions(companyId, sourceType, sourceItemId, kitProductId, component.getId(), consumed);
        }
    }

    private void recordConsumptions(Long companyId, String sourceType, Long sourceItemId, Long kitProductId,
            Long componentProductId, List<StockLotService.Consumption> consumed) {
        for (StockLotService.Consumption c : consumed) {
            KitComponentConsumption row = new KitComponentConsumption();
            row.setCompanyId(companyId);
            row.setSourceType(sourceType);
            row.setSourceItemId(sourceItemId);
            row.setKitProductId(kitProductId);
            row.setComponentProductId(componentProductId);
            row.setLotNo(c.lotNo());
            row.setSerialNo(c.serialNo());
            row.setExpiryDate(c.expiryDate());
            row.setQuantity(c.quantity());
            kitComponentConsumptionRepository.save(row);
        }
    }
}
