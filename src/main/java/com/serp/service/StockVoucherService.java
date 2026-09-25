package com.serp.service;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherStatus;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.engine.PostingContext;
import com.serp.engine.ProductAccountBreakdownLine;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockVoucherItemRepository;
import com.serp.repository.StockVoucherRepository;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.service.wms.WmsStagingGateService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine). Dağınık Fire/Zayi +
 * Konsinye + Depo Transfer + Sayım Farkı + Stok Açılış/Manuel Düzeltme akışları burada birleşir.
 *
 * <p>Yaşam döngüsü:
 * <ul>
 *   <li><b>DRAFT</b> - stok/muhasebe/irsaliye etkisi YOK. Güncellenebilir / silinebilir.</li>
 *   <li><b>APPROVED</b> - atomik: birim maliyet mühürlenir (WACC snapshot), stok hareketi işlenir,
 *       parametrik yevmiye (posting_rules) atılır, konsinyede resmi Konsinye İrsaliyesi doğar.</li>
 *   <li><b>CANCELLED</b> - ters stok hareketi + ters yevmiye kaydı.</li>
 * </ul>
 *
 * <p>Muhasebe hesap kodları KODA GÖMÜLÜ DEĞİLDİR - {@code STOCK_VOUCHER_*} posting event'leri
 * üzerinden {@code /accounting/posting-rules} (Yevmiye Otomasyonu) tablosundan okunur.
 */
@Service
public class StockVoucherService {

    private final StockVoucherRepository repository;
    private final StockVoucherItemRepository itemRepository;
    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final JournalPostingService journalPostingService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final ConsignmentBalanceRepository consignmentBalanceRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final WarehouseLocationRepository warehouseLocationRepository;
    private final WarehouseLocationService warehouseLocationService;
    // bkz. PROGRESS madde 141 - WMS otomatik taslak tetikleme (bkz. DomainEventType.DELIVERY_NOTE_CREATED).
    private final DomainEventDispatcher domainEventDispatcher;
    // bkz. canlı bulgu (kullanıcı) - Mal Kabul/Sevkiyat zemini olan bir depoda OPENING/CONSIGNMENT
    // giriş-çıkışı da İrsaliye/Fatura ile AYNI kapıdan geçmeli; bu sınıf eskiden WmsStagingGateService'ten
    // tamamen habersizdi (madde 163'ün kapsamı bu ekranı atlamıştı).
    private final WmsStagingGateService wmsStagingGateService;
    // bkz. PROGRESS madde 169 - canlı bulgu: bu sınıf hiçbir zaman StockLotService'i çağırmıyordu
    // (staged/normal fark etmeksizin) - lot/seri/SKT takipli üründe Stok Fişi ile giriş/çıkış
    // yapıldığında stock_lots hiç güncellenmiyordu (İrsaliye/Fatura'nın aksine).
    private final StockLotService stockLotService;
    // bkz. PROGRESS madde 181 - canlı bulgu (bug-hunting fork'u): pasif (is_active=false) ürün
    // kontrolü (madde 130 BUG-C-005) yalnızca Sipariş/Fatura'da vardı - Stok Fişi bundan tamamen
    // habersizdi, pasif bir ürünle doğrudan onaylanabilen bir fiş oluşturulabiliyordu.
    private final OrderReferenceValidator orderReferenceValidator;
    private final KitComponentService kitComponentService;
    private final ConsignmentMemoService consignmentMemoService;

    private final SystemParameterService systemParameterService;

    public StockVoucherService(StockVoucherRepository repository, StockVoucherItemRepository itemRepository,
            ProductRepository productRepository, StockMovementService stockMovementService,
            JournalPostingService journalPostingService, DocumentNumberGenerator documentNumberGenerator,
            ConsignmentBalanceRepository consignmentBalanceRepository, DeliveryNoteRepository deliveryNoteRepository,
            WarehouseLocationRepository warehouseLocationRepository, WarehouseLocationService warehouseLocationService,
            DomainEventDispatcher domainEventDispatcher, WmsStagingGateService wmsStagingGateService,
            StockLotService stockLotService, OrderReferenceValidator orderReferenceValidator,
            KitComponentService kitComponentService, ConsignmentMemoService consignmentMemoService,
            SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
        this.kitComponentService = kitComponentService;
        this.consignmentMemoService = consignmentMemoService;
        this.repository = repository;
        this.itemRepository = itemRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.journalPostingService = journalPostingService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.consignmentBalanceRepository = consignmentBalanceRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.warehouseLocationRepository = warehouseLocationRepository;
        this.warehouseLocationService = warehouseLocationService;
        this.domainEventDispatcher = domainEventDispatcher;
        this.wmsStagingGateService = wmsStagingGateService;
        this.stockLotService = stockLotService;
        this.orderReferenceValidator = orderReferenceValidator;
    }

    /** bkz. sınıf yorumu - yalnızca OPENING için (SCRAP/COUNT_DIFF/TRANSFER/LOCATION_TRANSFER
     * bilinçli olarak KAPSAM DIŞI: fiziksel mal kabul/sevkiyat değil, muhasebe/envanter düzeltmesi
     * ya da depolar arası iç hareket). CONSIGNMENT de KAPSAM DIŞI: {@link
     * #createConsignmentDeliveryNote} zaten kendi DELIVERY_NOTE_CREATED olayını yayınlıyor - staging
     * açık depoda WmsAutoDraftListener ZATEN bir taslak doğuruyor; burada AYRICA gate edilirse aynı
     * fiziki hareket için İKİ AYRI (mükerrer) WMS taslağı oluşurdu. */
    private boolean isWmsGateEligible(StockVoucherType type) {
        return type == StockVoucherType.OPENING;
    }

    private com.serp.domain.common.PartyType partyTypeOf(StockVoucher v) {
        return v.getPartyType() == null ? null : com.serp.domain.common.PartyType.valueOf(v.getPartyType());
    }

    // ─────────────────────────────── sorgular ───────────────────────────────

    public List<StockVoucher> list(Long companyId) {
        return repository.findByCompanyIdOrderByVoucherDateDescIdDesc(companyId);
    }

    public StockVoucher get(Long companyId, Long id) {
        StockVoucher v = repository.findWithItemsById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Stok fişi bulunamadı: id=" + id));
        return v;
    }

    // ─────────────────────────────── DRAFT CRUD ───────────────────────────────

    @Transactional
    public StockVoucher create(Long companyId, Long userId, StockVoucher draft, List<StockVoucherItem> items) {
        return create(companyId, userId, draft, items, true);
    }

    /** bkz. PROGRESS madde 183 - canlı bulgu: {@code createFromCountDiffs} (Sayım onayının
     * ürettiği sistem-kaynaklı mutabakat fişi) {@code enforceActiveProductGuard=false} ile
     * çağrılır - madde 181'in korumasının amacı kullanıcının YENİ bir belgeye BİLİNÇLİ olarak
     * pasif ürün eklemesini engellemektir (BUG-C-005); burada ürün zaten fiilen depoda vardı ve
     * fiziksel sayım gerçeği ürünün aktiflik durumundan bağımsızdır - koruma bu senaryoda sayımı
     * kalıcı olarak kilitleyen bir engelden başka bir şey üretmezdi. */
    @Transactional
    public StockVoucher create(Long companyId, Long userId, StockVoucher draft, List<StockVoucherItem> items,
            boolean enforceActiveProductGuard) {
        if (draft.getVoucherType() == StockVoucherType.OPENING
                && !systemParameterService.getBoolean(companyId, "INV_TX_ALLOW_MANUAL_ADJUSTMENT", true)) {
            throw new BusinessRuleViolationException("Elle stok düzeltme/açılış fişi girişi kapalıdır (INV_TX_ALLOW_MANUAL_ADJUSTMENT).");
        }
        draft.setId(null);
        draft.setCompanyId(companyId);
        draft.setCreatedBy(userId);
        draft.setStatus(StockVoucherStatus.DRAFT);
        draft.setJournalEntryId(null);
        draft.setReversalJournalEntryId(null);
        draft.setDeliveryNoteId(null);
        draft.setApprovedAt(null);
        draft.setApprovedBy(null);
        draft.setCancelledAt(null);
        draft.setCancelledBy(null);
        if (draft.getVoucherDate() == null) {
            draft.setVoucherDate(LocalDate.now());
        }
        if (draft.getVoucherNo() == null || draft.getVoucherNo().isBlank()) {
            draft.setVoucherNo(nextVoucherNo(companyId, draft.getVoucherType()));
        }
        if (repository.existsByCompanyIdAndVoucherNo(companyId, draft.getVoucherNo())) {
            throw new BusinessRuleViolationException("Bu fiş numarası zaten var: " + draft.getVoucherNo());
        }
        validateHeader(draft);
        if (enforceActiveProductGuard) {
            orderReferenceValidator.requireProducts(companyId, items.stream().map(StockVoucherItem::getProductId).toList());
        }
        draft.getItems().clear();
        StockVoucher saved = repository.save(draft);
        attachItems(saved, items);
        return get(companyId, saved.getId());
    }

    @Transactional
    public StockVoucher update(Long companyId, Long id, StockVoucher patch, List<StockVoucherItem> items) {
        StockVoucher v = get(companyId, id);
        requireDraft(v);
        v.setVoucherType(patch.getVoucherType());
        v.setVoucherDate(patch.getVoucherDate() == null ? v.getVoucherDate() : patch.getVoucherDate());
        v.setDirection(patch.getDirection());
        v.setWarehouseId(patch.getWarehouseId());
        v.setSourceWarehouseId(patch.getSourceWarehouseId());
        v.setTargetWarehouseId(patch.getTargetWarehouseId());
        v.setPartyType(patch.getPartyType());
        v.setPartyId(patch.getPartyId());
        v.setReasonCode(patch.getReasonCode());
        v.setReferenceNo(patch.getReferenceNo());
        v.setVatAdjustment(patch.getVatAdjustment() != null && patch.getVatAdjustment());
        v.setInventoryCountId(patch.getInventoryCountId());
        v.setNotes(patch.getNotes());
        validateHeader(v);
        orderReferenceValidator.requireProducts(companyId, items.stream().map(StockVoucherItem::getProductId).toList());
        // Eski kalemler YALNIZCA orphanRemoval ile silinir. Önce toplu JPQL DELETE (deleteByVoucherId) +
        // ardından clear() yapılıyordu: toplu silme persistence context'i atladığından Hibernate aynı
        // satırları flush'ta ikinci kez silmeye çalışıyor, "Row was updated or deleted by another
        // transaction" → 409 OPTIMISTIC_LOCK dönüyordu - hiçbir taslak stok fişi düzenlenemiyordu.
        v.getItems().clear();
        repository.saveAndFlush(v);
        attachItems(v, items);
        return get(companyId, id);
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        StockVoucher v = get(companyId, id);
        requireDraft(v);
        repository.delete(v);
    }

    // ─────────────────────────────── APPROVE ───────────────────────────────

    @Transactional
    public StockVoucher approve(Long companyId, Long id, Long userId) {
        StockVoucher v = get(companyId, id);
        requireDraft(v);
        if (v.getItems().isEmpty()) {
            throw new BusinessRuleViolationException("Fişte hiç kalem yok.");
        }

        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;

        // bkz. sınıf yorumu - deferInbound/deferOutbound true ise bu döngüde HİÇ stok hareketi
        // üretilmez; döngü sonunda TEK bir WMS Mal Kabul/Sevkiyat taslağı (tüm kalemlerle) açılır.
        var wmsWarehouse = isWmsGateEligible(v.getVoucherType())
                ? wmsStagingGateService.findWarehouse(companyId, v.getWarehouseId()) : null;
        boolean deferInbound = wmsWarehouse != null && !isOut(v) && wmsStagingGateService.isInboundDeferred(wmsWarehouse);
        boolean deferOutbound = wmsWarehouse != null && isOut(v) && wmsStagingGateService.isOutboundDeferred(wmsWarehouse);

        for (StockVoucherItem it : v.getItems()) {
            Product product = productRepository.findById(it.getProductId())
                    .orElseThrow(() -> new BusinessRuleViolationException("Ürün bulunamadı: id=" + it.getProductId()));
            BigDecimal fallbackCost = positive(product.getMovingAvgCost(), product.getPurchasePrice());

            BigDecimal sealedCost;
            switch (v.getVoucherType()) {
                case SCRAP -> {
                    sealedCost = applyOut(companyId, it, product, v.getWarehouseId(), StockMovementType.FIRE_ZAYI, v.getId(), fallbackCost);
                    if (Boolean.TRUE.equals(v.getVatAdjustment())) {
                        BigDecimal rate = it.getVatRate() != null && it.getVatRate().signum() > 0
                                ? it.getVatRate() : nz(product.getPurchaseVatRate());
                        it.setVatRate(rate);
                        BigDecimal lineCost = it.getQuantity().multiply(sealedCost).setScale(2, RoundingMode.HALF_UP);
                        totalVat = totalVat.add(lineCost.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
                    }
                }
                case COUNT_DIFF -> {
                    if (isOut(v)) {
                        sealedCost = applyOut(companyId, it, product, v.getWarehouseId(), StockMovementType.SAYIM, v.getId(), fallbackCost);
                        // Noksan malın indirilen KDV'si iptal edilir (197 borç / 191 alacak).
                        BigDecimal countRate = nz(product.getPurchaseVatRate());
                        BigDecimal countCost = it.getQuantity().multiply(sealedCost).setScale(2, RoundingMode.HALF_UP);
                        totalVat = totalVat.add(countCost.multiply(countRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
                    } else {
                        sealedCost = it.getUnitCost() != null && it.getUnitCost().signum() > 0 ? it.getUnitCost() : fallbackCost;
                        applyIn(companyId, it, product, v.getWarehouseId(), StockMovementType.SAYIM, v.getId(), sealedCost);
                    }
                }
                case OPENING -> {
                    if (isOut(v)) {
                        sealedCost = deferOutbound
                                ? (it.getUnitCost() != null && it.getUnitCost().signum() > 0 ? it.getUnitCost() : fallbackCost)
                                : applyOut(companyId, it, product, v.getWarehouseId(), StockMovementType.VOUCHER_OUT, v.getId(), fallbackCost);
                    } else {
                        sealedCost = it.getUnitCost() != null && it.getUnitCost().signum() > 0 ? it.getUnitCost() : fallbackCost;
                        if (!deferInbound) {
                            applyIn(companyId, it, product, v.getWarehouseId(), StockMovementType.VOUCHER_IN, v.getId(), sealedCost);
                        }
                    }
                }
                case TRANSFER -> {
                    sealedCost = applyOut(companyId, it, product, v.getSourceWarehouseId(), StockMovementType.TRANSFER_OUT, v.getId(), fallbackCost);
                    applyIn(companyId, it, product, v.getTargetWarehouseId(), StockMovementType.TRANSFER_IN, v.getId(), sealedCost);
                }
                case LOCATION_TRANSFER -> {
                    // bkz. madde 138 - genel depo stoğu / stock_movements / yevmiye ETKİLENMEZ;
                    // yalnızca stock_by_location bakiyesi kaynak lokasyondan hedef lokasyona taşınır.
                    requireLocations(v, it);
                    warehouseLocationService.adjustBalance(companyId, it.getSourceLocationId(), it.getProductId(), it.getQuantity().negate());
                    warehouseLocationService.adjustBalance(companyId, it.getTargetLocationId(), it.getProductId(), it.getQuantity());
                    sealedCost = BigDecimal.ZERO;
                }
                case CONSIGNMENT -> {
                    // bkz. isWmsGateEligible yorumu - CONSIGNMENT bilinçli olarak WMS gate'ine
                    // BAĞLANMAZ (kendi otomatik İrsaliyesi üzerinden zaten ayrı bir taslak doğuyor).
                    if (isOut(v)) {
                        sealedCost = applyOut(companyId, it, product, v.getWarehouseId(), StockMovementType.VOUCHER_OUT, v.getId(), fallbackCost);
                    } else {
                        sealedCost = it.getUnitCost() != null && it.getUnitCost().signum() > 0 ? it.getUnitCost() : fallbackCost;
                        // bkz. test.md STK-08 - emanet mal (mülkiyet tedarikçide) maliyetimize GİRMEZ: yalnız miktar.
                        applyIn(companyId, it, product, v.getWarehouseId(), StockMovementType.VOUCHER_IN, v.getId(), sealedCost, true);
                    }
                    adjustConsignmentBalance(companyId, v, it, it.getQuantity(),
                            it.getQuantity().multiply(sealedCost).setScale(2, RoundingMode.HALF_UP));
                }
                default -> throw new BusinessRuleViolationException("Bilinmeyen fiş türü: " + v.getVoucherType());
            }
            // bkz. test.md STK-04 - maliyeti sıfır/tanımsız (üründe ne kalem maliyeti ne de
            // hareketli ortalama/alış fiyatı var) Açılış/Fire fişleri hiçbir uyarı olmadan
            // "onaylandı" görünüyor ama sıfır tutar yüzünden yevmiyeye HİÇ düşmüyordu (satır 330
            // - totalCost==0 VE totalVat==0 ise postalama tetiklenmiyor). LOCATION_TRANSFER'de
            // sealedCost BİLİNÇLİ olarak sıfırdır (muhasebe etkisi yok) - kapsam dışı.
            if ((v.getVoucherType() == StockVoucherType.SCRAP || v.getVoucherType() == StockVoucherType.OPENING)
                    && sealedCost.signum() <= 0) {
                throw new BusinessRuleViolationException(
                        "Ürün '" + product.getProductName() + "' için maliyet sıfır ya da tanımsız - "
                                + (v.getVoucherType() == StockVoucherType.OPENING ? "Açılış" : "Fire/Zayi")
                                + " fişi bu şekilde onaylanamaz. Kalem üzerinde gerçek birim maliyeti girin.");
            }
            it.setUnitCost(sealedCost.setScale(2, RoundingMode.HALF_UP));
            itemRepository.save(it);
            totalCost = totalCost.add(it.getQuantity().multiply(it.getUnitCost()).setScale(2, RoundingMode.HALF_UP));
        }

        if (deferInbound || deferOutbound) {
            // bkz. PROGRESS madde 168 - Açılış Fişi kaleminde Lot No/SKT girildiyse Mal Kabul/
            // Sevkiyat taslağına taşınır.
            var lines = v.getItems().stream()
                    .map(it -> new WmsStagingGateService.InvoiceStagingLine(it.getProductId(), it.getQuantity(),
                            it.getLotNo(), null, null, it.getExpiryDate(), null))
                    .toList();
            if (deferInbound) {
                wmsStagingGateService.ensureInboundDraftForInvoice(companyId, userId, wmsWarehouse,
                        "STOCK_VOUCHER", v.getId(), partyTypeOf(v), v.getPartyId(), v.getVoucherNo(), lines);
            } else {
                wmsStagingGateService.ensureOutboundDraftForInvoice(companyId, userId, wmsWarehouse,
                        "STOCK_VOUCHER", v.getId(), partyTypeOf(v), v.getPartyId(), v.getVoucherNo(), lines);
            }
        }

        v.setTotalCost(totalCost.setScale(2, RoundingMode.HALF_UP));
        v.setTotalVatAdjustment(totalVat.setScale(2, RoundingMode.HALF_UP));

        // konsinye → otomatik resmi Konsinye İrsaliyesi
        if (v.getVoucherType() == StockVoucherType.CONSIGNMENT) {
            v.setDeliveryNoteId(createConsignmentDeliveryNote(companyId, v).getId());
            // bkz. test.md STK-05 - fişteki maliyet artık "süs" değil: nazım hesaplara yazılır (rol tanımsızsa
            // onay engellenir). Kayıt Konsinye Sat/Al faturasıyla ya da fiş iptaliyle kapanır.
            var memo = consignmentMemoService.post(companyId, v.getDirection(), true, totalCost, v.getVoucherDate(),
                    PostingEventType.STOCK_VOUCHER_CONSIGNMENT_APPROVED, v.getId(), voucherLabel(v), userId);
            if (memo != null) {
                v.setJournalEntryId(memo.getId());
            }
        }

        // parametrik yevmiye (posting_rules) - transfer + konsinye hariç
        PostingEventType event = approvalEvent(v);
        if (event != null && (totalCost.signum() > 0 || totalVat.signum() > 0)) {
            PostingContext ctx = PostingContext.builder()
                    .companyId(companyId)
                    .eventType(event)
                    .sourceDocumentId(v.getId())
                    .costTotal(totalCost)
                    .vatTotal(totalVat)
                    .entryDate(v.getVoucherDate())
                    .description(voucherLabel(v))
                    .productAccountBreakdown(productAccountBreakdownOf(v))
                    .build();
            journalPostingService.postOrWarn(ctx).ifPresent(je -> v.setJournalEntryId(je.getId()));
        }

        v.setStatus(StockVoucherStatus.APPROVED);
        v.setApprovedAt(LocalDateTime.now());
        v.setApprovedBy(userId);
        return repository.save(v);
    }

    // ─────────────────────────────── CANCEL ───────────────────────────────

    @Transactional
    public StockVoucher cancel(Long companyId, Long id, Long userId) {
        StockVoucher v = get(companyId, id);
        if (v.getStatus() != StockVoucherStatus.APPROVED) {
            throw new BusinessRuleViolationException("Yalnızca ONAYLANDI durumundaki fiş iptal edilebilir.");
        }

        // bkz. approve()'daki AYNI karar - deferInbound/deferOutbound ise onayda stok hiç
        // hareket ETMEMİŞTİ (WMS taslağına ertelenmişti); burada da ters kayıt ÜRETİLMEZ, bunun
        // yerine döngü sonunda bağlı WMS taslağı kendi reversal mantığıyla iptal edilir.
        var wmsWarehouse = isWmsGateEligible(v.getVoucherType())
                ? wmsStagingGateService.findWarehouse(companyId, v.getWarehouseId()) : null;
        boolean deferInbound = wmsWarehouse != null && !isOut(v) && wmsStagingGateService.isInboundDeferred(wmsWarehouse);
        boolean deferOutbound = wmsWarehouse != null && isOut(v) && wmsStagingGateService.isOutboundDeferred(wmsWarehouse);

        for (StockVoucherItem it : v.getItems()) {
            BigDecimal cost = it.getUnitCost();
            switch (v.getVoucherType()) {
                case SCRAP -> reverseOut(companyId, it, v.getWarehouseId(), v.getId(), cost);
                case COUNT_DIFF -> {
                    if (isOut(v)) {
                        reverseOut(companyId, it, v.getWarehouseId(), v.getId(), cost);
                    } else {
                        reverseIn(companyId, it, v.getWarehouseId(), v.getId(), cost, StockMovementType.SAYIM);
                    }
                }
                case OPENING -> {
                    if (isOut(v)) {
                        if (!deferOutbound) {
                            reverseOut(companyId, it, v.getWarehouseId(), v.getId(), cost);
                        }
                    } else if (!deferInbound) {
                        reverseIn(companyId, it, v.getWarehouseId(), v.getId(), cost, StockMovementType.VOUCHER_IPTAL);
                    }
                }
                case TRANSFER -> {
                    stockMovementService.recordIn(companyId, it.getProductId(), v.getSourceWarehouseId(),
                            StockMovementType.TRANSFER_IPTAL, v.getId(), it.getQuantity(), cost);
                    warehouseLocationService.adjustBalanceIfLocationRequired(companyId, v.getSourceWarehouseId(),
                            it.getProductId(), it.getQuantity());
                    stockMovementService.recordOut(companyId, it.getProductId(), v.getTargetWarehouseId(),
                            StockMovementType.TRANSFER_IPTAL, v.getId(), it.getQuantity(), cost);
                    warehouseLocationService.adjustBalanceIfLocationRequired(companyId, v.getTargetWarehouseId(),
                            it.getProductId(), it.getQuantity().negate());
                    // bkz. PROGRESS madde 188 - canlı bulgu (bug-hunting fork'u, 18. tur): applyOut/
                    // applyIn (onay anında) lot takipli üründe stockLotService.issue/receive
                    // çağırıp lotu kaynaktan hedefe TAŞIYORDU (it.getLotNo() o an hangi parti
                    // taşındığını tutar); bu iptal dalı bunun simetriğini hiç yapmıyordu -
                    // company-wide toplam doğru kalsa da stock_lots depo-bazlı kırılımda hedef
                    // depoda kalıcı hayalet bakiye, kaynak depoda kalıcı eksik bakiye bırakıyordu.
                    Product transferredProduct = productRepository.findById(it.getProductId()).orElse(null);
                    if (stockLotService.isTracked(transferredProduct)) {
                        var movedBack = stockLotService.issue(companyId, transferredProduct, v.getTargetWarehouseId(),
                                it.getQuantity(), it.getLotNo());
                        String restoredLotNo = !movedBack.isEmpty() ? movedBack.get(0).lotNo() : it.getLotNo();
                        stockLotService.receive(companyId, transferredProduct, v.getSourceWarehouseId(), it.getQuantity(),
                                restoredLotNo, null, null, it.getExpiryDate(), null);
                    }
                }
                case LOCATION_TRANSFER -> {
                    // ters: hedef lokasyondan düş, kaynak lokasyona geri ekle
                    warehouseLocationService.adjustBalance(companyId, it.getTargetLocationId(), it.getProductId(), it.getQuantity().negate());
                    warehouseLocationService.adjustBalance(companyId, it.getSourceLocationId(), it.getProductId(), it.getQuantity());
                }
                case CONSIGNMENT -> {
                    if (isOut(v)) {
                        reverseOut(companyId, it, v.getWarehouseId(), v.getId(), cost);
                    } else {
                        reverseIn(companyId, it, v.getWarehouseId(), v.getId(), cost, StockMovementType.VOUCHER_IPTAL, true);
                    }
                    adjustConsignmentBalance(companyId, v, it, it.getQuantity().negate(),
                            it.getQuantity().multiply(nz(cost)).setScale(2, RoundingMode.HALF_UP).negate());
                }
                default -> { /* yok */ }
            }
        }
        if (deferInbound || deferOutbound) {
            wmsStagingGateService.cancelLinkedWmsDrafts(companyId, "STOCK_VOUCHER", v.getId());
        }

        // ters yevmiye
        PostingEventType reversalEvent = cancellationEvent(v);
        if (reversalEvent != null && v.getJournalEntryId() != null
                && (v.getTotalCost().signum() > 0 || v.getTotalVatAdjustment().signum() > 0)) {
            PostingContext ctx = PostingContext.builder()
                    .companyId(companyId)
                    .eventType(reversalEvent)
                    .sourceDocumentId(v.getId())
                    .costTotal(v.getTotalCost())
                    .vatTotal(v.getTotalVatAdjustment())
                    .entryDate(LocalDate.now())
                    .description("İptal - " + voucherLabel(v))
                    .productAccountBreakdown(productAccountBreakdownOf(v))
                    .build();
            journalPostingService.postOrWarn(ctx).ifPresent(je -> v.setReversalJournalEntryId(je.getId()));
        }

        // bkz. test.md STK-05 - konsinye nazım kaydının tersi.
        if (v.getVoucherType() == StockVoucherType.CONSIGNMENT && v.getJournalEntryId() != null) {
            var memo = consignmentMemoService.post(companyId, v.getDirection(), false, v.getTotalCost(), LocalDate.now(),
                    PostingEventType.STOCK_VOUCHER_CONSIGNMENT_CANCELLED, v.getId(), "İptal - " + voucherLabel(v), userId);
            if (memo != null) {
                v.setReversalJournalEntryId(memo.getId());
            }
        }

        // konsinye irsaliyesi iptal
        if (v.getDeliveryNoteId() != null) {
            deliveryNoteRepository.findById(v.getDeliveryNoteId()).ifPresent(dn -> {
                dn.setStatus(com.serp.domain.deliverynote.DeliveryNoteStatus.CANCELLED);
                deliveryNoteRepository.save(dn);
            });
        }

        v.setStatus(StockVoucherStatus.CANCELLED);
        v.setCancelledAt(LocalDateTime.now());
        v.setCancelledBy(userId);
        return repository.save(v);
    }

    // ─────────────────────────────── Sayım entegrasyonu ───────────────────────────────

    /** bkz. PROGRESS madde 137 bölüm 5 - Sayım Panelinden fişe dönüşüm: fark eksik → SCRAP(OUT),
     * fark fazla → COUNT_DIFF(IN); ikisi de TASLAK olarak Merkezi Konsola düşer.
     * @deprecated bkz. PROGRESS madde 179 - {@code voucherDate} argümanlı overload'ı kullanın;
     *     bu geriye-dönük uyumluluk için korunur, fişin tarihini sayım BAŞLANGICI yerine
     *     bugüne (LocalDate.now()) düşürür. */
    @Deprecated
    @Transactional
    public List<StockVoucher> createFromCountDiffs(Long companyId, Long userId, Long inventoryCountId,
            Long warehouseId, String countingNumber,
            List<CountDiffLine> deficits, List<CountDiffLine> surpluses) {
        return createFromCountDiffs(companyId, userId, inventoryCountId, warehouseId, countingNumber, null, deficits, surpluses);
    }

    /** bkz. PROGRESS madde 179 - canlı bulgu: fişin tarihi artık sayım BAŞLANGICINI
     * ({@code voucherDate}, çağıran {@code StockCountingService#approve}'dan sayımın
     * {@code createdAt}'i geçirilir) baz alır - farkın hangi ana ait olduğunu doğru yansıtır. */
    @Transactional
    public List<StockVoucher> createFromCountDiffs(Long companyId, Long userId, Long inventoryCountId,
            Long warehouseId, String countingNumber, java.time.LocalDate voucherDate,
            List<CountDiffLine> deficits, List<CountDiffLine> surpluses) {
        List<StockVoucher> created = new java.util.ArrayList<>();
        // aynı sayım için mevcut TASLAK fişler varsa yenilenir (idempotent tekrar-analiz)
        repository.findByCompanyIdAndInventoryCountId(companyId, inventoryCountId).stream()
                .filter(x -> x.getStatus() == StockVoucherStatus.DRAFT)
                .forEach(repository::delete);

        if (!deficits.isEmpty()) {
            StockVoucher d = new StockVoucher();
            d.setVoucherType(StockVoucherType.COUNT_DIFF);
            d.setDirection("OUT");
            d.setWarehouseId(warehouseId);
            d.setReasonCode("SAYIM_EKSIGI");
            d.setInventoryCountId(inventoryCountId);
            d.setVoucherDate(voucherDate);
            d.setNotes("Sayım Eksiği - " + countingNumber);
            created.add(create(companyId, userId, d, toItems(deficits), false));
        }
        if (!surpluses.isEmpty()) {
            StockVoucher s = new StockVoucher();
            s.setVoucherType(StockVoucherType.COUNT_DIFF);
            s.setDirection("IN");
            s.setWarehouseId(warehouseId);
            s.setReasonCode("SAYIM_FAZLASI");
            s.setInventoryCountId(inventoryCountId);
            s.setVoucherDate(voucherDate);
            s.setNotes("Sayım Fazlası - " + countingNumber);
            created.add(create(companyId, userId, s, toItems(surpluses), false));
        }
        return created;
    }

    public record CountDiffLine(Long productId, BigDecimal quantity, BigDecimal unitCost) {}

    private List<StockVoucherItem> toItems(List<CountDiffLine> lines) {
        return lines.stream().map(l -> {
            StockVoucherItem it = new StockVoucherItem();
            it.setProductId(l.productId());
            it.setQuantity(l.quantity());
            it.setUnitCost(l.unitCost() == null ? BigDecimal.ZERO : l.unitCost());
            return it;
        }).toList();
    }

    // ─────────────────────────────── yardımcılar ───────────────────────────────

    private void attachItems(StockVoucher v, List<StockVoucherItem> items) {
        if (items == null) {
            return;
        }
        for (StockVoucherItem it : items) {
            if (it.getProductId() == null || it.getQuantity() == null || it.getQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException("Her kalemde ürün ve sıfırdan büyük miktar zorunludur.");
            }
            it.setId(null);
            it.setVoucher(v);
            if (it.getUnitCost() == null) {
                it.setUnitCost(BigDecimal.ZERO);
            }
            if (it.getVatRate() == null) {
                it.setVatRate(BigDecimal.ZERO);
            }
            // bkz. PROGRESS madde 184 - kit/BOM bileşen seçimi: Jackson istek gövdesinden gelen
            // @Transient alanı (componentSerialSelections), JSON olarak kalıcı kolona yazılır
            // (approve() ÇOK SONRA, ayrı bir istekte çağrılabildiğinden bu veri kalıcı olmalı).
            if (it.getComponentSerialSelections() != null) {
                it.setComponentSerialSelectionsJson(kitComponentService.serializeSelections(it.getComponentSerialSelections()));
            }
            itemRepository.save(it);
            // İlişkinin her iki ucunu da güncel tut - aynı persistence context içinde (tek
            // transaction'lık akışlar + testler) get() birinci-seviye önbellekten döndüğünde
            // items koleksiyonu boş kalmasın (bkz. madde 137 - approve "kalem yok" hatası).
            v.getItems().add(it);
        }
    }

    private BigDecimal applyOut(Long companyId, StockVoucherItem it, Product product, Long warehouseId, StockMovementType type,
            Long sourceId, BigDecimal fallbackCost) {
        // bkz. PROGRESS madde 184 - canlı bulgu: kit (BOM/set ürün) kalemi bu fişte eskiden
        // yalnızca kit'in KENDİ (her zaman 0 olan) stok alanına doğrudan `recordOut` uyguluyordu -
        // bileşenlere hiç dokunulmuyordu (StockVoucherService'de kit desteği hiç yoktu). Ortak
        // KitComponentService artık bileşen bazında stok/lokasyon/lot-seri düşümünü yapar.
        if (kitComponentService.isKit(product)) {
            BigDecimal kitCost = kitComponentService.consumeOutbound(companyId, it.getProductId(), it.getQuantity(),
                    warehouseId, type, sourceId, "STOCK_VOUCHER", it.getId(), it.getComponentSerialSelectionsJson());
            return it.getQuantity().signum() > 0 ? kitCost.divide(it.getQuantity(), 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        }
        StockMovement mv = stockMovementService.recordOut(companyId, it.getProductId(), warehouseId, type,
                sourceId, it.getQuantity(), fallbackCost);
        // bkz. PROGRESS madde 169 - canlı bulgu: lot/seri/SKT takipli üründe bu çağrı eskiden hiç
        // yapılmıyordu - İrsaliye/Fatura kalemleriyle AYNI desen (kullanıcı Lot No belirttiyse
        // onunla, yoksa FEFO ile düşülür; fiilen tüketilen lot kaleme geri yazılır).
        if (stockLotService.isTracked(product)) {
            var consumed = stockLotService.issue(companyId, product, warehouseId, it.getQuantity(), it.getLotNo());
            if (!consumed.isEmpty()) {
                it.setLotNo(consumed.get(0).lotNo());
                it.setExpiryDate(consumed.get(0).expiryDate());
            }
        }
        // bkz. PROGRESS madde 171 - canlı bulgu: lokasyon takipli ama staging KAPALI bir depoda
        // bu çağrı eskiden hiç yapılmıyordu - stock_by_location hiç güncellenmiyordu.
        warehouseLocationService.adjustBalanceIfLocationRequired(companyId, warehouseId, it.getProductId(), it.getQuantity().negate());
        return mv != null && mv.getUnitCost() != null && mv.getUnitCost().signum() > 0 ? mv.getUnitCost() : fallbackCost;
    }

    /** bkz. {@link #applyOut} - simetriği, giriş yönü (COUNT_DIFF/OPENING/TRANSFER/CONSIGNMENT'ın
     * IN dalları) için. */
    private void applyIn(Long companyId, StockVoucherItem it, Product product, Long warehouseId, StockMovementType type,
            Long sourceId, BigDecimal cost) {
        applyIn(companyId, it, product, warehouseId, type, sourceId, cost, false);
    }

    /** {@code costNeutral=true}: konsinye emanet giriş (test.md STK-08) - miktar artar, maliyet motoru etkilenmez. */
    private void applyIn(Long companyId, StockVoucherItem it, Product product, Long warehouseId, StockMovementType type,
            Long sourceId, BigDecimal cost, boolean costNeutral) {
        if (costNeutral) {
            stockMovementService.recordInCostNeutral(companyId, it.getProductId(), warehouseId, type, sourceId, it.getQuantity(), cost);
        } else {
            stockMovementService.recordIn(companyId, it.getProductId(), warehouseId, type, sourceId, it.getQuantity(), cost);
        }
        if (stockLotService.isTracked(product)) {
            stockLotService.receive(companyId, product, warehouseId, it.getQuantity(), it.getLotNo(), null, null,
                    it.getExpiryDate(), null);
        }
        // bkz. PROGRESS madde 171 - canlı bulgu: AYNI eksiklik, giriş yönünde.
        warehouseLocationService.adjustBalanceIfLocationRequired(companyId, warehouseId, it.getProductId(), it.getQuantity());
    }

    private void reverseOut(Long companyId, StockVoucherItem it, Long warehouseId, Long sourceId, BigDecimal cost) {
        // bkz. PROGRESS madde 187 - canlı bulgu (bug-hunting fork'u): madde 185/186'nın düzelttiği
        // AYNI hata sınıfı burada da vardı - kit kalemli onaylı bir OUT yönlü fiş (SCRAP/
        // COUNT_DIFF-OUT/CONSIGNMENT-OUT/...) iptal edilince kit'in KENDİ stok alanına hayalet
        // giriş yazılıyor, bileşenler asla geri yüklenmiyordu (madde 184'ün applyOut'taki kit dalı
        // buraya hiç yansımamıştı).
        Product cancelledProduct = productRepository.findById(it.getProductId()).orElse(null);
        if (kitComponentService.isKit(cancelledProduct)) {
            kitComponentService.restoreInbound(companyId, it.getProductId(), it.getQuantity(), warehouseId,
                    StockMovementType.VOUCHER_IPTAL, sourceId, "STOCK_VOUCHER_CANCEL", it.getId(), "STOCK_VOUCHER",
                    it.getComponentSerialSelectionsJson());
            return;
        }
        stockMovementService.recordIn(companyId, it.getProductId(), warehouseId,
                StockMovementType.VOUCHER_IPTAL, sourceId, it.getQuantity(), cost);
        // bkz. PROGRESS madde 171 - applyOut'ta düşülen "GENEL" lokasyon bakiyesi, iptalde
        // simetrik olarak geri eklenir (aksi halde current_stock sıfıra dönerken
        // stock_by_location'da hayalet kalıntı birikir - bu fix'in kurduğu "toplamlar eşit
        // kalır" garantisi bozulur).
        warehouseLocationService.adjustBalanceIfLocationRequired(companyId, warehouseId, it.getProductId(), it.getQuantity());
        // bkz. PROGRESS madde 192 - canlı bulgu: madde 188'in yalnızca TRANSFER dalına eklediği
        // stockLotService simetrisi diğer OUT yönlü fiş türlerinde (SCRAP/COUNT_DIFF-OUT/
        // CONSIGNMENT-OUT) hiç genellenmemişti - applyOut'un issue()'ıyla SİMETRİK receive().
        if (stockLotService.isTracked(cancelledProduct)) {
            stockLotService.receive(companyId, cancelledProduct, warehouseId, it.getQuantity(), it.getLotNo(), null, null,
                    it.getExpiryDate(), null);
        }
    }

    /** bkz. {@link #reverseOut} - simetriği, bir IN hareketinin (COUNT_DIFF/OPENING/CONSIGNMENT'ın
     * IN dalı) iptali için. */
    private void reverseIn(Long companyId, StockVoucherItem it, Long warehouseId, Long sourceId, BigDecimal cost,
            StockMovementType type) {
        reverseIn(companyId, it, warehouseId, sourceId, cost, type, false);
    }

    private void reverseIn(Long companyId, StockVoucherItem it, Long warehouseId, Long sourceId, BigDecimal cost,
            StockMovementType type, boolean costNeutral) {
        if (costNeutral) {
            stockMovementService.recordOutCostNeutral(companyId, it.getProductId(), warehouseId, type, sourceId, it.getQuantity(), cost);
        } else {
            stockMovementService.recordOut(companyId, it.getProductId(), warehouseId, type, sourceId, it.getQuantity(), cost);
        }
        warehouseLocationService.adjustBalanceIfLocationRequired(companyId, warehouseId, it.getProductId(), it.getQuantity().negate());
        // bkz. PROGRESS madde 192 - AYNI genelleme, IN yönlü fiş türleri (COUNT_DIFF-IN/OPENING-IN/
        // CONSIGNMENT-IN) için: applyIn'in receive()'ıyla SİMETRİK issue().
        Product product = productRepository.findById(it.getProductId()).orElse(null);
        if (stockLotService.isTracked(product)) {
            stockLotService.issue(companyId, product, warehouseId, it.getQuantity(), it.getLotNo());
        }
    }

    private void adjustConsignmentBalance(Long companyId, StockVoucher v, StockVoucherItem it, BigDecimal delta,
            BigDecimal valueDelta) {
        String direction = "IN".equalsIgnoreCase(v.getDirection()) ? "IN" : "OUT";
        String partyType = v.getPartyType() == null ? "CUSTOMER" : v.getPartyType();
        ConsignmentBalance b = consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(
                        companyId, direction, partyType, v.getPartyId(), it.getProductId())
                .orElseGet(() -> {
                    ConsignmentBalance n = new ConsignmentBalance();
                    n.setCompanyId(companyId);
                    n.setDirection(direction);
                    n.setPartyType(partyType);
                    n.setPartyId(v.getPartyId());
                    n.setProductId(it.getProductId());
                    return n;
                });
        BigDecimal next = nz(b.getQtyOnHand()).add(delta);
        if (next.signum() < 0) {
            throw new BusinessRuleViolationException("Konsinye bakiye negatife düşemez (kalan: " + b.getQtyOnHand() + ")");
        }
        b.setQtyOnHand(next);
        // bkz. test.md STK-05 - nazım değer bakiyeyle birlikte izlenir (Konsinye Sat/Al oranla kapatır).
        BigDecimal nextValue = next.signum() == 0 ? BigDecimal.ZERO : nz(b.getMemoValue()).add(valueDelta).max(BigDecimal.ZERO);
        b.setMemoValue(nextValue);
        b.setUpdatedAt(LocalDateTime.now());
        consignmentBalanceRepository.save(b);
    }

    private DeliveryNote createConsignmentDeliveryNote(Long companyId, StockVoucher v) {
        Direction dir = "IN".equalsIgnoreCase(v.getDirection()) ? Direction.PURCHASE : Direction.SALES;
        NumeratorObjectType numType = dir == Direction.SALES
                ? NumeratorObjectType.SALES_DELIVERY_NOTE : NumeratorObjectType.PURCHASE_DELIVERY_NOTE;
        String formatKey = dir == Direction.SALES ? "SALES_DN_NUMBERING_FORMAT" : "PURCH_DN_NUMBERING_FORMAT";
        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(companyId);
        dn.setDirection(dir);
        dn.setDeliveryNoteNumber(documentNumberGenerator.generate(companyId, numType, formatKey,
                dir == Direction.SALES ? "IRS" : "GIRS", numType.name()));
        dn.setPartyType(v.getPartyType() == null ? PartyType.CUSTOMER : PartyType.valueOf(v.getPartyType()));
        dn.setPartyId(v.getPartyId());
        dn.setWarehouseId(v.getWarehouseId());
        dn.setDeliveryDate(v.getVoucherDate());
        dn.setIsConsignment(true);
        dn.setStatus(com.serp.domain.deliverynote.DeliveryNoteStatus.OPEN);
        dn.setState(com.serp.domain.deliverynote.DeliveryNoteState.TASLAK);
        dn.setEttn(UUID.randomUUID().toString());
        dn.setCreatedAt(LocalDateTime.now());
        for (StockVoucherItem it : v.getItems()) {
            DeliveryNoteItem dni = new DeliveryNoteItem();
            dni.setDeliveryNote(dn);
            dni.setProductId(it.getProductId());
            dni.setQuantity(it.getQuantity());
            dni.setUnitPrice(it.getUnitCost());
            dn.getItems().add(dni);
        }
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        // bkz. sınıf yorumu üstteki alan - StockVoucherService.createConsignmentDeliveryNote()
        // DeliveryNoteService.create()'i ÇAĞIRMAZ (bypass), bu yüzden aynı olay burada AYRICA yayınlanır.
        domainEventDispatcher.publish(DomainEvent.of(DomainEventType.DELIVERY_NOTE_CREATED, saved.getCompanyId(),
                java.util.Map.of("deliveryNoteId", saved.getId())));
        return saved;
    }

    private void validateHeader(StockVoucher v) {
        if (v.getVoucherType() == null) {
            throw new BusinessRuleViolationException("Fiş türü zorunludur.");
        }
        switch (v.getVoucherType()) {
            case SCRAP, COUNT_DIFF, OPENING -> {
                if (v.getWarehouseId() == null) {
                    throw new BusinessRuleViolationException("Depo seçilmelidir.");
                }
                if (v.getVoucherType() != StockVoucherType.SCRAP && (v.getDirection() == null || v.getDirection().isBlank())) {
                    throw new BusinessRuleViolationException("İşlem yönü (Giriş/Çıkış) seçilmelidir.");
                }
            }
            case TRANSFER -> {
                if (v.getSourceWarehouseId() == null || v.getTargetWarehouseId() == null) {
                    throw new BusinessRuleViolationException("Çıkış ve Hedef Depo seçilmelidir.");
                }
                if (v.getSourceWarehouseId().equals(v.getTargetWarehouseId())) {
                    throw new BusinessRuleViolationException("Çıkış Deposu ile Hedef Depo aynı olamaz.");
                }
            }
            case LOCATION_TRANSFER -> {
                if (v.getWarehouseId() == null) {
                    throw new BusinessRuleViolationException("Depo seçilmelidir.");
                }
            }
            case CONSIGNMENT -> {
                if (v.getPartyId() == null) {
                    throw new BusinessRuleViolationException("İlişkili cari seçilmelidir.");
                }
                if (v.getDirection() == null || v.getDirection().isBlank()) {
                    throw new BusinessRuleViolationException("İşlem yönü (Giriş/Çıkış) seçilmelidir.");
                }
                if (v.getWarehouseId() == null) {
                    throw new BusinessRuleViolationException("Depo seçilmelidir.");
                }
            }
            default -> { }
        }
    }

    private static boolean isOut(StockVoucher v) {
        return "OUT".equalsIgnoreCase(v.getDirection());
    }

    /** bkz. PROGRESS madde 239 FAZ 3 - "Stok Hesap Bağlantısı" (madde 235)'in {@code
     * ProductAccountRouter}'ını SCRAP/SURPLUS/OPENING fişlerinin 153 satırına bağlar. {@code
     * vatRatePercent} bilinçli olarak sabit {@link BigDecimal#ONE} verilir: bu fişlerin 153
     * hattı (COGS'un aksine) hiçbir zaman KDV oranına göre BÖLÜNMEDİ - ürün/kategori override'ı
     * yoksa {@code VatSubAccounts.suffix(1)="01"} formülü BUGÜNKÜ sabit "153.01" ile BİREBİR
     * aynı sonucu üretir (gerçek ürün KDV oranı - örn. %0 istisna - kullanılsaydı bazı
     * şirketlerde zaten var olan "153.00" hesabına sızıp regresyona yol açabilirdi). */
    private List<ProductAccountBreakdownLine> productAccountBreakdownOf(StockVoucher v) {
        Map<Long, Long> categoryByProductId = categoryByProductId(v);
        List<ProductAccountBreakdownLine> lines = new ArrayList<>();
        for (StockVoucherItem it : v.getItems()) {
            BigDecimal lineCost = it.getQuantity().multiply(it.getUnitCost()).setScale(2, RoundingMode.HALF_UP);
            lines.add(new ProductAccountBreakdownLine(
                    it.getProductId(), categoryByProductId.get(it.getProductId()), BigDecimal.ONE,
                    BigDecimal.ZERO, BigDecimal.ZERO, lineCost));
        }
        return lines;
    }

    private Map<Long, Long> categoryByProductId(StockVoucher v) {
        var productIds = v.getItems().stream().map(StockVoucherItem::getProductId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productRepository.findAllById(productIds).stream()
                .filter(p -> p.getCategoryId() != null)
                .collect(Collectors.toMap(Product::getId, Product::getCategoryId));
    }

    private static void requireDraft(StockVoucher v) {
        if (v.getStatus() != StockVoucherStatus.DRAFT) {
            throw new BusinessRuleViolationException("Bu işlem yalnızca TASLAK durumundaki fişte yapılabilir.");
        }
    }

    private PostingEventType approvalEvent(StockVoucher v) {
        return switch (v.getVoucherType()) {
            case SCRAP -> PostingEventType.STOCK_VOUCHER_SCRAP_APPROVED;
            case COUNT_DIFF -> isOut(v) ? PostingEventType.STOCK_COUNT_SHORTAGE_APPROVED
                    : PostingEventType.STOCK_COUNT_OVERAGE_APPROVED;
            case OPENING -> isOut(v) ? PostingEventType.STOCK_VOUCHER_SCRAP_APPROVED
                    : PostingEventType.STOCK_VOUCHER_OPENING_APPROVED;
            case TRANSFER, CONSIGNMENT, LOCATION_TRANSFER -> null;
        };
    }

    private PostingEventType cancellationEvent(StockVoucher v) {
        return switch (v.getVoucherType()) {
            case SCRAP -> PostingEventType.STOCK_VOUCHER_SCRAP_CANCELLED;
            case COUNT_DIFF -> isOut(v) ? PostingEventType.STOCK_COUNT_SHORTAGE_CANCELLED
                    : PostingEventType.STOCK_COUNT_OVERAGE_CANCELLED;
            case OPENING -> isOut(v) ? PostingEventType.STOCK_VOUCHER_SCRAP_CANCELLED
                    : PostingEventType.STOCK_VOUCHER_OPENING_CANCELLED;
            case TRANSFER, CONSIGNMENT, LOCATION_TRANSFER -> null;
        };
    }

    private static String voucherLabel(StockVoucher v) {
        String type = switch (v.getVoucherType()) {
            case SCRAP -> "Fire/Zayi/İmha";
            case COUNT_DIFF -> "Sayım Farkı";
            case TRANSFER -> "Depolar Arası Transfer";
            case LOCATION_TRANSFER -> "Depo İçi Lokasyon Transferi";
            case OPENING -> "Stok Açılış/Düzeltme";
            case CONSIGNMENT -> "Konsinye";
        };
        return type + " Fişi - " + v.getVoucherNo();
    }

    /**
     * bkz. PROGRESS madde 138 - tür bazlı temiz önek: {@code FIRE-2026-000001} / {@code DIT-2026-000001}.
     * Numaratör (NumeratorObjectType.STOCK_VOUCHER) tanımlı değilse {@link DocumentNumberGenerator}
     * fallback'i {@code {PREFIX}-{YYYY}-{000000}} üretir; {@code sequenceKey} tür başına ayrı
     * olduğundan her tür kendi atomik sayacına sahiptir.
     */
    private String nextVoucherNo(Long companyId, StockVoucherType type) {
        String prefix = switch (type) {
            case SCRAP -> "FIRE";
            case COUNT_DIFF -> "SYF";
            case TRANSFER -> "DAT";
            case LOCATION_TRANSFER -> "DIT";
            case OPENING -> "SAF";
            case CONSIGNMENT -> "KNS";
        };
        return documentNumberGenerator.generate(companyId, NumeratorObjectType.STOCK_VOUCHER,
                "STOCK_VOUCHER_NUMBERING_FORMAT", prefix, "STOCK_VOUCHER_" + prefix);
    }

    /** LOCATION_TRANSFER kalemi: kaynak/hedef lokasyon dolu, ikisi de fişin deposuna ait, farklı,
     * kaynak lokasyon bakiyesi yeterli. */
    private void requireLocations(StockVoucher v, StockVoucherItem it) {
        if (it.getSourceLocationId() == null || it.getTargetLocationId() == null) {
            throw new BusinessRuleViolationException("Her kalemde kaynak ve hedef lokasyon seçilmelidir.");
        }
        if (it.getSourceLocationId().equals(it.getTargetLocationId())) {
            throw new BusinessRuleViolationException("Kaynak ve hedef lokasyon aynı olamaz.");
        }
        var source = warehouseLocationRepository.findById(it.getSourceLocationId())
                .filter(l -> v.getCompanyId().equals(l.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Kaynak lokasyon bulunamadı."));
        var target = warehouseLocationRepository.findById(it.getTargetLocationId())
                .filter(l -> v.getCompanyId().equals(l.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Hedef lokasyon bulunamadı."));
        if (!v.getWarehouseId().equals(source.getWarehouseId()) || !v.getWarehouseId().equals(target.getWarehouseId())) {
            throw new BusinessRuleViolationException("Kaynak ve hedef lokasyon fişin deposuna ait olmalıdır.");
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal positive(BigDecimal a, BigDecimal b) {
        if (a != null && a.signum() > 0) {
            return a;
        }
        return b == null ? BigDecimal.ZERO : b;
    }
}
