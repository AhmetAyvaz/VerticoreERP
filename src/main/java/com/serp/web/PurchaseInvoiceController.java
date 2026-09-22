package com.serp.web;

import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.security.CurrentUser;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.PricingCalculator;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.PurchaseInvoiceService;
import com.serp.web.dto.PurchaseInvoiceDto;
import com.serp.web.dto.PurchaseInvoiceItemDto;
import com.serp.web.mapper.PurchaseInvoiceMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS2.3 (Satin Alma Faturasi Giris), SS0.1/SS1/SS4/SS13. */
@RestController
@RequestMapping("/api/purchases/invoices")
public class PurchaseInvoiceController {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    private static final String SCREEN_KEY = "purchases.invoices.form";

    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceService purchaseInvoiceService;
    private final PurchaseInvoiceMapper purchaseInvoiceMapper;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final com.serp.repository.SupplierRepository supplierRepository;
    private final com.serp.repository.PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final com.serp.repository.DeliveryNoteRepository deliveryNoteRepository;
    private final com.serp.repository.ProductRepository productRepository;
    private final com.serp.repository.CreditNoteRepository creditNoteRepository;
    private final com.serp.service.OrderReferenceValidator orderReferenceValidator;
    private final com.serp.service.pricing.DocumentPricingService documentPricingService;
    private final com.serp.service.IdempotencyService idempotencyService;
    private final com.serp.repository.WithholdingTaxCodeRepository withholdingTaxCodeRepository;
    private final com.serp.service.SystemParameterService systemParameterService;
    private final com.serp.service.OrderInvoiceLinkService orderInvoiceLinkService;
    private final com.serp.service.DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService;
    private final com.serp.service.SourceDocLabelResolver sourceDocLabelResolver;
    private final com.serp.service.ExchangeRateService exchangeRateService;

    public PurchaseInvoiceController(
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceService purchaseInvoiceService,
            PurchaseInvoiceMapper purchaseInvoiceMapper,
            DocumentNumberGenerator documentNumberGenerator,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            com.serp.repository.SupplierRepository supplierRepository,
            com.serp.repository.PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            com.serp.repository.DeliveryNoteRepository deliveryNoteRepository,
            com.serp.repository.ProductRepository productRepository,
            com.serp.repository.CreditNoteRepository creditNoteRepository,
            com.serp.service.OrderReferenceValidator orderReferenceValidator,
            com.serp.service.pricing.DocumentPricingService documentPricingService,
            com.serp.service.IdempotencyService idempotencyService,
            com.serp.repository.WithholdingTaxCodeRepository withholdingTaxCodeRepository,
            com.serp.service.SystemParameterService systemParameterService,
            com.serp.service.OrderInvoiceLinkService orderInvoiceLinkService,
            com.serp.service.DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService,
            com.serp.service.SourceDocLabelResolver sourceDocLabelResolver,
            com.serp.service.ExchangeRateService exchangeRateService) {
        this.orderInvoiceLinkService = orderInvoiceLinkService;
        this.deliveryNoteInvoiceLinkService = deliveryNoteInvoiceLinkService;
        this.sourceDocLabelResolver = sourceDocLabelResolver;
        this.exchangeRateService = exchangeRateService;
        this.withholdingTaxCodeRepository = withholdingTaxCodeRepository;
        this.systemParameterService = systemParameterService;
        this.idempotencyService = idempotencyService;
        this.documentPricingService = documentPricingService;
        this.orderReferenceValidator = orderReferenceValidator;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceService = purchaseInvoiceService;
        this.purchaseInvoiceMapper = purchaseInvoiceMapper;
        this.documentNumberGenerator = documentNumberGenerator;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.supplierRepository = supplierRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.productRepository = productRepository;
        this.creditNoteRepository = creditNoteRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<PurchaseInvoiceDto> list() {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order".
        Long companyId = CurrentUser.get().companyId();
        return purchaseInvoiceRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .map(i -> enrich(purchaseInvoiceMapper.toDto(i)))
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<PurchaseInvoiceDto> get(@PathVariable Long id) {
        return purchaseInvoiceRepository
                .findById(id)
                .map(i -> ResponseEntity.ok(enrich(purchaseInvoiceMapper.toDto(i))))
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 4 (madde 48) - SalesInvoiceController.enrich() ile SİMETRİK. */
    private PurchaseInvoiceDto enrich(PurchaseInvoiceDto dto) {
        if (dto.getSupplierId() != null) {
            supplierRepository.findById(dto.getSupplierId()).ifPresent(s -> {
                dto.setSupplierTaxNumber(s.getTaxNumber());
                dto.setSupplierTaxOffice(s.getTaxOffice());
            });
        }
        // bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture"
        // master prompt bölüm 4.1/4.3 - SalesInvoiceController.enrich() ile SİMETRİK düzeltme
        // (eskiden yalnızca `findFirst()` ile TEK irsaliye çözülüyordu).
        java.util.List<com.serp.domain.deliverynote.PurchaseInvoiceDeliveryNote> deliveryLinks =
                purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(dto.getId());
        java.util.List<Long> linkedIds = deliveryLinks.stream().map(l -> l.getId().getDeliveryNoteId()).toList();
        dto.setLinkedDeliveryNoteIds(linkedIds);
        java.util.Map<Long, com.serp.domain.deliverynote.DeliveryNote> deliveryNotesById = new java.util.HashMap<>();
        for (com.serp.domain.deliverynote.DeliveryNote dn : deliveryNoteRepository.findAllById(linkedIds)) {
            deliveryNotesById.put(dn.getId(), dn);
        }
        dto.setLinkedDeliveryNoteNumbers(
                linkedIds.stream().map(id -> deliveryNotesById.containsKey(id) ? deliveryNotesById.get(id).getDeliveryNoteNumber() : null).toList());
        if (!linkedIds.isEmpty()) {
            Long firstId = linkedIds.get(0);
            dto.setLinkedDeliveryNoteId(firstId);
            if (deliveryNotesById.containsKey(firstId)) {
                dto.setLinkedDeliveryNoteNumber(deliveryNotesById.get(firstId).getDeliveryNoteNumber());
            }
        }
        // bkz. PROGRESS madde 162 FAZ 4 - SalesInvoiceController.enrich() ile SİMETRİK.
        java.util.Map<Long, String> orderLabelByItemId = sourceDocLabelResolver.resolvePurchaseOrderLabels(
                dto.getItems().stream().map(PurchaseInvoiceItemDto::getSourceOrderItemId).filter(java.util.Objects::nonNull).distinct().toList());
        java.util.Map<Long, String> dnLabelByItemId = sourceDocLabelResolver.resolveDeliveryNoteLabels(
                dto.getItems().stream().map(PurchaseInvoiceItemDto::getSourceDeliveryNoteItemId).filter(java.util.Objects::nonNull).distinct().toList());
        for (PurchaseInvoiceItemDto item : dto.getItems()) {
            if (item.getProductId() != null) {
                productRepository.findById(item.getProductId()).ifPresent(p -> {
                    item.setStockCode(p.getStockCode());
                    item.setProductName(p.getProductName());
                    item.setUnit(p.getUnit());
                });
            }
            if (item.getSourceDespatchId() != null && deliveryNotesById.containsKey(item.getSourceDespatchId())) {
                item.setSourceDespatchNumber(deliveryNotesById.get(item.getSourceDespatchId()).getDeliveryNoteNumber());
            }
            if (item.getSourceDespatchId() != null) {
                item.setSourceDocLabel(item.getSourceDespatchNumber());
            } else if (item.getSourceOrderItemId() != null) {
                item.setSourceDocLabel(orderLabelByItemId.get(item.getSourceOrderItemId()));
            } else if (item.getSourceDeliveryNoteItemId() != null) {
                item.setSourceDocLabel(dnLabelByItemId.get(item.getSourceDeliveryNoteItemId()));
            }
        }
        // bkz. "İADE FATURALARI STOK HAREKETLERİ..." master prompt bölüm 1 "Statü Güncellemesi" -
        // SalesInvoiceController.enrich() ile SİMETRİK.
        if (dto.getId() != null) {
            Long companyId = CurrentUser.get().companyId();
            java.util.List<com.serp.domain.returns.CreditNote> approvedReturns = creditNoteRepository
                    .findByCompanyIdAndOriginalInvoiceIdAndIsDeletedFalse(companyId, dto.getId())
                    .stream()
                    .filter(cn -> cn.getStatus() == com.serp.domain.common.DocumentStatus.APPROVED)
                    .toList();
            java.math.BigDecimal totalOriginal = dto.getItems().stream()
                    .map(PurchaseInvoiceItemDto::getQuantity)
                    .filter(java.util.Objects::nonNull)
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            java.math.BigDecimal totalReturned = approvedReturns.stream()
                    .flatMap(cn -> cn.getItems().stream())
                    .map(com.serp.domain.returns.CreditNoteItem::getQuantity)
                    .filter(java.util.Objects::nonNull)
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            dto.setReturnStatus(
                    totalReturned.compareTo(java.math.BigDecimal.ZERO) <= 0
                            ? "NONE"
                            : totalReturned.compareTo(totalOriginal) >= 0 ? "FULL" : "PARTIAL");
        }
        return dto;
    }

    @PostMapping
    @Transactional
    public PurchaseInvoiceDto create(
            @RequestBody PurchaseInvoiceDto request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestParam(name = "force", required = false, defaultValue = "false") boolean force) {
        Long companyId = CurrentUser.get().companyId();
        // bkz. PROGRESS madde 131 (test.md GAP-15)
        var idemHit = idempotencyService.lookup(companyId, "PURCHASE_INVOICE_CREATE", idempotencyKey);
        if (idemHit.isPresent()) {
            return enrich(purchaseInvoiceMapper.toDto(purchaseInvoiceRepository.findById(idemHit.get())
                    .orElseThrow(() -> new IllegalStateException("Idempotent fatura bulunamadi: id=" + idemHit.get()))));
        }
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(companyId);
        invoice.setInvoiceNumber(
                request.getInvoiceNumber() != null
                        ? request.getInvoiceNumber()
                        // bkz. PROGRESS madde 115 - Numaratör Yönetimi (PURCHASE_INVOICE) tek kaynak.
                        : documentNumberGenerator.generate(
                                companyId, NumeratorObjectType.PURCHASE_INVOICE, null, "ALS", "PURCHASE_INVOICE"));
        purchaseInvoiceService.validateDuplicateDocumentNumber(companyId, request.getSupplierId(), invoice.getInvoiceNumber(), force);
        invoice.setCreatedAt(LocalDateTime.now());
        PurchaseInvoice saved = purchaseInvoiceRepository.save(applyRequestToInvoice(invoice, request, companyId));
        // bkz. PROGRESS madde 162 FAZ 2 - eski linkSourceDeliveryNotes/linkSourceOrders (yalnızca
        // create()'te çalışan, istemciden gelen id listesine güvenen) kaldırıldı; artık item
        // FK'lerinden türeten AYNI sync() hem create() hem update()'te çağrılıyor (bkz.
        // OrderInvoiceLinkService/DeliveryNoteInvoiceLinkService - Satın Alma'nın kısmi
        // faturalama asimetrisi - fullyConsumed olmadan İrsaliye OPEN kalır - AYNEN korunur).
        deliveryNoteInvoiceLinkService.sync(saved);
        orderInvoiceLinkService.sync(saved);
        idempotencyService.store(companyId, "PURCHASE_INVOICE_CREATE", idempotencyKey, saved.getId());
        return enrich(purchaseInvoiceMapper.toDto(saved));
    }

    /** bkz. PROGRESS.md madde 39 - "Duzenle": yalnizca DRAFT fatura icin.
     * bkz. bulunan gercek hata (SalesInvoiceController.update() ile ayni) - @Transactional
     * olmadan invoice.getItems().clear() lazy koleksiyon uzerinde "no Session" hatasi veriyordu. */
    @PutMapping("/{id}")
    @Transactional
    public PurchaseInvoiceDto update(@PathVariable Long id, @RequestBody PurchaseInvoiceDto request) {
        Long companyId = CurrentUser.get().companyId();
        PurchaseInvoice invoice = purchaseInvoiceRepository
                .findById(id)
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadi: id=" + id));
        if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura duzenlenebilir: id=" + id);
        }
        // bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme": mühürlenmiş bir fatura
        // (kalemleri artık GİB verisiyle birebir) hiçbir şekilde düzenlenemez - savunma-derinliği,
        // frontend'in devre dışı bıraktığı alanlara güvenilmez (bkz. InboundEDocumentService#seal).
        if (invoice.getSealedFromInboundDocumentId() != null) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Mühürlenmiş bir fatura düzenlenemez (gelen e-Belge #" + invoice.getSealedFromInboundDocumentId() + "): id=" + id);
        }
        invoice.getItems().clear();
        PurchaseInvoice saved = purchaseInvoiceRepository.save(applyRequestToInvoice(invoice, request, companyId));
        // bkz. PROGRESS madde 162 FAZ 2 - eskiden update() hiçbir bağlantı senkronizasyonu
        // yapmıyordu; artık kullanıcı taslağı düzenleyip bir kaynağın kalemlerini kaldırırsa
        // bağlantı da (ve İrsaliye ise OPEN'a dönüşü de) gerçek şekilde geri alınır.
        deliveryNoteInvoiceLinkService.sync(saved);
        orderInvoiceLinkService.sync(saved);
        return enrich(purchaseInvoiceMapper.toDto(saved));
    }

    private PurchaseInvoice applyRequestToInvoice(PurchaseInvoice invoice, PurchaseInvoiceDto request, Long companyId) {
        Map<String, Object> headerValues = new java.util.HashMap<>();
        headerValues.put("supplier_id", request.getSupplierId() == null ? "" : request.getSupplierId());
        headerValues.put("invoice_profile", request.getInvoiceProfile() == null ? "" : request.getInvoiceProfile());
        headerValues.put("invoice_type", request.getInvoiceType() == null ? "" : request.getInvoiceType());
        headerValues.put("waybill_number", request.getWaybillNumber() == null ? "" : request.getWaybillNumber());
        headerValues.put("order_number", request.getOrderNumber() == null ? "" : request.getOrderNumber());
        headerValues.put("contract_number", request.getContractNumber() == null ? "" : request.getContractNumber());
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, headerValues);

        invoice.setSupplierId(request.getSupplierId());
        invoice.setWarehouseId(request.getWarehouseId());
        invoice.setInvoiceDate(request.getInvoiceDate());
        // bkz. SalesInvoiceController#applyRequestToInvoice ile AYNI ilke - istemci vade tarihi
        // göndermezse tedarikçi kartındaki `paymentTermDays` kullanılır (kart üzerinde vade
        // bilgisi TANIMLI DEĞİLSE zorla üretilmez, boş kalır).
        if (request.getDueDate() != null) {
            invoice.setDueDate(request.getDueDate());
        } else if (request.getSupplierId() != null) {
            Integer supplierTermDays = supplierRepository.findById(request.getSupplierId())
                    .map(com.serp.domain.purchase.Supplier::getPaymentTermDays)
                    .orElse(null);
            invoice.setDueDate(supplierTermDays == null ? null : request.getInvoiceDate().plusDays(supplierTermDays));
        }
        // bkz. SalesInvoiceController#applyRequestToInvoice ile AYNI "absürt iş akışı" koruması -
        // Vade Tarihi Fatura Tarihi'nden önce olamaz.
        if (invoice.getDueDate() != null && invoice.getInvoiceDate() != null
                && invoice.getDueDate().isBefore(invoice.getInvoiceDate())) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Vade Tarihi (" + invoice.getDueDate() + "), Fatura Tarihi'nden (" + invoice.getInvoiceDate()
                            + ") önce olamaz.");
        }
        invoice.setInvoiceProfile(request.getInvoiceProfile());
        var invoiceTypeItem = masterDataLinkResolver.resolve(companyId, "INVOICE_TYPE", request.getInvoiceTypeId(), request.getInvoiceType());
        invoice.setInvoiceType(invoiceTypeItem != null ? com.serp.service.MasterDataLinkResolver.textOf(invoiceTypeItem) : request.getInvoiceType());
        invoice.setInvoiceTypeId(invoiceTypeItem != null ? invoiceTypeItem.getId() : null);
        invoice.setWaybillNumber(request.getWaybillNumber());
        invoice.setWaybillDate(request.getWaybillDate());
        invoice.setOrderNumber(request.getOrderNumber());
        invoice.setContractNumber(request.getContractNumber());
        var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
        invoice.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
        invoice.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
        // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm D - Satış Faturası'ndaki AYNI
        // desen (SalesInvoiceController.java) - dövizli fatura → fatura tarihindeki TCMB satış
        // kuru snapshot'ı (raporlar/dönem-sonu değerleme için).
        if (invoice.getCurrency() != null && !"TRY".equals(invoice.getCurrency())) {
            invoice.setExchangeRate(exchangeRateService.sellingRateInTry(companyId, invoice.getCurrency(), invoice.getInvoiceDate()));
        } else {
            invoice.setExchangeRate(null);
        }
        invoice.setNotes(request.getNotes());

        // bkz. PROGRESS madde 130 (test.md BUG-C-001) - satın alma faturası kalemi KDV oranı da
        // beyaz listeye göre doğrulanır (null oran reddedilir).
        orderReferenceValidator.requireExplicitAllowedVatRates(
                companyId,
                request.getItems().stream().map(PurchaseInvoiceItemDto::getVatRate).collect(java.util.stream.Collectors.toList()));

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal withholdingTotal = BigDecimal.ZERO;
        BigDecimal specialTaxTotal = BigDecimal.ZERO;   // bkz. madde 135 ([TC-VERGI-050])
        for (PurchaseInvoiceItemDto itemDto : request.getItems()) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    SCREEN_KEY,
                    Map.of(
                            "product_id", itemDto.getProductId() == null ? "" : itemDto.getProductId(),
                            "quantity", itemDto.getQuantity() == null ? "" : itemDto.getQuantity(),
                            "unit_price", itemDto.getUnitPrice() == null ? "" : itemDto.getUnitPrice()));
            // bkz. test.md ALS-04/ALS-05 - negatif miktar/birim fiyat ÖNCEDEN reddedilmiyordu;
            // PricingCalculator#computeLine sadece aşırı TL iskontosundan doğan negatif NET'i
            // sıfıra kelepçeliyor (bu KORUNUR - meşru bir davranış), ama bu kelepçe negatif
            // miktar/fiyat girişini de sessizce "0,00 tutarlı ama numara almış" bir hayalet
            // fatura satırına çeviriyordu. Girdi kaynağında (burada) açıkça reddedilir.
            if (itemDto.getQuantity() != null && itemDto.getQuantity().signum() <= 0) {
                throw new com.serp.service.BusinessRuleViolationException(
                        "Kalem miktarı sıfırdan büyük olmalıdır (ürün id=" + itemDto.getProductId() + ").");
            }
            if (itemDto.getUnitPrice() != null && itemDto.getUnitPrice().signum() < 0) {
                throw new com.serp.service.BusinessRuleViolationException(
                        "Birim fiyat negatif olamaz (ürün id=" + itemDto.getProductId() + ").");
            }
            BigDecimal unitMultiplier = itemDto.getUnitMultiplier() == null ? BigDecimal.ONE : itemDto.getUnitMultiplier();
            // bkz. PROGRESS madde 131 (test.md BUG-01) - alış tarafı fiyat motoru: tedarikçi
            // anlaşması / alış fiyat listesi / ürün kartı alış fiyatı sunucuda çözülür.
            com.serp.service.pricing.PricingOverrideService.LinePricing lp = documentPricingService.priceLine(
                    com.serp.service.pricing.DocumentPricingService.Request
                            .of(companyId, com.serp.security.CurrentUser.get().userId(), "PURCHASE_INVOICE",
                                    com.serp.domain.pricing.PricingEnums.PriceType.PURCHASE)
                            .party("SUPPLIER", request.getSupplierId())
                            .date(request.getInvoiceDate())
                            .currency(invoice.getCurrency())
                            .line(null, null, itemDto.getProductId(), itemDto.getQuantity(),
                                    Boolean.TRUE.equals(itemDto.getIsSecondaryUnit()) ? itemDto.getUnit() : null)
                            .client(itemDto.getUnitPrice(), null, Boolean.FALSE));
            BigDecimal effectiveUnitPrice = (lp.resolved && lp.finalUnitPrice != null)
                    ? lp.finalUnitPrice : itemDto.getUnitPrice();
            // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı (catch-weight) kalemde
            // satır tutarı fiili ağırlık × birim fiyat üzerinden; quantity parça adedi olarak korunur.
            boolean catchWeightLine = itemDto.getCatchWeight() != null && itemDto.getCatchWeight().signum() > 0;
            BigDecimal pricingQty = catchWeightLine ? itemDto.getCatchWeight() : itemDto.getQuantity();
            BigDecimal pricingMultiplier = catchWeightLine ? BigDecimal.ONE : unitMultiplier;
            // bkz. test.md ALS-01 (madde 242 FAZ 4) - SalesInvoiceController ile AYNI ilke:
            // kalem bazlı 3 kademeli + sabit tutar iskonto artık net'e uygulanır (PO'dan
            // "Belge Çağır" ile gelen ya da manuel girilen).
            LineTotals totals = PricingCalculator.computeLine(
                    pricingQty, effectiveUnitPrice, itemDto.getDiscount1(), itemDto.getDiscount2(), itemDto.getDiscount3(), null,
                    itemDto.getDiscountAmount(), itemDto.getVatRate(), pricingMultiplier);

            // bkz. PROGRESS madde 135 ([TC-VERGI-050]) - alış tarafında ÖTV: maliyete dahil (net+ÖTV),
            // KDV = (net+ÖTV) × oran (191 indirilecek KDV).
            BigDecimal lineSpecialTax = BigDecimal.ZERO;
            if (itemDto.getProductId() != null) {
                var prodForTax = productRepository.findById(itemDto.getProductId()).orElse(null);
                if (prodForTax != null && Boolean.TRUE.equals(prodForTax.getIsSpecialTaxLiable())) {
                    BigDecimal baseQty = pricingQty.multiply(pricingMultiplier);
                    lineSpecialTax = com.serp.service.SpecialTaxCalculator.lineSpecialTax(
                            totals.net(), baseQty, prodForTax.getSpecialTaxRate(), prodForTax.getSpecialTaxFixedAmount());
                }
            }
            BigDecimal effVat = lineSpecialTax.signum() > 0
                    ? com.serp.service.SpecialTaxCalculator.vatOnNetPlusSpecial(totals.net(), lineSpecialTax, itemDto.getVatRate())
                    : totals.vat();
            BigDecimal effGrand = totals.net().add(lineSpecialTax).add(effVat);

            // bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - alış tarafı KDV tevkifatı (sorumlu sıfatıyla).
            String whCode = itemDto.getWithholdingCode();
            if ((whCode == null || whCode.isBlank()) && itemDto.getProductId() != null) {
                whCode = productRepository.findById(itemDto.getProductId())
                        .map(com.serp.domain.inventory.Product::getWithholdingCode).orElse(null);
            }
            Integer whNum = null;
            Integer whDen = null;
            BigDecimal withheldVat = BigDecimal.ZERO;
            if (whCode != null && !whCode.isBlank()) {
                var wtc = withholdingTaxCodeRepository.findByCompanyIdAndCode(companyId, whCode.trim())
                        .filter(w -> Boolean.TRUE.equals(w.getIsActive()))
                        .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException(
                                "Geçersiz/pasif tevkifat kodu: " + itemDto.getWithholdingCode()));
                whNum = wtc.getNumerator();
                whDen = wtc.getDenominator();
                withheldVat = com.serp.service.WithholdingCalculator.withheldVat(effVat, effGrand,
                        whNum, whDen, systemParameterService.getBigDecimal(companyId, "VERGI_TEVKIFAT_ALT_SINIR", BigDecimal.ZERO));
            } else {
                whCode = null;
            }

            PurchaseInvoiceItem item = new PurchaseInvoiceItem();
            item.setProductId(itemDto.getProductId());
            item.setQuantity(itemDto.getQuantity());
            // bkz. test.md ALS-01 (madde 242 FAZ 4) - iskonto artık kaydediliyor (aksi halde
            // taslak yeniden kaydedildiğinde/PUT'ta iskonto sessizce kaybolurdu).
            item.setDiscount1(itemDto.getDiscount1());
            item.setDiscount2(itemDto.getDiscount2());
            item.setDiscount3(itemDto.getDiscount3());
            item.setDiscountAmount(itemDto.getDiscountAmount());
            item.setUnitPrice(effectiveUnitPrice);
            item.setVatRate(itemDto.getVatRate());
            // bkz. SalesInvoiceController'daki AYNI yorum - vatRateId SADECE izleme amaçlı,
            // hesaplama daima yukarıdaki itemDto.getVatRate() sayısal değerinden gelir.
            var vatRateItem = masterDataLinkResolver.resolveNumeric(companyId, "VAT_RATE", itemDto.getVatRateId(), itemDto.getVatRate());
            item.setVatRateId(vatRateItem != null ? vatRateItem.getId() : null);
            item.setWithholdingCode(whCode);
            item.setWithholdingNumerator(whNum);
            item.setWithholdingDenominator(whDen);
            item.setWithholdingTaxAmount(withheldVat);
            // bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - mal kabulde lot/seri/SKT.
            item.setLotNo(blankNull(itemDto.getLotNo()));
            item.setSerialNo(blankNull(itemDto.getSerialNo()));
            item.setProductionDate(itemDto.getProductionDate());
            item.setExpiryDate(itemDto.getExpiryDate());
            item.setSupplierBatchRef(blankNull(itemDto.getSupplierBatchRef()));
            item.setUnitMultiplier(unitMultiplier);
            item.setUnitCode(blankNull(itemDto.getUnitCode()));
            item.setCatchWeight(itemDto.getCatchWeight());
            item.setIsSecondaryUnit(Boolean.TRUE.equals(itemDto.getIsSecondaryUnit()));
            item.setSpecialTaxAmount(lineSpecialTax);
            item.setLineTotal(effGrand);
            // bkz. PROGRESS madde 161 FAZ 2 - "Belge Çağır" kalem-seviyesi kaynak izleme
            // (SalesInvoiceController#applyRequestToInvoice ile SİMETRİK).
            item.setSourceDespatchId(itemDto.getSourceDespatchId());
            item.setSourceOrderItemId(itemDto.getSourceOrderItemId());
            item.setSourceDeliveryNoteItemId(itemDto.getSourceDeliveryNoteItemId());
            // bkz. PROGRESS madde 161 FAZ 3 - kur dönüşümü denetim izi (Belge Çağır'da
            // hesaplanmış, istemciden AYNEN taşınır; sunucu burada yeniden HESAPLAMAZ).
            item.setOriginalCurrency(itemDto.getOriginalCurrency());
            item.setOriginalUnitPrice(itemDto.getOriginalUnitPrice());
            // bkz. PROGRESS madde 194 - "Konsinye Al" - SalesInvoiceController ile AYNI desen.
            item.setIsConsignmentSettlement(Boolean.TRUE.equals(itemDto.getIsConsignmentSettlement()));
            item.setPurchaseInvoice(invoice);
            invoice.getItems().add(item);
            net = net.add(totals.net()).add(lineSpecialTax);
            vat = vat.add(effVat);
            specialTaxTotal = specialTaxTotal.add(lineSpecialTax);
            withholdingTotal = withholdingTotal.add(withheldVat);
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));
        invoice.setSpecialTaxTotal(specialTaxTotal);
        invoice.setWithholdingTaxTotal(withholdingTotal);

        return invoice;
    }

    /** bkz. GÖREV bölüm 11 (madde 63) - AYNI iki-adımlı iç onay akışı (bkz.
     * SalesInvoiceController#submitForApproval AYNI yorum). */
    @PostMapping("/{id}/submit-for-approval")
    @Transactional
    public ResponseEntity<PurchaseInvoiceDto> submitForApproval(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return purchaseInvoiceRepository
                .findById(id)
                .filter(i -> companyId.equals(i.getCompanyId()))
                .map(invoice -> {
                    if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
                        throw new com.serp.service.BusinessRuleViolationException("Yalnızca Taslak durumundaki fatura onaya gönderilebilir: id=" + id);
                    }
                    invoice.setStatus(com.serp.domain.common.DocumentStatus.PENDING_APPROVAL);
                    return ResponseEntity.ok(purchaseInvoiceMapper.toDto(purchaseInvoiceRepository.save(invoice)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{id}/reject-approval")
    @Transactional
    public ResponseEntity<PurchaseInvoiceDto> rejectApproval(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        String reason = body == null ? null : body.get("reason");
        if (reason == null || reason.isBlank()) {
            throw new com.serp.service.BusinessRuleViolationException("Red gerekçesi zorunludur");
        }
        return purchaseInvoiceRepository
                .findById(id)
                .filter(i -> companyId.equals(i.getCompanyId()))
                .map(invoice -> {
                    if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.PENDING_APPROVAL) {
                        throw new com.serp.service.BusinessRuleViolationException("Yalnızca Onay Bekliyor durumundaki fatura reddedilebilir: id=" + id);
                    }
                    invoice.setStatus(com.serp.domain.common.DocumentStatus.DRAFT);
                    invoice.setApprovalRejectionReason(reason);
                    return ResponseEntity.ok(purchaseInvoiceMapper.toDto(purchaseInvoiceRepository.save(invoice)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 7.B.1 (madde 46) - "Onayla &amp; GİB'e Gönder": DRAFT/PENDING_APPROVAL
     * -> APPROVED, efaturaStatus NONE -> PENDING (stok artışı VE Yevmiye Fişi HENÜZ islenmez, bkz.
     * confirmEfatura - satış tarafından KASITLI OLARAK farklı zamanlama). */
    @PostMapping("/{id}/approve")
    public ResponseEntity<PurchaseInvoiceDto> approve(@PathVariable Long id) {
        PurchaseInvoice approved = purchaseInvoiceService.approve(id, CurrentUser.get().userId());
        return ResponseEntity.ok(purchaseInvoiceMapper.toDto(approved));
    }

    /** bkz. GÖREV bölüm 11 (madde 63) - "Onaylandı/Gönderime Hazır" -&gt; "GİB Onayı Bekleniyor". */
    @PostMapping("/{id}/send-to-gib")
    public ResponseEntity<PurchaseInvoiceDto> sendToGib(@PathVariable Long id) {
        PurchaseInvoice sent = purchaseInvoiceService.sendToGib(id, CurrentUser.get().userId());
        return ResponseEntity.ok(purchaseInvoiceMapper.toDto(sent));
    }

    /** bkz. GÖREV bölüm 7.B.2/7.B.3 (madde 46) - Gelen e-Faturalar listesindeki "Onaylandı"
     * entegratör simülasyon butonu: efaturaStatus PENDING -> CONFIRMED, stok artar (fatura
     * henüz bir depoya bağlı değilse `targetWarehouseId` - "Hedef Depo" - ZORUNLUDUR) ve
     * Yevmiye Fişi kesilir. */
    /** bkz. PurchaseInvoiceService#sorgula javadoc'u - E-Dönüşüm master promptu bölüm 3/4. */
    @PostMapping("/{id}/sorgula")
    public ResponseEntity<PurchaseInvoiceDto> sorgula(@PathVariable Long id) {
        PurchaseInvoice result = purchaseInvoiceService.sorgula(id, CurrentUser.get().userId());
        return ResponseEntity.ok(enrich(purchaseInvoiceMapper.toDto(result)));
    }

    @PostMapping("/{id}/efatura/confirm")
    public ResponseEntity<PurchaseInvoiceDto> confirmEfatura(@PathVariable Long id, @RequestBody(required = false) Map<String, Long> request) {
        Long targetWarehouseId = request == null ? null : request.get("targetWarehouseId");
        PurchaseInvoice confirmed = purchaseInvoiceService.confirmEfatura(id, CurrentUser.get().userId(), targetWarehouseId);
        return ResponseEntity.ok(purchaseInvoiceMapper.toDto(confirmed));
    }

    /** bkz. GÖREV bölüm 7.B.2/7.B.3 (madde 46) - "Reddedildi" simülasyon butonu: efaturaStatus
     * PENDING -> REJECTED, tedarikci cari bakiyesi ters kayitla geri alinir, fatura DRAFT'a
     * (Taslak) doner - stok/Yevmiye hic islenmedigi icin geri alinacak bir sey yoktur. */
    @PostMapping("/{id}/efatura/reject")
    public ResponseEntity<PurchaseInvoiceDto> rejectEfatura(@PathVariable Long id) {
        PurchaseInvoice rejected = purchaseInvoiceService.rejectEfatura(id, CurrentUser.get().userId());
        return ResponseEntity.ok(purchaseInvoiceMapper.toDto(rejected));
    }

    /** bkz. PROGRESS.md madde 39 - yalnizca APPROVED+CONFIRMED fatura icin, ters kayitla. */
    @PostMapping("/{id}/cancel")
    public ResponseEntity<PurchaseInvoiceDto> cancel(@PathVariable Long id) {
        PurchaseInvoice cancelled = purchaseInvoiceService.cancelApproved(id, CurrentUser.get().userId());
        return ResponseEntity.ok(purchaseInvoiceMapper.toDto(cancelled));
    }

    /** bkz. GÖREV bölüm 11 (madde 63) - "Onaylandı/Gönderime Hazır" (GİB'e HENÜZ gönderilmemiş). */
    @PostMapping("/{id}/cancel-before-gib")
    public ResponseEntity<PurchaseInvoiceDto> cancelBeforeGibSend(@PathVariable Long id) {
        PurchaseInvoice cancelled = purchaseInvoiceService.cancelBeforeGibSend(id, CurrentUser.get().userId());
        return ResponseEntity.ok(purchaseInvoiceMapper.toDto(cancelled));
    }

    /** bkz. PROGRESS.md madde 39 - yalnizca DRAFT icin; hard delete degil, is_deleted. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        PurchaseInvoice invoice = purchaseInvoiceRepository
                .findById(id)
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadi: id=" + id));
        if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura silinebilir: id=" + id);
        }
        // bkz. PROGRESS madde 162 FAZ 6 - mühürlenmiş bir fatura (gerçek e-Fatura verisinin tek
        // kaydı) silinemez.
        if (invoice.getSealedFromInboundDocumentId() != null) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Mühürlenmiş bir fatura silinemez (gelen e-Belge #" + invoice.getSealedFromInboundDocumentId() + "): id=" + id);
        }
        // bkz. PROGRESS madde 162 FAZ 2 - bilinen bug düzeltmesi (SalesInvoiceController.delete()
        // ile AYNI): taslak fatura silindiğinde bağlı İrsaliye/Sipariş bağlantıları eskiden hiç
        // geri alınmıyordu.
        deliveryNoteInvoiceLinkService.revertAll(invoice);
        orderInvoiceLinkService.revertAll(invoice);
        invoice.setIsDeleted(true);
        purchaseInvoiceRepository.save(invoice);
        return ResponseEntity.noContent().build();
    }

    private static String blankNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
