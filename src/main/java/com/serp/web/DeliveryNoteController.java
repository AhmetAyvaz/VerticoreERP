package com.serp.web;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.Product;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PartyAddressRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DeliveryNoteService;
import com.serp.service.DeliveryNoteToInvoiceService;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.ConvertDeliveryNotesRequest;
import com.serp.web.dto.DeliveryNoteDto;
import com.serp.web.dto.DeliveryNoteItemDto;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.PurchaseInvoiceDto;
import com.serp.web.mapper.DeliveryNoteMapper;
import com.serp.web.mapper.InvoiceMapper;
import com.serp.web.mapper.PurchaseInvoiceMapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * bkz. serp-spec.md SS1.7/SS1.8 (Satis Acik Irsaliye) ve SS2.6/SS2.7
 * (Satin Alma Acik Irsaliye), SS15 madde 4a/4b ve GÖREV bölüm 3 (madde 48) -
 * eksik lojistik alanlar (Şoför), satır ürün bilgisi (ham `productId` yerine
 * Stok Kodu/Ürün Adı) ve Fatura cross-navigation linki.
 */
@RestController
@RequestMapping("/api/delivery-notes")
public class DeliveryNoteController {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final DeliveryNoteService deliveryNoteService;
    private final DeliveryNoteToInvoiceService deliveryNoteToInvoiceService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final DeliveryNoteMapper deliveryNoteMapper;
    private final InvoiceMapper invoiceMapper;
    private final PurchaseInvoiceMapper purchaseInvoiceMapper;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final PartyAddressRepository partyAddressRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final com.serp.service.SystemParameterService systemParameterService;
    private final com.serp.repository.SalesOrderRepository salesOrderRepository;
    private final com.serp.repository.SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository;
    private final com.serp.repository.PurchaseOrderRepository purchaseOrderRepository;
    private final com.serp.repository.PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository;
    /** bkz. PROGRESS madde 153 — liste ekranı "ETTN" / "GİB Belge No" sütunları için. */
    private final com.serp.service.edocument.EDocumentDetailService eDocumentDetailService;
    private final com.serp.service.OrderDeliveryNoteLinkService orderDeliveryNoteLinkService;
    private final com.serp.service.SourceDocLabelResolver sourceDocLabelResolver;
    private final com.serp.service.KitComponentService kitComponentService;

    public DeliveryNoteController(
            DeliveryNoteRepository deliveryNoteRepository,
            DeliveryNoteService deliveryNoteService,
            DeliveryNoteToInvoiceService deliveryNoteToInvoiceService,
            DocumentNumberGenerator documentNumberGenerator,
            DeliveryNoteMapper deliveryNoteMapper,
            InvoiceMapper invoiceMapper,
            PurchaseInvoiceMapper purchaseInvoiceMapper,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            ProductRepository productRepository,
            WarehouseRepository warehouseRepository,
            PartyAddressRepository partyAddressRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            com.serp.service.SystemParameterService systemParameterService,
            com.serp.repository.SalesOrderRepository salesOrderRepository,
            com.serp.repository.SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository,
            com.serp.repository.PurchaseOrderRepository purchaseOrderRepository,
            com.serp.repository.PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository,
            com.serp.service.edocument.EDocumentDetailService eDocumentDetailService,
            com.serp.service.OrderDeliveryNoteLinkService orderDeliveryNoteLinkService,
            com.serp.service.SourceDocLabelResolver sourceDocLabelResolver,
            com.serp.service.KitComponentService kitComponentService) {
        this.kitComponentService = kitComponentService;
        this.sourceDocLabelResolver = sourceDocLabelResolver;
        this.orderDeliveryNoteLinkService = orderDeliveryNoteLinkService;
        this.eDocumentDetailService = eDocumentDetailService;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.deliveryNoteService = deliveryNoteService;
        this.deliveryNoteToInvoiceService = deliveryNoteToInvoiceService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.deliveryNoteMapper = deliveryNoteMapper;
        this.invoiceMapper = invoiceMapper;
        this.purchaseInvoiceMapper = purchaseInvoiceMapper;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.productRepository = productRepository;
        this.warehouseRepository = warehouseRepository;
        this.partyAddressRepository = partyAddressRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.systemParameterService = systemParameterService;
        this.salesOrderRepository = salesOrderRepository;
        this.salesOrderDeliveryNoteRepository = salesOrderDeliveryNoteRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.purchaseOrderDeliveryNoteRepository = purchaseOrderDeliveryNoteRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<DeliveryNoteDto> list(@RequestParam(required = false) String direction) {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order".
        Long companyId = CurrentUser.get().companyId();
        List<DeliveryNote> deliveryNotes = deliveryNoteRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .filter(dn -> direction == null || dn.getDirection().name().equals(direction))
                .toList();
        // bkz. GÖREV bölüm 3 - N+1-onleyici: tum satirlardaki urun id'leri TEK sorguda cekilir.
        Map<Long, Product> productById = new HashMap<>();
        for (DeliveryNote dn : deliveryNotes) {
            for (DeliveryNoteItem item : dn.getItems()) {
                if (!productById.containsKey(item.getProductId())) {
                    productRepository.findById(item.getProductId()).ifPresent(p -> productById.put(p.getId(), p));
                }
            }
        }
        List<DeliveryNoteDto> dtos = deliveryNotes.stream()
                .map(dn -> enrich(deliveryNoteMapper.toDto(dn), dn, productById))
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        // bkz. PROGRESS madde 153 — "ETTN" / "GİB Belge No" sütunları (e-İrsaliye entegrasyonu
        // tamamlanınca otomatik dolar; şimdilik çoğu satırda boş).
        java.util.Map<Long, com.serp.domain.edocument.EDocumentIntegrationDetail> edocs =
                eDocumentDetailService.findAll(companyId, com.serp.domain.edocument.EDocumentType.DESPATCH_ADVICE,
                        dtos.stream().map(DeliveryNoteDto::getId).toList());
        for (DeliveryNoteDto dto : dtos) {
            com.serp.domain.edocument.EDocumentIntegrationDetail d = edocs.get(dto.getId());
            if (d == null) {
                continue;
            }
            if (d.getGibDocumentNumber() != null) {
                dto.setGibDocumentNumber(d.getGibDocumentNumber());
            }
            if ((dto.getEttn() == null || dto.getEttn().isBlank()) && d.getEttn() != null) {
                dto.setEttn(d.getEttn());
            }
        }
        return dtos;
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<DeliveryNoteDto> get(@PathVariable Long id) {
        return deliveryNoteRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .map(dn -> ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null)))
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 3 - salt-okunur goruntuleme alanlarini (Depo Adi, Sevkiyat Adresi, ham
     * urun id'si yerine Stok Kodu/Urun Adi/Birim, Baglı Fatura linki) doldurur.
     * `productById` verilirse (liste ekrani) onceden yuklu haritayi kullanir, null ise (tekil
     * kayit ekrani) kendi ici ihtiyaci kadar sorgular. */
    private DeliveryNoteDto enrich(DeliveryNoteDto dto, DeliveryNote entity, Map<Long, Product> productById) {
        if (entity.getWarehouseId() != null) {
            warehouseRepository.findById(entity.getWarehouseId()).ifPresent(w -> dto.setWarehouseName(w.getWarehouseName()));
        }
        if (entity.getShippingAddressId() != null) {
            partyAddressRepository.findById(entity.getShippingAddressId()).ifPresent(a -> dto.setShippingAddressText(a.getFullAddress()));
        }
        if (entity.getStatus() == DeliveryNoteStatus.INVOICED) {
            if (entity.getDirection() == Direction.SALES) {
                invoiceDeliveryNoteRepository.findByIdDeliveryNoteId(entity.getId()).stream()
                        .findFirst()
                        .ifPresent(link -> {
                            dto.setLinkedInvoiceId(link.getId().getInvoiceId());
                            invoiceRepository.findById(link.getId().getInvoiceId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).ifPresent(inv -> dto.setLinkedInvoiceNumber(inv.getInvoiceNumber()));
                        });
            } else {
                purchaseInvoiceDeliveryNoteRepository.findByIdDeliveryNoteId(entity.getId()).stream()
                        .findFirst()
                        .ifPresent(link -> {
                            dto.setLinkedInvoiceId(link.getId().getPurchaseInvoiceId());
                            purchaseInvoiceRepository
                                    .findById(link.getId().getPurchaseInvoiceId())
                                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                                    .ifPresent(inv -> dto.setLinkedInvoiceNumber(inv.getInvoiceNumber()));
                        });
            }
        }
        // bkz. PROGRESS madde 162 FAZ 3/4 - "Belge Çağır" ile çağrılan kalemlerin kaynak sipariş
        // numarasını (Bağlı Belgeler rozet barının etiketi) TOPLU (N+1 önleyici) çözer - artık
        // SalesInvoiceController/PurchaseInvoiceController ile PAYLAŞILAN tek servis.
        java.util.List<Long> srcItemIds = entity.getItems().stream()
                .map(DeliveryNoteItem::getSourceOrderItemId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        java.util.Map<Long, String> orderNumberByItemId = entity.getDirection() == Direction.SALES
                ? sourceDocLabelResolver.resolveSalesOrderLabels(srcItemIds)
                : sourceDocLabelResolver.resolvePurchaseOrderLabels(srcItemIds);
        for (int i = 0; i < entity.getItems().size(); i++) {
            DeliveryNoteItem itemEntity = entity.getItems().get(i);
            DeliveryNoteItemDto itemDto = dto.getItems().get(i);
            Product product = productById != null
                    ? productById.get(itemEntity.getProductId())
                    : productRepository.findById(itemEntity.getProductId()).orElse(null);
            if (product != null) {
                itemDto.setStockCode(product.getStockCode());
                itemDto.setProductName(product.getProductName());
                itemDto.setUnit(product.getUnit());
            }
            if (itemEntity.getSourceOrderItemId() != null) {
                itemDto.setSourceDocLabel(orderNumberByItemId.get(itemEntity.getSourceOrderItemId()));
            }
        }
        return dto;
    }

    @PostMapping
    public DeliveryNoteDto create(@RequestBody DeliveryNoteDto request) {
        Long companyId = CurrentUser.get().companyId();
        Direction direction = Direction.valueOf(request.getDirection());
        // bkz. AUDIT_REPORT.md v5 bulgu 2.1 - eskiden bu parametreler YALNIZCA menü
        // görünürlüğünü kontrol ediyordu, API'de HİÇ okunmuyordu.
        String enabledParamKey = direction == Direction.SALES ? "SALES_OPEN_DELIVERY_NOTE_ENABLED" : "PURCH_OPEN_DELIVERY_NOTE_ENABLED";
        if (!systemParameterService.getBoolean(companyId, enabledParamKey, true)) {
            throw new BusinessRuleViolationException("İrsaliye modülü bu şirket için kapalı.");
        }
        // bkz. serp-spec.md SS0.1/SS1/SS4/SS13 - yalnizca SALES yonu (sales.delivery_notes.form) icin
        // alan kurallari tanimli; PURCHASE yonunde (purchases.delivery_notes.form) henuz hic satir
        // yok, bu yuzden validasyon bir no-op olur (davranis degismez).
        String screenKey = direction == Direction.SALES ? "sales.delivery_notes.form" : "purchases.delivery_notes.form";
        fieldDefinitionValidationService.validateCreate(
                companyId,
                screenKey,
                Map.of(
                        "party_id", request.getPartyId() == null ? "" : request.getPartyId(),
                        "warehouse_id", request.getWarehouseId() == null ? "" : request.getWarehouseId(),
                        "delivery_date", request.getDeliveryDate() == null ? "" : request.getDeliveryDate(),
                        "actual_ship_date", request.getActualShipDate() == null ? "" : request.getActualShipDate(),
                        "vehicle_plate", request.getVehiclePlate() == null ? "" : request.getVehiclePlate(),
                        "carrier_tax_number", request.getCarrierTaxNumber() == null ? "" : request.getCarrierTaxNumber()));

        DeliveryNote deliveryNote = new DeliveryNote();
        deliveryNote.setCompanyId(companyId);
        deliveryNote.setDirection(direction);
        // bkz. PROGRESS madde 115 - Numaratör Yönetimi (yön'e göre SALES/PURCHASE_DELIVERY_NOTE) tek kaynak.
        NumeratorObjectType numeratorType =
                direction == Direction.SALES ? NumeratorObjectType.SALES_DELIVERY_NOTE : NumeratorObjectType.PURCHASE_DELIVERY_NOTE;
        String fallbackFormatKey = direction == Direction.SALES ? "SALES_DN_NUMBERING_FORMAT" : "PURCH_DN_NUMBERING_FORMAT";
        deliveryNote.setDeliveryNoteNumber(
                request.getDeliveryNoteNumber() != null
                        ? request.getDeliveryNoteNumber()
                        : documentNumberGenerator.generate(
                                companyId, numeratorType, fallbackFormatKey,
                                direction == Direction.SALES ? "IRS" : "GIRS", numeratorType.name()));
        deliveryNote.setSource(request.getSource() == null ? DocumentSource.STANDARD : DocumentSource.valueOf(request.getSource()));
        applyRequestToDeliveryNote(deliveryNote, request, companyId, screenKey);

        DeliveryNote saved = deliveryNoteService.create(deliveryNote);
        // bkz. PROGRESS madde 124 bölüm 1 - İrsaliye formundaki çoklu-sipariş dropdown'ından seçilen
        // siparişler için sales_order_delivery_notes join satırları (belge zinciri). Yalnızca SALES;
        // kalemler zaten istemcide aktarılmıştır, burada yalnızca ilişki kurulur.
        if (direction == Direction.SALES && request.getSourceOrderIds() != null) {
            for (Long orderId : request.getSourceOrderIds().stream().distinct().toList()) {
                com.serp.domain.order.SalesOrder order = salesOrderRepository
                        .findById(orderId)
                        .filter(o -> companyId.equals(o.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Sipariş bulunamadı: id=" + orderId));
                var linkId = new com.serp.domain.order.SalesOrderDeliveryNoteId(order.getId(), saved.getId());
                if (!salesOrderDeliveryNoteRepository.existsById(linkId)) {
                    salesOrderDeliveryNoteRepository.save(
                            new com.serp.domain.order.SalesOrderDeliveryNote(order.getId(), saved.getId()));
                }
            }
        }
        // bkz. PROGRESS madde 161 FAZ 2 - satın alma tarafı "Belge Çağır" paritesi: yukarıdaki
        // SALES bloğuyla SİMETRİK, purchase_order_delivery_notes join satırları kurulur.
        if (direction == Direction.PURCHASE && request.getSourceOrderIds() != null) {
            for (Long orderId : request.getSourceOrderIds().stream().distinct().toList()) {
                com.serp.domain.order.PurchaseOrder order = purchaseOrderRepository
                        .findById(orderId)
                        .filter(o -> companyId.equals(o.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Sipariş bulunamadı: id=" + orderId));
                var linkId = new com.serp.domain.order.PurchaseOrderDeliveryNoteId(order.getId(), saved.getId());
                if (!purchaseOrderDeliveryNoteRepository.existsById(linkId)) {
                    purchaseOrderDeliveryNoteRepository.save(
                            new com.serp.domain.order.PurchaseOrderDeliveryNote(order.getId(), saved.getId()));
                }
            }
        }
        return enrich(deliveryNoteMapper.toDto(saved), saved, null);
    }

    /** bkz. PROGRESS.md madde 39 - Irsaliye Listesi "Duzenle" aksiyonu: yalnizca OPEN icin. */
    @PutMapping("/{id}")
    public DeliveryNoteDto update(@PathVariable Long id, @RequestBody DeliveryNoteDto request) {
        Long companyId = CurrentUser.get().companyId();
        DeliveryNote existing = deliveryNoteRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(dn -> companyId.equals(dn.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadı: id=" + id));
        String screenKey = existing.getDirection() == Direction.SALES ? "sales.delivery_notes.form" : "purchases.delivery_notes.form";

        DeliveryNote patch = new DeliveryNote();
        applyRequestToDeliveryNote(patch, request, companyId, screenKey);

        DeliveryNote saved = deliveryNoteService.update(id, patch);
        // bkz. PROGRESS madde 162 FAZ 2 - create()'te zaten kurulan sipariş bağlantısı artık
        // update()'te de senkronize edilir: kullanıcı formdan bir siparişin kalemlerini
        // kaldırırsa join satırı silinir (bkz. OrderDeliveryNoteLinkService).
        orderDeliveryNoteLinkService.sync(saved);
        return enrich(deliveryNoteMapper.toDto(saved), saved, null);
    }

    private void applyRequestToDeliveryNote(DeliveryNote deliveryNote, DeliveryNoteDto request, Long companyId, String screenKey) {
        fieldDefinitionValidationService.validateCreate(
                companyId,
                screenKey,
                Map.of(
                        "party_id", request.getPartyId() == null ? "" : request.getPartyId(),
                        "warehouse_id", request.getWarehouseId() == null ? "" : request.getWarehouseId(),
                        "delivery_date", request.getDeliveryDate() == null ? "" : request.getDeliveryDate(),
                        "actual_ship_date", request.getActualShipDate() == null ? "" : request.getActualShipDate(),
                        "vehicle_plate", request.getVehiclePlate() == null ? "" : request.getVehiclePlate(),
                        "carrier_tax_number", request.getCarrierTaxNumber() == null ? "" : request.getCarrierTaxNumber()));

        deliveryNote.setPartyType(PartyType.valueOf(request.getPartyType()));
        deliveryNote.setPartyId(request.getPartyId());
        deliveryNote.setWarehouseId(request.getWarehouseId());
        deliveryNote.setDeliveryDate(request.getDeliveryDate());
        deliveryNote.setShippingAddressId(request.getShippingAddressId());
        deliveryNote.setActualShipDate(request.getActualShipDate());
        deliveryNote.setVehiclePlate(request.getVehiclePlate());
        deliveryNote.setCarrierTaxNumber(request.getCarrierTaxNumber());
        deliveryNote.setDriverName(request.getDriverName());
        // bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
        // Architecture" master prompt bölüm 6.C - "Şoför Seç" oto-doldurma akışının ürettiği alanlar.
        deliveryNote.setCarrierTitle(request.getCarrierTitle());
        deliveryNote.setDriverId(request.getDriverId());
        // bkz. PROGRESS madde 135 ([TC-SEVK-001] / [TC-SAT-010]) - e-İrsaliye eksik alanları + konsinye.
        deliveryNote.setDriver2Name(req(request.getDriver2Name()));
        deliveryNote.setDriver2Tckn(req(request.getDriver2Tckn()));
        deliveryNote.setTrailerPlate(req(request.getTrailerPlate()));
        deliveryNote.setPackageCount(request.getPackageCount());
        deliveryNote.setPackageType(req(request.getPackageType()));
        deliveryNote.setTransportMode(req(request.getTransportMode()));
        deliveryNote.setDepartureTime(request.getDepartureTime());
        deliveryNote.setReceiverName(req(request.getReceiverName()));
        deliveryNote.setReceiverTckn(req(request.getReceiverTckn()));
        deliveryNote.setIsConsignment(Boolean.TRUE.equals(request.getIsConsignment()));

        for (DeliveryNoteItemDto itemDto : request.getItems()) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    screenKey,
                    Map.of(
                            "product_id", itemDto.getProductId() == null ? "" : itemDto.getProductId(),
                            "quantity", itemDto.getQuantity() == null ? "" : itemDto.getQuantity(),
                            "unit_price", itemDto.getUnitPrice() == null ? "" : itemDto.getUnitPrice()));
            DeliveryNoteItem item = new DeliveryNoteItem();
            item.setProductId(itemDto.getProductId());
            item.setQuantity(itemDto.getQuantity());
            item.setUnitPrice(itemDto.getUnitPrice());
            item.setNotes(itemDto.getNotes());
            item.setUnitMultiplier(itemDto.getUnitMultiplier() == null ? java.math.BigDecimal.ONE : itemDto.getUnitMultiplier());
            item.setUnitCode(itemDto.getUnitCode() == null || itemDto.getUnitCode().isBlank() ? null : itemDto.getUnitCode().trim());
            item.setCatchWeight(itemDto.getCatchWeight());
            item.setLotNo(itemDto.getLotNo() == null || itemDto.getLotNo().isBlank() ? null : itemDto.getLotNo().trim());
            item.setSerialNo(itemDto.getSerialNo() == null || itemDto.getSerialNo().isBlank() ? null : itemDto.getSerialNo().trim());
            item.setExpiryDate(itemDto.getExpiryDate());
            // bkz. PROGRESS madde 184 - kit/BOM bileşen seçimi + kit-dışı çoklu-seri.
            item.setComponentSerialSelectionsJson(kitComponentService.serializeSelections(itemDto.getComponentSerialSelections()));
            item.setSerialNumbers(itemDto.getSerialNumbers() == null || itemDto.getSerialNumbers().isEmpty()
                    ? null : String.join(",", itemDto.getSerialNumbers()));
            item.setIsSecondaryUnit(Boolean.TRUE.equals(itemDto.getIsSecondaryUnit()));
            // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - iskonto/KDV/fiyat kaynağı korunur
            // (İrsaliye UI'da tutar gizli olsa da veri kaydedilir → İrsaliye→Fatura'da kayıp YOK).
            item.setDiscount1(itemDto.getDiscount1() == null ? java.math.BigDecimal.ZERO : itemDto.getDiscount1());
            item.setDiscount2(itemDto.getDiscount2() == null ? java.math.BigDecimal.ZERO : itemDto.getDiscount2());
            item.setDiscount3(itemDto.getDiscount3() == null ? java.math.BigDecimal.ZERO : itemDto.getDiscount3());
            item.setVatRate(itemDto.getVatRate());
            item.setPriceSource(itemDto.getPriceSource());
            // bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" istemci-taraflı içe aktarma: kaynak
            // sipariş kalemi referansı payload'dan; sevk takibi onay anında OrderFulfillmentService.
            item.setSourceOrderItemId(itemDto.getSourceOrderItemId());
            if (itemDto.getLineNote() != null && !itemDto.getLineNote().isBlank() && item.getNotes() == null) {
                item.setNotes(itemDto.getLineNote().trim());
            }
            item.setDeliveryNote(deliveryNote);
            deliveryNote.getItems().add(item);
        }
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<DeliveryNoteDto> cancel(@PathVariable Long id) {
        DeliveryNote cancelled = deliveryNoteService.cancel(id);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(cancelled), cancelled, null));
    }

    // =====================================================================================
    // bkz. "e-İRSALİYE KESİN STATE MACHINE VE DURUM BAZLI İŞ AKIŞI REFACTORING" master prompt -
    // TEK ve MERKEZİ 7 durumlu e-İrsaliye state machine'i (bkz. DeliveryNoteState.java).
    // =====================================================================================

    /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - "TASLAK: [Kaydet]": stoğa
     * DOKUNMAZ, yalnızca TASLAK -&gt; KAYDEDILDI (onay bekliyor). */
    @PostMapping("/{id}/submit-for-approval")
    public ResponseEntity<DeliveryNoteDto> submitForApproval(@PathVariable Long id) {
        validateHeaderForApproval(id);
        DeliveryNote dn = deliveryNoteService.submitForApproval(id);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - "KAYDEDILDI: [Onayla]": KAYDEDILDI
     * -&gt; ONAYLANDI, stok BURADA uygulanır (Invoice'un mevcut /approve uç noktasıyla
     * SİMETRİK). */
    @PostMapping("/{id}/approve")
    public ResponseEntity<DeliveryNoteDto> approve(@PathVariable Long id) {
        // bkz. test.md WARNING-9 - "Fiili Sevk Tarihi/Saati" onaya basıldığında hâlâ boşsa, fiili
        // sevkin ONAY ANI olduğu varsayımıyla "şimdi" ile doldurulur (kullanıcıyı forma geri
        // göndermek yerine); kullanıcı önceden girmişse dokunulmaz. Sipariş→irsaliye otomatik
        // dönüşümünde bu alan boş geldiğinden zincir onayı da böylece kırılmaz.
        Long companyId = CurrentUser.get().companyId();
        deliveryNoteRepository.findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(dn -> companyId.equals(dn.getCompanyId()))
                .filter(dn -> dn.getStatus() == DeliveryNoteStatus.OPEN && dn.getActualShipDate() == null)
                .ifPresent(dn -> {
                    dn.setActualShipDate(java.time.LocalDateTime.now());
                    deliveryNoteRepository.save(dn);
                });
        validateHeaderForApproval(id);
        DeliveryNote dn = deliveryNoteService.approve(id);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    /** bkz. PROGRESS madde 124 bölüm 2 - Taslak/Hazırlanıyor (OPEN) DIŞINA çıkan HER irsaliye
     * (manuel veya siparişten dönüşüm) aynı {@code field_definitions} zorunlu-alan kontrolünden
     * geçer; `create()`'teki AYNI anahtar seti, kaynak kaydedilmiş {@link DeliveryNote} entity'sidir. */
    private void validateHeaderForApproval(Long id) {
        Long companyId = CurrentUser.get().companyId();
        deliveryNoteRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(dn -> companyId.equals(dn.getCompanyId()))
                .filter(dn -> dn.getStatus() == DeliveryNoteStatus.OPEN)
                .ifPresent(dn -> {
                    String screenKey = dn.getDirection() == Direction.SALES
                            ? "sales.delivery_notes.form"
                            : "purchases.delivery_notes.form";
                    Map<String, Object> values = new java.util.HashMap<>();
                    values.put("party_id", dn.getPartyId() == null ? "" : dn.getPartyId());
                    values.put("warehouse_id", dn.getWarehouseId() == null ? "" : dn.getWarehouseId());
                    values.put("delivery_date", dn.getDeliveryDate() == null ? "" : dn.getDeliveryDate());
                    values.put("actual_ship_date", dn.getActualShipDate() == null ? "" : dn.getActualShipDate());
                    values.put("vehicle_plate", dn.getVehiclePlate() == null ? "" : dn.getVehiclePlate());
                    values.put("carrier_tax_number", dn.getCarrierTaxNumber() == null ? "" : dn.getCarrierTaxNumber());
                    fieldDefinitionValidationService.validateCreate(companyId, screenKey, values);
                });
    }

    @PostMapping("/{id}/reject-approval")
    public ResponseEntity<DeliveryNoteDto> rejectApproval(@PathVariable Long id, @RequestBody Map<String, String> body) {
        String reason = body == null ? null : body.get("reason");
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("Red gerekçesi zorunludur");
        }
        DeliveryNote dn = deliveryNoteService.rejectApprovalInternal(id, reason);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    @PostMapping("/{id}/send-to-gib")
    public ResponseEntity<DeliveryNoteDto> sendToGib(@PathVariable Long id) {
        DeliveryNote dn = deliveryNoteService.sendToGib(id);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    public record ReceiptItemAnswer(Long itemId, java.math.BigDecimal acceptedQuantity) {}

    public record ReceiptResponseRequest(String decision, java.util.List<ReceiptItemAnswer> items) {}

    /** Giden irsaliyede kısmi kabul sonrası alıcının bildirdiği gerçek kabul miktarları. */
    @PostMapping("/{id}/buyer-quantities")
    public ResponseEntity<DeliveryNoteDto> buyerQuantities(@PathVariable Long id, @RequestBody ReceiptResponseRequest body) {
        java.util.Map<Long, java.math.BigDecimal> accepted = new java.util.HashMap<>();
        if (body.items() != null) {
            body.items().forEach(i -> accepted.put(i.itemId(), i.acceptedQuantity()));
        }
        DeliveryNote dn = deliveryNoteService.recordBuyerQuantities(id, accepted, body.decision());
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    /** Gelen (alış) irsaliyede alıcı yanıtı: ACCEPT / PARTIAL (kalem bazında kabul miktarı) / REJECT. */
    @PostMapping("/{id}/receipt-response")
    public ResponseEntity<DeliveryNoteDto> receiptResponse(@PathVariable Long id, @RequestBody ReceiptResponseRequest body) {
        java.util.Map<Long, java.math.BigDecimal> accepted = new java.util.HashMap<>();
        if (body.items() != null) {
            body.items().forEach(i -> accepted.put(i.itemId(), i.acceptedQuantity()));
        }
        DeliveryNote dn = deliveryNoteService.respondToReceipt(id, body.decision(), accepted);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    /** bkz. DeliveryNoteService#sorgula javadoc'u - entegratörden belgenin GERÇEK son durumunu
     * çeker (GET .../status), GIB_ONAYLANDI/KISMI_ONAYLANDI/GIB_REDDEDILDI'ye günceller. */
    @PostMapping("/{id}/sorgula")
    public ResponseEntity<DeliveryNoteDto> sorgula(@PathVariable Long id) {
        DeliveryNote dn = deliveryNoteService.sorgula(id);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    /** bkz. GÖREV bölüm 3 "REDDEDILDI (Yeni İrsaliye Oluştur)" - eski belgeyi DEĞİŞTİRMEDEN
     * kopyalar, {@code originalDeliveryNoteId} ilişkisiyle YENİ bir TASLAK irsaliye üretir. */
    @PostMapping("/{id}/copy-as-new-draft")
    public ResponseEntity<DeliveryNoteDto> copyAsNewDraft(@PathVariable Long id) {
        DeliveryNote dn = deliveryNoteService.copyAsNewDraft(id);
        return ResponseEntity.ok(enrich(deliveryNoteMapper.toDto(dn), dn, null));
    }

    @PostMapping("/convert-to-sales-invoice")
    public InvoiceDto convertToSalesInvoice(@RequestBody ConvertDeliveryNotesRequest request) {
        return invoiceMapper.toDto(
                deliveryNoteToInvoiceService.convertToSalesInvoice(request.getDeliveryNoteIds(), request.getInvoiceDate()));
    }

    @PostMapping("/convert-to-purchase-invoice")
    public PurchaseInvoiceDto convertToPurchaseInvoice(@RequestBody ConvertDeliveryNotesRequest request) {
        return purchaseInvoiceMapper.toDto(
                deliveryNoteToInvoiceService.convertToPurchaseInvoice(request.getDeliveryNoteIds(), request.getInvoiceDate()));
    }

    /** bkz. GÖREV bölüm 5.B (madde 48) - "Hazirlaniyor/Taslak (OPEN) -> duzenlenebilir/silinebilir"
     * kurali; hard delete degil, is_deleted (SalesInvoiceController.delete() ile ayni desen). */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        DeliveryNote deliveryNote = deliveryNoteRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(dn -> companyId.equals(dn.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Irsaliye bulunamadı: id=" + id));
        if (deliveryNote.getStatus() != DeliveryNoteStatus.OPEN) {
            throw new BusinessRuleViolationException(
                    "Sadece Taslak/Hazirlaniyor (OPEN) durumundaki irsaliyeler silinebilir: id=" + id);
        }
        // bkz. "e-İRSALİYE KESİN STATE MACHINE..." master prompt Action Matrix - "Sil" YALNIZCA
        // TASLAK satırında listelenir; diğer durumlarda (özellikle stoğu ZATEN uygulanmış
        // GONDERIME_HAZIR ve sonrası - bkz. DeliveryNoteService#approveInternal) kaydı sessizce
        // silmek stoğu geri almadan orijinal hareketi "yok" sayardı - bunun yerine kullanıcı
        // "İptal Et" kullanmalıdır (o, stoğu doğru şekilde ters kayıtla geri alır).
        if (deliveryNote.getState() != com.serp.domain.deliverynote.DeliveryNoteState.TASLAK) {
            throw new BusinessRuleViolationException(
                    "Sadece Taslak durumundaki irsaliyeler silinebilir; diğer durumlar için İptal Et kullanılmalıdır: id=" + id);
        }
        deliveryNote.setIsDeleted(true);
        deliveryNoteRepository.save(deliveryNote);
        return ResponseEntity.noContent().build();
    }

    private static String req(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
