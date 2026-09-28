package com.serp.web;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PartyAddressRepository;
import com.serp.security.CurrentUser;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.PricingCalculator;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.SalesInvoiceService;
import com.serp.service.SalesRuleValidationService;
import com.serp.service.LegalRateService;
import com.serp.service.SystemParameterService;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import com.serp.web.mapper.InvoiceMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.3 (Satis Faturasi Olusturma). */
@RestController
@RequestMapping("/api/sales/invoices")
public class SalesInvoiceController {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    private static final String SCREEN_KEY = "sales.invoices.form";

    private final InvoiceRepository invoiceRepository;
    private final SalesInvoiceService salesInvoiceService;
    private final InvoiceMapper invoiceMapper;
    private final SalesRuleValidationService salesRuleValidationService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final DomainEventDispatcher domainEventDispatcher;
    private final SystemParameterService systemParameterService;
    private final LegalRateService legalRateService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final CustomerRepository customerRepository;
    private final PartyAddressRepository partyAddressRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final com.serp.repository.DeliveryNoteRepository deliveryNoteRepository;
    private final com.serp.repository.ProductRepository productRepository;
    private final com.serp.repository.CreditNoteRepository creditNoteRepository;
    private final com.serp.service.pricing.PricingOverrideService pricingOverrideService;
    private final com.serp.service.OrderReferenceValidator orderReferenceValidator;
    private final com.serp.service.pricing.DocumentPricingService documentPricingService;
    private final com.serp.service.IdempotencyService idempotencyService;
    private final com.serp.repository.WithholdingTaxCodeRepository withholdingTaxCodeRepository;
    private final com.serp.repository.TaxExemptionReasonRepository taxExemptionReasonRepository;
    private final com.serp.service.ExchangeRateService exchangeRateService;
    private final com.serp.service.pricing.CampaignEngine campaignEngine;
    private final com.serp.service.OrderInvoiceLinkService orderInvoiceLinkService;
    private final com.serp.service.DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService;
    private final com.serp.service.SourceDocLabelResolver sourceDocLabelResolver;
    private final com.serp.service.KitComponentService kitComponentService;

    public SalesInvoiceController(
            InvoiceRepository invoiceRepository,
            SalesInvoiceService salesInvoiceService,
            InvoiceMapper invoiceMapper,
            SalesRuleValidationService salesRuleValidationService,
            DocumentNumberGenerator documentNumberGenerator,
            DomainEventDispatcher domainEventDispatcher,
            SystemParameterService systemParameterService,
            LegalRateService legalRateService,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            CustomerRepository customerRepository,
            PartyAddressRepository partyAddressRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            com.serp.repository.DeliveryNoteRepository deliveryNoteRepository,
            com.serp.repository.ProductRepository productRepository,
            com.serp.repository.CreditNoteRepository creditNoteRepository,
            com.serp.service.pricing.PricingOverrideService pricingOverrideService,
            com.serp.service.OrderReferenceValidator orderReferenceValidator,
            com.serp.service.pricing.DocumentPricingService documentPricingService,
            com.serp.service.IdempotencyService idempotencyService,
            com.serp.repository.WithholdingTaxCodeRepository withholdingTaxCodeRepository,
            com.serp.repository.TaxExemptionReasonRepository taxExemptionReasonRepository,
            com.serp.service.ExchangeRateService exchangeRateService,
            com.serp.service.pricing.CampaignEngine campaignEngine,
            com.serp.service.OrderInvoiceLinkService orderInvoiceLinkService,
            com.serp.service.DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService,
            com.serp.service.SourceDocLabelResolver sourceDocLabelResolver,
            com.serp.service.KitComponentService kitComponentService) {
        this.kitComponentService = kitComponentService;
        this.orderInvoiceLinkService = orderInvoiceLinkService;
        this.deliveryNoteInvoiceLinkService = deliveryNoteInvoiceLinkService;
        this.sourceDocLabelResolver = sourceDocLabelResolver;
        this.campaignEngine = campaignEngine;
        this.taxExemptionReasonRepository = taxExemptionReasonRepository;
        this.exchangeRateService = exchangeRateService;
        this.withholdingTaxCodeRepository = withholdingTaxCodeRepository;
        this.idempotencyService = idempotencyService;
        this.documentPricingService = documentPricingService;
        this.invoiceRepository = invoiceRepository;
        this.salesInvoiceService = salesInvoiceService;
        this.invoiceMapper = invoiceMapper;
        this.salesRuleValidationService = salesRuleValidationService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.domainEventDispatcher = domainEventDispatcher;
        this.systemParameterService = systemParameterService;
        this.legalRateService = legalRateService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.customerRepository = customerRepository;
        this.partyAddressRepository = partyAddressRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.productRepository = productRepository;
        this.creditNoteRepository = creditNoteRepository;
        this.pricingOverrideService = pricingOverrideService;
        this.orderReferenceValidator = orderReferenceValidator;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<InvoiceDto> list() {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order".
        Long companyId = CurrentUser.get().companyId();
        return invoiceRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .map(i -> enrich(invoiceMapper.toDto(i)))
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<InvoiceDto> get(@PathVariable Long id) {
        return invoiceRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .map(i -> ResponseEntity.ok(enrich(invoiceMapper.toDto(i))))
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 3/4 (madde 48) - "📄 Faturalaştır" client-side pre-fill akışı, tek/coklu
     * kaynak Irsaliye'yi INVOICED'a cevirir ve join tablosunu kurar; DeliveryNoteToInvoiceService'in
     * yaptigi is'in AYNISI, sadece kaynak burada onceden hazirlanmis Fatura kalemleri (kullanicinin
     * formda gozden gecirip degistirebildigi) uzerinden calisir - stok tekrar dusurulmez (stok zaten
     * Irsaliye olusturulurken islenmisti), yalnizca iliski/durum kurulur. */
    /** bkz. GÖREV bölüm 4 (madde 48) - e-Fatura detay ekraninin ihtiyac duydugu, salt-okunur,
     * sunucu tarafinda cozulen goruntuleme alanlarini (musteri VKN/Vergi Dairesi, acik adres,
     * baglantili irsaliye) doldurur. */
    private InvoiceDto enrich(InvoiceDto dto) {
        if (dto.getCustomerId() != null) {
            customerRepository.findById(dto.getCustomerId()).ifPresent(c -> {
                dto.setCustomerTaxNumber(c.getTaxNumber());
                dto.setCustomerTaxOffice(c.getTaxOffice());
            });
        }
        if (dto.getBillingAddressId() != null) {
            partyAddressRepository.findById(dto.getBillingAddressId()).ifPresent(a -> dto.setBillingAddressText(a.getFullAddress()));
        }
        // bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture"
        // master prompt bölüm 4.1/4.3 - eskiden yalnızca `findFirst()` ile TEK irsaliye
        // çözülüyordu (çoklu irsaliye birleştirmesinde diğerleri SESSİZCE kayboluyordu); artık
        // TÜMÜ tek bir toplu sorguyla (N+1 değil) çözülür.
        java.util.List<com.serp.domain.deliverynote.InvoiceDeliveryNote> deliveryLinks =
                invoiceDeliveryNoteRepository.findByIdInvoiceId(dto.getId());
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
        // bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barının etiketi: kalem
        // FK'sine göre (sourceOrderItemId → sipariş, sourceDeliveryNoteItemId → irsaliye kalemi)
        // TOPLU (N+1 önleyici) çözülür - DeliveryNoteController ile PAYLAŞILAN tek servis.
        java.util.Map<Long, String> orderLabelByItemId = sourceDocLabelResolver.resolveSalesOrderLabels(
                dto.getItems().stream().map(InvoiceItemDto::getSourceOrderItemId).filter(java.util.Objects::nonNull).distinct().toList());
        java.util.Map<Long, String> dnLabelByItemId = sourceDocLabelResolver.resolveDeliveryNoteLabels(
                dto.getItems().stream().map(InvoiceItemDto::getSourceDeliveryNoteItemId).filter(java.util.Objects::nonNull).distinct().toList());
        for (InvoiceItemDto item : dto.getItems()) {
            if (item.getProductId() != null) {
                productRepository.findById(item.getProductId()).ifPresent(p -> {
                    item.setStockCode(p.getStockCode());
                    item.setProductName(p.getProductName());
                    item.setUnit(p.getUnit());
                });
            }
            // bkz. master prompt bölüm 4.2/4.3 - "GELDİĞİ İRSALİYE" sütunu için, yukarıda ZATEN
            // toplu çekilmiş `deliveryNotesById` haritası (yeni bir sorgu AÇILMAZ).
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
        // bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
        // EKRANLARI REFACTORING" master prompt bölüm 1 "Statü Güncellemesi" - salt-okunur,
        // TÜRETİLMİŞ bir etiket (NONE/PARTIAL/FULL); `invoice.status`ün KENDİSİ (DRAFT/APPROVED/
        // CANCELLED state machine'i) BİLİNÇLİ olarak DEĞİŞTİRİLMEDİ (o alana bağlı mevcut
        // guard'ları bozmamak için) - yalnızca ONAYLANMIŞ iadeler sayılır (Taslak bir iade henüz
        // fiilen gerçekleşmediğinden "iade edildi" etiketine YANSIMAMALIDIR).
        if (dto.getId() != null) {
            Long companyId = CurrentUser.get().companyId();
            java.util.List<com.serp.domain.returns.CreditNote> approvedReturns = creditNoteRepository
                    .findByCompanyIdAndOriginalInvoiceIdAndIsDeletedFalse(companyId, dto.getId())
                    .stream()
                    .filter(cn -> cn.getStatus() == com.serp.domain.common.DocumentStatus.APPROVED)
                    .toList();
            BigDecimal totalOriginal = dto.getItems().stream()
                    .map(InvoiceItemDto::getQuantity)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalReturned = approvedReturns.stream()
                    .flatMap(cn -> cn.getItems().stream())
                    .map(com.serp.domain.returns.CreditNoteItem::getQuantity)
                    .filter(java.util.Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            dto.setReturnStatus(
                    totalReturned.compareTo(BigDecimal.ZERO) <= 0
                            ? "NONE"
                            : totalReturned.compareTo(totalOriginal) >= 0 ? "FULL" : "PARTIAL");
        }
        return dto;
    }

    /** bkz. test/geriye-dönük çağrı yolu - başlıksız 1-arg imza korunur. */
    public InvoiceDto create(InvoiceDto request) {
        return create(request, null);
    }

    @PostMapping
    @Transactional
    public InvoiceDto create(
            @RequestBody InvoiceDto request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        Long companyId = CurrentUser.get().companyId();

        // bkz. PROGRESS madde 131 (test.md GAP-15) - aynı Idempotency-Key ile tekrar → mevcut fatura.
        var idemHit = idempotencyService.lookup(companyId, "SALES_INVOICE_CREATE", idempotencyKey);
        if (idemHit.isPresent()) {
            return enrich(invoiceMapper.toDto(invoiceRepository.findById(idemHit.get())
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .orElseThrow(() -> new IllegalStateException("Idempotent fatura bulunamadı: id=" + idemHit.get()))));
        }

        Invoice invoice = new Invoice();
        invoice.setCompanyId(companyId);
        invoice.setCreatedBy(CurrentUser.get().userId());
        // bkz. PROGRESS madde 115 - Numaratör Yönetimi (SALES_INVOICE) tek kaynak; tanımlı
        // değilse eski format param + atomik sequence fallback (bkz. DocumentNumberGenerator).
        invoice.setInvoiceNumber(
                request.getInvoiceNumber() != null
                        ? request.getInvoiceNumber()
                        : documentNumberGenerator.generate(
                                companyId, NumeratorObjectType.SALES_INVOICE, "SALES_INV_NUMBERING_FORMAT", "FAT", "SALES_INVOICE"));
        invoice.setCreatedAt(LocalDateTime.now());
        Invoice saved = invoiceRepository.save(applyRequestToInvoice(invoice, request, companyId));
        auditPriceOverrides(saved, companyId);
        // bkz. PROGRESS madde 162 FAZ 2 - eski linkSourceDeliveryNotes/linkSourceOrders (yalnızca
        // create()'te çalışan, istemciden gelen id listesine güvenen) kaldırıldı; artık item
        // FK'lerinden (sourceOrderItemId/sourceDeliveryNoteItemId/sourceDespatchId) türeten AYNI
        // sync() hem create() hem update()'te çağrılıyor (bkz. OrderInvoiceLinkService/
        // DeliveryNoteInvoiceLinkService).
        deliveryNoteInvoiceLinkService.sync(saved);
        orderInvoiceLinkService.sync(saved);
        idempotencyService.store(companyId, "SALES_INVOICE_CREATE", idempotencyKey, saved.getId());

        domainEventDispatcher.publish(DomainEvent.of(
                DomainEventType.INVOICE_CREATED,
                companyId,
                Map.of(
                        "invoiceId", saved.getId(),
                        "invoiceNumber", saved.getInvoiceNumber(),
                        "grandTotal", saved.getGrandTotal())));

        return enrich(invoiceMapper.toDto(saved));
    }

    /** bkz. PROGRESS.md madde 39 - "Duzenle": yalnizca DRAFT fatura icin (hicbir stok/muhasebe
     * hareketi yaratilmamis oldugundan tum basligin/kalemlerin serbestce degistirilmesi guvenlidir).
     * bkz. bulunan gercek hata - @Transactional olmadan invoice.getItems().clear() lazy koleksiyon
     * uzerinde "no Session" hatasi veriyordu (findById() sonrasi oturum kapaniyor). */
    @PutMapping("/{id}")
    @Transactional
    public InvoiceDto update(@PathVariable Long id, @RequestBody InvoiceDto request) {
        Long companyId = CurrentUser.get().companyId();
        Invoice invoice = invoiceRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + id));
        if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura duzenlenebilir: id=" + id);
        }
        invoice.getItems().clear();
        Invoice saved = invoiceRepository.save(applyRequestToInvoice(invoice, request, companyId));
        auditPriceOverrides(saved, companyId);
        // bkz. PROGRESS madde 162 FAZ 2 - eskiden update() hiçbir bağlantı senkronizasyonu
        // yapmıyordu (kaynak İrsaliye/Sipariş bağlantıları yalnızca create()'te kuruluyordu);
        // artık kullanıcı taslağı düzenleyip bir kaynağın kalemlerini kaldırırsa bağlantı da
        // (ve İrsaliye ise OPEN'a dönüşü de) gerçek şekilde geri alınır.
        deliveryNoteInvoiceLinkService.sync(saved);
        orderInvoiceLinkService.sync(saved);
        return enrich(invoiceMapper.toDto(saved));
    }

    /** bkz. PROGRESS madde 126 FAZ 6 (spec §7) - kaydedilen faturanın {@code isPriceOverridden}
     * işaretli her satırı için Pricing Engine referans fiyatını yeniden çözer, yetkiyi kontrol
     * eder ({@code CAN_OVERRIDE_CONTRACT_PRICE} / {@code CAN_SELL_BELOW_MIN_PRICE}) ve
     * {@code pricing_audit_logs}'a kırılmaz iz kaydı düşer. Yetki yoksa 409 ile tüm kayıt
     * geri alınır (aynı transaction). İşaretsiz satırlar (klasik manuel fatura) etkilenmez. */
    private void auditPriceOverrides(Invoice saved, Long companyId) {
        Long userId = CurrentUser.get().userId();
        for (InvoiceItem item : saved.getItems()) {
            if (!Boolean.TRUE.equals(item.getIsPriceOverridden()) || item.getProductId() == null) {
                continue;
            }
            com.serp.domain.inventory.Product product = productRepository.findById(item.getProductId()).orElse(null);
            com.serp.service.pricing.PricingOverrideService.OverrideCheck c =
                    new com.serp.service.pricing.PricingOverrideService.OverrideCheck();
            c.companyId = companyId;
            c.userId = userId;
            c.documentType = "SALES_INVOICE";
            c.documentId = saved.getId();
            c.lineId = item.getId();
            c.productId = item.getProductId();
            c.quantity = item.getQuantity();
            c.unit = Boolean.TRUE.equals(item.getIsSecondaryUnit()) && product != null ? product.getSecondaryUnit() : null;
            c.partyType = "CUSTOMER";
            c.partyId = saved.getCustomerId();
            c.priceType = com.serp.domain.pricing.PricingEnums.PriceType.SALES;
            c.documentDate = saved.getInvoiceDate();
            c.targetCurrency = saved.getCurrency();
            c.enteredUnitPrice = item.getUnitPrice();
            c.reason = item.getOverrideReason();
            c.explicitOverrideFlag = Boolean.TRUE;
            pricingOverrideService.evaluateLine(c);
        }
    }

    private Invoice applyRequestToInvoice(Invoice invoice, InvoiceDto request, Long companyId) {
        DocumentSource source = request.getSource() == null ? DocumentSource.STANDARD : DocumentSource.valueOf(request.getSource());
        Long customerId = request.getCustomerId();
        // Nihai Tuketici (perakende): POS disinda da, "retailCustomer" isaretliyken musteri
        // secilmemesi gecerlidir - ayni varsayilan-cari
        // mekanizmasi (POS_DEFAULT_CUSTOMER_ID) kullanilir (bkz. PROGRESS.md madde 31, madde 4.4 -
        // Faz 1 altyapi kapsaminda invoice seviyesinde ayri bir TCKN alani yok).
        boolean retailCustomer = Boolean.TRUE.equals(request.getRetailCustomer());
        if (customerId == null && (source == DocumentSource.POS || retailCustomer)) {
            customerId = systemParameterService.getLong(companyId, "POS_DEFAULT_CUSTOMER_ID");
            if (customerId == null) {
                throw new BusinessRuleViolationException(
                        "POS/nihai tuketici satisi için müşteri seçilmedi ve POS_DEFAULT_CUSTOMER_ID parametresi tanımlı değil."
                                + " Satis Kurulumu ekranindan varsayilan cari atayin ya da satista müşteri secin.");
            }
        }

        // field_definitions dogrulamasi POS'un/Nihai Tuketici'nin otomatik cozdugu customerId ile
        // yapilir - aksi halde musteri secilmeden yapilan gecerli bir satis sahte "Musteri
        // zorunludur" hatasi alirdi.
        Map<String, Object> headerValues = new java.util.HashMap<>();
        headerValues.put("customer_id", customerId == null ? "" : customerId);
        // bkz. test.md STK-01 - field_definitions'a eklenen warehouse_id zorunluluğunun (V210)
        // gerçekten uygulanabilmesi için değerin haritaya YAZILMASI gerekiyor - anahtar hiç
        // eklenmezse validasyon her zaman "boş" görüp isteğin gerçek değerinden BAĞIMSIZ reddederdi.
        headerValues.put("warehouse_id", request.getWarehouseId() == null ? "" : request.getWarehouseId());
        headerValues.put("payment_type", request.getPaymentType() == null ? "" : request.getPaymentType());
        headerValues.put("tasiyici_firma", request.getCarrierCompany() == null ? "" : request.getCarrierCompany());
        headerValues.put("surucu_adi", request.getDriverName() == null ? "" : request.getDriverName());
        headerValues.put("arac_plakasi", request.getVehiclePlate() == null ? "" : request.getVehiclePlate());
        headerValues.put("invoice_profile", request.getInvoiceProfile() == null ? "" : request.getInvoiceProfile());
        headerValues.put("invoice_type", request.getInvoiceType() == null ? "" : request.getInvoiceType());
        headerValues.put("waybill_number", request.getWaybillNumber() == null ? "" : request.getWaybillNumber());
        headerValues.put("order_number", request.getOrderNumber() == null ? "" : request.getOrderNumber());
        headerValues.put("contract_number", request.getContractNumber() == null ? "" : request.getContractNumber());
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, headerValues);

        invoice.setCustomerId(customerId);
        invoice.setWarehouseId(request.getWarehouseId());
        invoice.setInvoiceDate(request.getInvoiceDate());
        // bkz. kullanıcının "cari kartındaki vade bilgisi" talimatı - istemci vade tarihi
        // göndermezse artık ŞİRKET-GENELİ tek bir sayı (eski SALES_INV_DEFAULT_DUE_DAYS
        // mekanizması) DEĞİL, o CARİYE ÖZGÜ `customer.paymentTermDays` kullanılır: kart üzerinde
        // vade bilgisi TANIMLIYSA (0 dahil - "aynı gün vadeli" anlamlı bir değerdir) fatura
        // tarihine eklenir; TANIMLI DEĞİLSE (null) bu "cari peşin çalışıyor" demektir ve vade
        // tarihi zorla ÜRETİLMEZ (boş kalır - FE kullanıcı isterse elle girebilir/değiştirebilir,
        // burada KİLİTLEME yok). Peşin (CASH) faturada da vade tarihi anlamsız olduğundan
        // otomatik doldurma yalnızca Vadeli (CREDIT) için çalışır.
        if (request.getDueDate() != null) {
            invoice.setDueDate(request.getDueDate());
        } else if ("CREDIT".equals(request.getPaymentType()) && customerId != null) {
            Integer customerTermDays = customerRepository.findById(customerId)
                    .map(com.serp.domain.sales.Customer::getPaymentTermDays)
                    .orElse(null);
            invoice.setDueDate(customerTermDays == null ? null : request.getInvoiceDate().plusDays(customerTermDays));
        }
        // bkz. kullanıcının "absürt/mantıksız iş akışı" talimatı - Vade Tarihi Fatura
        // Tarihi'nden ÖNCE olamaz (statü/tarih absürtlüğü: bir belge kendi düzenleme
        // tarihinden önce vadesi geçmiş olarak doğamaz). Hem create hem update AYNI yoldan geçer.
        if (invoice.getDueDate() != null && invoice.getInvoiceDate() != null
                && invoice.getDueDate().isBefore(invoice.getInvoiceDate())) {
            throw new BusinessRuleViolationException(
                    "Vade Tarihi (" + invoice.getDueDate() + "), Fatura Tarihi'nden (" + invoice.getInvoiceDate()
                            + ") önce olamaz.");
        }
        invoice.setPaymentType(request.getPaymentType() == null ? null : PaymentType.valueOf(request.getPaymentType()));
        invoice.setSource(source);
        invoice.setCarrierCompany(request.getCarrierCompany());
        invoice.setDriverName(request.getDriverName());
        invoice.setVehiclePlate(request.getVehiclePlate());
        invoice.setInvoiceProfile(request.getInvoiceProfile());
        var invoiceTypeItem = masterDataLinkResolver.resolve(companyId, "INVOICE_TYPE", request.getInvoiceTypeId(), request.getInvoiceType());
        invoice.setInvoiceType(invoiceTypeItem != null ? com.serp.service.MasterDataLinkResolver.textOf(invoiceTypeItem) : request.getInvoiceType());
        invoice.setInvoiceTypeId(invoiceTypeItem != null ? invoiceTypeItem.getId() : null);
        // bkz. PROGRESS madde 153 — İADE tipli faturada iade edilen orijinal fatura (GİB BillingReference).
        invoice.setOriginalInvoiceId(request.getOriginalInvoiceId());
        invoice.setWaybillNumber(request.getWaybillNumber());
        invoice.setWaybillDate(request.getWaybillDate());
        invoice.setOrderNumber(request.getOrderNumber());
        invoice.setContractNumber(request.getContractNumber());
        invoice.setBillingAddressId(request.getBillingAddressId());
        var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
        invoice.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
        invoice.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
        invoice.setNotes(request.getNotes());

        // ── bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-046/096/107], [TC-FIYAT-002]) ──
        invoice.setHeaderDiscountAmount(request.getHeaderDiscountAmount() == null
                ? BigDecimal.ZERO : request.getHeaderDiscountAmount());
        // bkz. PROGRESS madde 135 ([TC-VERGI-052]) - konaklama vergisi oranı (istemci; boşsa parametreden).
        invoice.setAccommodationTaxRate(request.getAccommodationTaxRate() != null
                ? request.getAccommodationTaxRate()
                : (Boolean.TRUE.equals(request.getApplyAccommodationTax())
                        ? legalRateService.decimal(companyId, "TAX_ACCOMMODATION_RATE", request.getInvoiceDate())
                        : BigDecimal.ZERO));
        invoice.setDeliveryTerms(blankNull(request.getDeliveryTerms()));
        invoice.setPaymentMeansCode(blankNull(request.getPaymentMeansCode()));
        // İstisna / özel matrah: invoice_type ISTISNA/IHRACAT ise gerekçe kodu ZORUNLU (GİB).
        String invType = request.getInvoiceType();
        if ("ISTISNA".equals(invType) || "IHRACAT".equals(invType)) {
            String exCode = blankNull(request.getTaxExemptionReasonCode());
            if (exCode == null) {
                throw new BusinessRuleViolationException(
                        "Fatura tipi " + invType + " için istisna/özel matrah gerekçe kodu zorunludur (GİB kod listesi).");
            }
            var reason = taxExemptionReasonRepository.findByCompanyIdAndCode(companyId, exCode)
                    .filter(r -> Boolean.TRUE.equals(r.getIsActive()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Geçersiz/pasif istisna kodu: " + exCode));
            invoice.setTaxExemptionReasonCode(exCode);
            invoice.setTaxExemptionReason(request.getTaxExemptionReason() != null
                    ? request.getTaxExemptionReason() : reason.getName());
        } else {
            invoice.setTaxExemptionReasonCode(null);
            invoice.setTaxExemptionReason(null);
        }
        // e-Arşiv internet satışı alanları (profil EARSIV + site url doldurulmuşsa)
        invoice.setEarsivSiteUrl(blankNull(request.getEarsivSiteUrl()));
        invoice.setEarsivPaymentMethod(blankNull(request.getEarsivPaymentMethod()));
        invoice.setEarsivPaymentAgent(blankNull(request.getEarsivPaymentAgent()));
        invoice.setEarsivPaymentDate(request.getEarsivPaymentDate());
        invoice.setEarsivCarrierVkn(blankNull(request.getEarsivCarrierVkn()));
        invoice.setEarsivCarrierName(blankNull(request.getEarsivCarrierName()));
        invoice.setEarsivShipmentDate(request.getEarsivShipmentDate());
        // Dövizli fatura → fatura tarihindeki TCMB satış kuru snapshot'ı (raporlar TL karşılığı için).
        if (invoice.getCurrency() != null && !"TRY".equals(invoice.getCurrency())) {
            invoice.setExchangeRate(exchangeRateService.buyingRateInTry(companyId, invoice.getCurrency(), request.getInvoiceDate()));
        } else {
            invoice.setExchangeRate(null);
        }

        // bkz. PROGRESS madde 130 (test.md BUG-C-001 / BUG-L-001) - fatura kalemi KDV oranı
        // şirketin KDV Oranları tablosuna göre doğrulanır; geçersiz
        // master-data seçiminin ürettiği null oran da reddedilir (sessiz 0-KDV faturası engellenir).
        orderReferenceValidator.requireExplicitAllowedVatRates(
                companyId,
                request.getItems().stream().map(InvoiceItemDto::getVatRate).collect(java.util.stream.Collectors.toList()));

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal withholdingTotal = BigDecimal.ZERO;
        BigDecimal specialTaxTotal = BigDecimal.ZERO;   // bkz. madde 135 ([TC-VERGI-050]) - ÖTV (net'e katlanır)
        // bkz. PROGRESS madde 143 FAZ 3 - sepet kampanyasının ORANTILI KDV dağıtımı için satır
        // net matrahları ve KDV'leri KDV oranına göre gruplanır (ADIM 3.2).
        java.util.LinkedHashMap<BigDecimal, BigDecimal> netByVatRate = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<BigDecimal, BigDecimal> vatByVatRate = new java.util.LinkedHashMap<>();
        for (InvoiceItemDto itemDto : request.getItems()) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    SCREEN_KEY,
                    Map.of(
                            "product_id", itemDto.getProductId() == null ? "" : itemDto.getProductId(),
                            "quantity", itemDto.getQuantity() == null ? "" : itemDto.getQuantity(),
                            "unit_price", itemDto.getUnitPrice() == null ? "" : itemDto.getUnitPrice()));
            // bkz. test.md ALS-04/ALS-05 (aynı kök neden Satış tarafında da bulundu) - negatif
            // miktar/birim fiyat ÖNCEDEN reddedilmiyordu; PricingCalculator#computeLine sadece
            // aşırı TL iskontosundan doğan negatif NET'i sıfıra kelepçeliyor (bu KORUNUR), ama bu
            // kelepçe negatif miktar/fiyat girişini de sessizce "0,00 tutarlı ama numara almış"
            // bir hayalet fatura satırına çeviriyordu. Girdi kaynağında (burada) açıkça reddedilir.
            if (itemDto.getQuantity() != null && itemDto.getQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException(
                        "Kalem miktarı sıfırdan büyük olmalıdır (ürün id=" + itemDto.getProductId() + ").");
            }
            if (itemDto.getUnitPrice() != null && itemDto.getUnitPrice().signum() < 0) {
                throw new BusinessRuleViolationException(
                        "Birim fiyat negatif olamaz (ürün id=" + itemDto.getProductId() + ").");
            }
            // bkz. PROGRESS madde 155 FAZ 10 — % tavan kaldırıldı; tek kural: net tutar < 0 olamaz.
            salesRuleValidationService.validateMaxDiscount(
                    companyId, itemDto.getDiscount1(), itemDto.getDiscount2(), itemDto.getDiscount3(),
                    itemDto.getDiscountAmount(), itemDto.getQuantity(), itemDto.getUnitPrice(),
                    itemDto.getUnitMultiplier());
            BigDecimal unitMultiplier = itemDto.getUnitMultiplier() == null ? BigDecimal.ONE : itemDto.getUnitMultiplier();

            // bkz. PROGRESS madde 131 (test.md BUG-01 / LOGIC-01) - fiyatın nihai otoritesi
            // backend Pricing Engine'dir. İki mod:
            //  (a) İstemci FAZ 5 snapshot'ını (netUnitPrice / pricingSnapshot) taşıdıysa → o
            //      dondurulmuş (RULE-002) snapshot KORUNUR, ama priceLine yine de yetki/gerekçe
            //      kontrolünü yapar (sözleşme/liste sapması veya min fiyat altı → 409).
            //  (b) İstemci yalnız unitPrice gönderdiyse (snapshot YOK) → sunucu motoru fiyatı VE
            //      snapshot'ı üretir (RULE-001; eski BUG-01: istemci fiyatı körü körüne kabul).
            boolean clientCarriedSnapshot = itemDto.getNetUnitPrice() != null || itemDto.getPricingSnapshot() != null;
            com.serp.service.pricing.PricingOverrideService.LinePricing lp = documentPricingService.priceLine(
                    com.serp.service.pricing.DocumentPricingService.Request
                            .of(companyId, CurrentUser.get().userId(), "SALES_INVOICE",
                                    com.serp.domain.pricing.PricingEnums.PriceType.SALES)
                            .party("CUSTOMER", customerId)
                            .date(request.getInvoiceDate())
                            .currency(invoice.getCurrency())
                            .line(null, null, itemDto.getProductId(), itemDto.getQuantity(),
                                    Boolean.TRUE.equals(itemDto.getIsSecondaryUnit()) ? itemDto.getUnit() : null)
                            .client(itemDto.getUnitPrice(), itemDto.getOverrideReason(),
                                    Boolean.TRUE.equals(itemDto.getIsPriceOverridden())));
            boolean serverPriced = !clientCarriedSnapshot && lp.resolved && lp.finalUnitPrice != null;
            // bkz. PROGRESS madde 155 FAZ 8 — split-iskonto modeli: motor anlaşma YÜZDE iskontosu
            // çözdüyse birim fiyat LİSTE fiyatı kalır, iskontolar İSK 1/2/3 %'ye yazılır (gömülmez).
            boolean serverSplit = serverPriced && lp.hasEngineDiscounts();
            BigDecimal effectiveUnitPrice = serverSplit ? lp.baseUnitPrice
                    : (serverPriced ? lp.finalUnitPrice : itemDto.getUnitPrice());
            BigDecimal effDiscount1 = serverSplit ? zeroIfNull(lp.discountRate1) : itemDto.getDiscount1();
            BigDecimal effDiscount2 = serverSplit ? zeroIfNull(lp.discountRate2) : itemDto.getDiscount2();
            BigDecimal effDiscount3 = serverSplit ? zeroIfNull(lp.discountRate3) : itemDto.getDiscount3();

            // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı (catch-weight) kalemde
            // satır tutarı FİİLİ AĞIRLIK × birim fiyat üzerinden hesaplanır (birim fiyat = kg fiyatı);
            // quantity parça adedi olarak korunur, çarpan 1 alınır.
            boolean catchWeightLine = itemDto.getCatchWeight() != null && itemDto.getCatchWeight().signum() > 0;
            BigDecimal pricingQty = catchWeightLine ? itemDto.getCatchWeight() : itemDto.getQuantity();
            BigDecimal pricingMultiplier = catchWeightLine ? BigDecimal.ONE : unitMultiplier;

            LineTotals totals = PricingCalculator.computeLine(
                    pricingQty, effectiveUnitPrice, effDiscount1, effDiscount2,
                    effDiscount3, itemDto.getDiscount4(),
                    itemDto.getDiscountAmount(), itemDto.getVatRate(), pricingMultiplier);

            // bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV/ÖİV: net üzerinden hesaplanır, KDV
            // matrahına DAHİL edilir (KDV = (net + ÖTV) × oran). Ürün kartı ÖTV alanlarından gelir.
            BigDecimal lineSpecialTax = BigDecimal.ZERO;
            String lineSpecialTaxCode = null;
            if (itemDto.getProductId() != null) {
                var prodForTax = productRepository.findById(itemDto.getProductId()).orElse(null);
                if (prodForTax != null && Boolean.TRUE.equals(prodForTax.getIsSpecialTaxLiable())) {
                    BigDecimal baseQty = pricingQty.multiply(pricingMultiplier);
                    lineSpecialTax = com.serp.service.SpecialTaxCalculator.lineSpecialTax(
                            totals.net(), baseQty, prodForTax.getSpecialTaxRate(), prodForTax.getSpecialTaxFixedAmount());
                    // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - kalemin HANGİ tanımdan geldiği
                    // (tanım-bazlı hesap kırılımı için, bkz. InvoiceItem.specialTaxCode).
                    lineSpecialTaxCode = prodForTax.getSpecialTaxCode();
                }
            }
            BigDecimal effVat = lineSpecialTax.signum() > 0
                    ? com.serp.service.SpecialTaxCalculator.vatOnNetPlusSpecial(totals.net(), lineSpecialTax, itemDto.getVatRate())
                    : totals.vat();
            BigDecimal effLineBase = totals.net().add(lineSpecialTax);   // KDV matrahı (net + ÖTV)
            BigDecimal effGrand = effLineBase.add(effVat);

            // bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - KDV kısmi tevkifatı: kalem tevkifat
            // kodu (istemci veya ürün varsayılanı) → kesir → tevkif edilen KDV (alt sınır kontrollü).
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
                BigDecimal lowerLimit = legalRateService.decimal(companyId, "VERGI_TEVKIFAT_ALT_SINIR", request.getInvoiceDate());
                withheldVat = com.serp.service.WithholdingCalculator.withheldVat(
                        effVat, effGrand, whNum, whDen, lowerLimit);
            } else {
                whCode = null;
            }

            InvoiceItem item = new InvoiceItem();
            item.setProductId(itemDto.getProductId());
            item.setQuantity(itemDto.getQuantity());
            item.setUnitPrice(effectiveUnitPrice);
            // bkz. "İADE FATURALARI STOK HAREKETLERİ..." master prompt bölüm 2 - satış ANINDAKİ
            // ürün maliyeti (Product.purchasePrice) snapshot'ı, satış iadesi STMM ters kaydı için.
            item.setUnitCost(itemDto.getProductId() == null
                    ? null
                    : productRepository.findById(itemDto.getProductId()).map(com.serp.domain.inventory.Product::getPurchasePrice).orElse(null));
            item.setDiscount1(effDiscount1);
            item.setDiscount2(effDiscount2);
            item.setDiscount3(effDiscount3);
            item.setDiscount4(itemDto.getDiscount4());
            item.setDiscountAmount(itemDto.getDiscountAmount());
            item.setVatRate(itemDto.getVatRate());
            // bkz. KDV Oranı kararı (kullanıcı onayı) - vatRateId SADECE izleme amaçlı, yukarıdaki
            // satırı (ve bu satırdan ÖNCE zaten yapılmış toplam hesaplamalarını) ASLA etkilemez;
            // hesaplama daima itemDto.getVatRate() sayısal değerinden gelir.
            var vatRateItem = masterDataLinkResolver.resolveNumeric(companyId, "VAT_RATE", itemDto.getVatRateId(), itemDto.getVatRate());
            item.setVatRateId(vatRateItem != null ? vatRateItem.getId() : null);
            item.setWithholdingRate(itemDto.getWithholdingRate());
            item.setWithholdingCode(whCode);
            item.setWithholdingNumerator(whNum);
            item.setWithholdingDenominator(whDen);
            item.setWithholdingTaxAmount(withheldVat);
            // bkz. PROGRESS madde 132 FAZ A - kalem istisna kodu / GTİP / menşe (istemci veya ürün varsayılanı).
            item.setTaxExemptionReasonCode(blankNull(itemDto.getTaxExemptionReasonCode()) != null
                    ? itemDto.getTaxExemptionReasonCode().trim()
                    : ("ISTISNA".equals(request.getInvoiceType()) || "IHRACAT".equals(request.getInvoiceType())
                            ? invoice.getTaxExemptionReasonCode() : null));
            item.setGtipCode(blankNull(itemDto.getGtipCode()) != null ? itemDto.getGtipCode().trim()
                    : (itemDto.getProductId() == null ? null
                       : productRepository.findById(itemDto.getProductId())
                               .map(com.serp.domain.inventory.Product::getGtipCode).orElse(null)));
            item.setOriginCountry(blankNull(itemDto.getOriginCountry()) != null ? itemDto.getOriginCountry().trim()
                    : (itemDto.getProductId() == null ? null
                       : productRepository.findById(itemDto.getProductId())
                               .map(com.serp.domain.inventory.Product::getOriginCountry).orElse(null)));
            // bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - çıkışta seçilen lot (boşsa onayda FEFO).
            item.setLotNo(blankNull(itemDto.getLotNo()));
            item.setSerialNo(blankNull(itemDto.getSerialNo()));
            // bkz. PROGRESS madde 184 - kit/BOM bileşen seçimi + kit-dışı çoklu-seri; create()/
            // update() anında JSON/CSV olarak kalemin üzerine yazılır, approve() bunu okur.
            item.setComponentSerialSelectionsJson(kitComponentService.serializeSelections(itemDto.getComponentSerialSelections()));
            item.setSerialNumbers(itemDto.getSerialNumbers() == null || itemDto.getSerialNumbers().isEmpty()
                    ? null : String.join(",", itemDto.getSerialNumbers()));
            item.setLineNote(blankNull(itemDto.getLineNote())); // bkz. PROGRESS madde 155 FAZ 4
            item.setUnitMultiplier(unitMultiplier);
            item.setUnitCode(blankNull(itemDto.getUnitCode()));
            item.setCatchWeight(itemDto.getCatchWeight());
            item.setIsSecondaryUnit(Boolean.TRUE.equals(itemDto.getIsSecondaryUnit()));
            item.setSpecialTaxAmount(lineSpecialTax);
            item.setSpecialTaxCode(lineSpecialTaxCode);
            item.setLineTotal(effGrand);
            // bkz. PROGRESS madde 126 FAZ 5 (spec §5) - Pricing Engine snapshot alanları istemciden
            // aktarılır (fiyat hesabının TEK OTORİTESİ backend engine'dir - RULE-001; istemci yalnızca
            // /api/v1/pricing/calculate sonucunu taşır). RULE-002: bu alanlar yalnızca DRAFT create/
            // update'te yazılır, onay sonrası dokunulmaz (mevcut update DRAFT-only kuralı).
            // Motor çözebildiyse snapshot alanları SUNUCUDAN yazılır (RULE-001); çözemediyse
            // istemcinin taşıdığı /calculate sonucu korunur (geriye dönük uyum).
            item.setBaseUnitPrice(serverPriced ? lp.baseUnitPrice : itemDto.getBaseUnitPrice());
            item.setNetUnitPrice(serverPriced ? effectiveUnitPrice : itemDto.getNetUnitPrice());
            item.setPricingCurrency(serverPriced && lp.pricingCurrency != null ? lp.pricingCurrency : itemDto.getPricingCurrency());
            item.setExchangeRate(serverPriced && lp.exchangeRate != null ? lp.exchangeRate : itemDto.getExchangeRate());
            item.setPriceSourceType(serverPriced ? lp.priceSourceType : itemDto.getPriceSourceType());
            item.setPriceSourceId(serverPriced ? lp.priceSourceId : itemDto.getPriceSourceId());
            item.setPriceRuleId(serverPriced ? lp.priceRuleId : itemDto.getPriceRuleId());
            item.setAgreementId(serverPriced ? lp.agreementId : itemDto.getAgreementId());
            item.setAgreementVersion(serverPriced ? lp.agreementVersion : itemDto.getAgreementVersion());
            item.setIsPriceOverridden(serverPriced ? lp.overridden : Boolean.TRUE.equals(itemDto.getIsPriceOverridden()));
            item.setOverrideReason(itemDto.getOverrideReason());
            // bkz. PROGRESS madde 126 FAZ 6 - override işaretliyse iz kaydını yapan kullanıcı
            // sunucudan (JWT) alınır; istemcinin gönderdiği override_user_id'ye güvenilmez.
            item.setOverrideUserId((serverPriced ? lp.overridden : Boolean.TRUE.equals(itemDto.getIsPriceOverridden()))
                    ? CurrentUser.get().userId()
                    : itemDto.getOverrideUserId());
            item.setPricingSnapshot(serverPriced && lp.pricingSnapshot != null ? lp.pricingSnapshot : itemDto.getPricingSnapshot());
            // bkz. PROGRESS madde 143 - Kampanya (additive - "Fiyat ve İndirimler" ek katmanı).
            item.setAppliedCampaignId(serverPriced ? lp.appliedCampaignId : itemDto.getAppliedCampaignId());
            item.setIsPromotionalGift(Boolean.TRUE.equals(itemDto.getIsPromotionalGift()));
            // bkz. PROGRESS madde 173 - "Konsinye Sat" akışı bu bayrağı önceden doldurulmuş
            // fatura taslağında işaretli gönderir; SalesInvoiceService#approve bunu görüp depo
            // stoğu yerine ConsignmentBalance'ı kapatır.
            item.setIsConsignmentSettlement(Boolean.TRUE.equals(itemDto.getIsConsignmentSettlement()));
            // bkz. test.md SAT-01 - update() her seferinde invoice.getItems().clear() edip bu
            // döngüyle yeniden kurduğu için, kaynak-belge FK'leri (irsaliye/sipariş kalemi)
            // buraya kopyalanmazsa taslak faturayı bir kez düzenleyip kaydetmek (PUT) bu izi
            // SESSİZCE siliyordu - aynı irsaliye/sipariş bir daha faturalanabilir hale geliyordu.
            item.setSourceDespatchId(itemDto.getSourceDespatchId());
            item.setSourceOrderItemId(itemDto.getSourceOrderItemId());
            item.setSourceDeliveryNoteItemId(itemDto.getSourceDeliveryNoteItemId());
            item.setInvoice(invoice);
            invoice.getItems().add(item);
            net = net.add(totals.net()).add(lineSpecialTax);
            vat = vat.add(effVat);
            specialTaxTotal = specialTaxTotal.add(lineSpecialTax);
            withholdingTotal = withholdingTotal.add(withheldVat);
            if (!Boolean.TRUE.equals(item.getIsPromotionalGift())) {
                BigDecimal vr = itemDto.getVatRate() == null ? BigDecimal.ZERO : itemDto.getVatRate();
                netByVatRate.merge(vr, totals.net(), BigDecimal::add);
                vatByVatRate.merge(vr, effVat, BigDecimal::add);
            }
        }
        // bkz. PROGRESS madde 132 FAZ A ([TC-FIYAT-002]) - belge (dip) iskontosu: matrahı ve
        // KDV'yi orantılı azaltır (KDV Genel Uygulama Tebliği: belge düzeyi AllowanceCharge).
        BigDecimal headerDisc = invoice.getHeaderDiscountAmount() == null
                ? BigDecimal.ZERO : invoice.getHeaderDiscountAmount();
        if (headerDisc.signum() > 0 && net.signum() > 0) {
            if (headerDisc.compareTo(net) > 0) {
                throw new BusinessRuleViolationException("Belge geneli iskonto, matrah toplamını aşamaz.");
            }
            BigDecimal ratio = net.subtract(headerDisc).divide(net, 8, java.math.RoundingMode.HALF_UP);
            vat = vat.multiply(ratio).setScale(2, java.math.RoundingMode.HALF_UP);
            net = net.subtract(headerDisc);
            netByVatRate.replaceAll((k, v) -> v.multiply(ratio).setScale(2, java.math.RoundingMode.HALF_UP));
            vatByVatRate.replaceAll((k, v) -> v.multiply(ratio).setScale(2, java.math.RoundingMode.HALF_UP));
        }

        // bkz. PROGRESS madde 143 FAZ 3 - sepet (BASKET) kampanyası: dip iskonto SONRASI belge net
        // matrahı eşiği geçen aktif BASKET kampanyası çözülür; indirim KDV gruplarına ORANTILI
        // dağıtılır (ADIM 3.2) ve fatura başlığına yazılır ("Sepet Kampanya İndirimi" satırı).
        BigDecimal basketCampaignDiscount = BigDecimal.ZERO;
        invoice.setBasketCampaignId(null);
        invoice.setBasketCampaignDiscountAmount(BigDecimal.ZERO);
        var basketOpt = campaignEngine.resolveBasketCampaign(companyId, customerId, netByVatRate);
        if (basketOpt.isPresent()) {
            var basket = basketOpt.get();
            for (Map.Entry<BigDecimal, BigDecimal> e : basket.discountByVatRate().entrySet()) {
                BigDecimal bucketNet = netByVatRate.getOrDefault(e.getKey(), BigDecimal.ZERO);
                BigDecimal bucketVat = vatByVatRate.getOrDefault(e.getKey(), BigDecimal.ZERO);
                BigDecimal share = e.getValue();
                if (share == null || share.signum() <= 0 || bucketNet.signum() <= 0) {
                    continue;
                }
                BigDecimal vatShare = bucketVat.multiply(share)
                        .divide(bucketNet, 2, java.math.RoundingMode.HALF_UP);
                net = net.subtract(share);
                vat = vat.subtract(vatShare);
                basketCampaignDiscount = basketCampaignDiscount.add(share);
            }
            if (basketCampaignDiscount.signum() > 0) {
                invoice.setBasketCampaignId(basket.campaignId());
                invoice.setBasketCampaignDiscountAmount(basketCampaignDiscount);
            }
        }

        // bkz. PROGRESS madde 135 ([TC-VERGI-052]) - konaklama vergisi (%2): konaklama hizmet bedeli
        // (KDV hariç, ÖTV hariç) üzerinden; KDV matrahına DAHİL DEĞİL, net toplama eklenir.
        BigDecimal accRate = invoice.getAccommodationTaxRate() != null && invoice.getAccommodationTaxRate().signum() > 0
                ? invoice.getAccommodationTaxRate()
                : BigDecimal.ZERO;
        BigDecimal accAmount = BigDecimal.ZERO;
        if (accRate.signum() > 0) {
            accAmount = com.serp.service.SpecialTaxCalculator.accommodationTax(net.subtract(specialTaxTotal), accRate);
            net = net.add(accAmount);
        }
        invoice.setAccommodationTaxRate(accRate);
        invoice.setAccommodationTaxAmount(accAmount);
        invoice.setSpecialTaxTotal(specialTaxTotal);
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));
        invoice.setWithholdingTaxTotal(withholdingTotal);

        salesRuleValidationService.validateRiskLimit(companyId, request.getCustomerId(), invoice.getGrandTotal());
        salesRuleValidationService.validateOverduePolicy(companyId, request.getCustomerId());

        return invoice;
    }

    private static String blankNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static java.math.BigDecimal zeroIfNull(java.math.BigDecimal v) {
        return v == null ? java.math.BigDecimal.ZERO : v;
    }

    /** bkz. GÖREV bölüm 11 (madde 63) - "Taslak" durumundaki bir faturayı "Onay Bekliyor"a
     * taşır; HİÇBİR iş/stok/cari etkisi yoktur (yalnızca statü geçişi). */
    @PostMapping("/{id}/submit-for-approval")
    @Transactional
    public ResponseEntity<InvoiceDto> submitForApproval(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return invoiceRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(i -> companyId.equals(i.getCompanyId()))
                .map(invoice -> {
                    if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
                        throw new BusinessRuleViolationException("Yalnızca Taslak durumundaki fatura onaya gönderilebilir: id=" + id);
                    }
                    validateHeaderForApproval(invoice, companyId);
                    invoice.setStatus(com.serp.domain.common.DocumentStatus.PENDING_APPROVAL);
                    return ResponseEntity.ok(invoiceMapper.toDto(invoiceRepository.save(invoice)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 11 - "Onay Bekliyor" durumundaki bir faturayı gerekçeyle Taslak'a
     * geri döndürür (henüz hiçbir iş/stok/cari etkisi işlenmediğinden geri alınacak bir şey
     * yoktur - {@code approve()}'un tersine bu YALNIZCA bir statü geçişidir). */
    @PostMapping("/{id}/reject-approval")
    @Transactional
    public ResponseEntity<InvoiceDto> rejectApproval(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        String reason = body == null ? null : body.get("reason");
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("Red gerekçesi zorunludur");
        }
        return invoiceRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(i -> companyId.equals(i.getCompanyId()))
                .map(invoice -> {
                    if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.PENDING_APPROVAL) {
                        throw new BusinessRuleViolationException("Yalnızca Onay Bekliyor durumundaki fatura reddedilebilir: id=" + id);
                    }
                    invoice.setStatus(com.serp.domain.common.DocumentStatus.DRAFT);
                    invoice.setApprovalRejectionReason(reason);
                    return ResponseEntity.ok(invoiceMapper.toDto(invoiceRepository.save(invoice)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 7.B.1 (madde 46) - "Onayla &amp; GİB'e Gönder": DRAFT/PENDING_APPROVAL
     * -> APPROVED, efaturaStatus NONE -> PENDING (Yevmiye Fişi HENÜZ kesilmez, bkz. confirmEfatura). */
    @PostMapping("/{id}/approve")
    @Transactional
    public ResponseEntity<InvoiceDto> approve(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        // bkz. PROGRESS madde 124 bölüm 2 - tek adımlı (DRAFT -> APPROVED, geriye dönük uyum) yolda
        // da zorunlu-alan kontrolü uygulanır; siparişten dönüştürülmüş eksik taslak onaylanamaz.
        invoiceRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(i -> companyId.equals(i.getCompanyId()))
                .filter(i -> i.getStatus() == com.serp.domain.common.DocumentStatus.DRAFT)
                .ifPresent(i -> validateHeaderForApproval(i, companyId));
        Invoice approved = salesInvoiceService.approve(id, CurrentUser.get().userId());
        var response = ResponseEntity.ok();
        // Negatif stok politikası WARN_AND_ALLOW iken onay engellenmez ama kullanıcı sessizce eksiye düşmesin: X-SERP-Warning başlığı.
        String negative = approved.getItems().stream()
                .filter(it -> !Boolean.TRUE.equals(it.getIsConsignmentSettlement()) && it.getProductId() != null)
                .map(it -> productRepository.findById(it.getProductId()).orElse(null))
                .filter(p -> p != null && p.getCurrentStock() != null && p.getCurrentStock().signum() < 0)
                .map(p -> p.getProductName() + " (stok: " + p.getCurrentStock().stripTrailingZeros().toPlainString() + ")")
                .distinct().collect(java.util.stream.Collectors.joining(", "));
        if (!negative.isEmpty()) {
            response.header("X-SERP-Warning", java.net.URLEncoder.encode("Stok eksiye düştü: " + negative, java.nio.charset.StandardCharsets.UTF_8));
        }
        return response.body(invoiceMapper.toDto(approved));
    }

    /** bkz. PROGRESS madde 124 bölüm 2 - Taslak DIŞINA çıkan HER fatura (nasıl oluşmuş olursa
     * olsun - manuel, siparişten dönüşüm, çoklu-sipariş birleştirme) aynı {@code field_definitions}
     * zorunlu-alan kontrolünden geçer. `create()`'teki AYNI anahtar seti, kaynak bu kez kaydedilmiş
     * {@link Invoice} entity'sidir. */
    private void validateHeaderForApproval(Invoice invoice, Long companyId) {
        Map<String, Object> headerValues = new java.util.HashMap<>();
        headerValues.put("customer_id", invoice.getCustomerId() == null ? "" : invoice.getCustomerId());
        headerValues.put("payment_type", invoice.getPaymentType() == null ? "" : invoice.getPaymentType().name());
        headerValues.put("tasiyici_firma", invoice.getCarrierCompany() == null ? "" : invoice.getCarrierCompany());
        headerValues.put("surucu_adi", invoice.getDriverName() == null ? "" : invoice.getDriverName());
        headerValues.put("arac_plakasi", invoice.getVehiclePlate() == null ? "" : invoice.getVehiclePlate());
        headerValues.put("invoice_profile", invoice.getInvoiceProfile() == null ? "" : invoice.getInvoiceProfile());
        headerValues.put("invoice_type", invoice.getInvoiceType() == null ? "" : invoice.getInvoiceType());
        headerValues.put("waybill_number", invoice.getWaybillNumber() == null ? "" : invoice.getWaybillNumber());
        headerValues.put("order_number", invoice.getOrderNumber() == null ? "" : invoice.getOrderNumber());
        headerValues.put("contract_number", invoice.getContractNumber() == null ? "" : invoice.getContractNumber());
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, headerValues);
    }

    /** bkz. GÖREV bölüm 11 (madde 63) - "Onaylandı/Gönderime Hazır" -&gt; "GİB Onayı Bekleniyor". */
    @PostMapping("/{id}/send-to-gib")
    public ResponseEntity<InvoiceDto> sendToGib(@PathVariable Long id) {
        Invoice sent = salesInvoiceService.sendToGib(id, CurrentUser.get().userId());
        return ResponseEntity.ok(invoiceMapper.toDto(sent));
    }

    /** bkz. GÖREV bölüm 7.B.2/7.B.3 (madde 46) - Giden e-Faturalar listesindeki "Onaylandı"
     * entegratör simülasyon butonu: efaturaStatus PENDING -> CONFIRMED, Yevmiye Fişi kesilir. */
    /** bkz. SalesInvoiceService#sorgula javadoc'u - E-Dönüşüm master promptu bölüm 3/4. */
    @PostMapping("/{id}/sorgula")
    public ResponseEntity<InvoiceDto> sorgula(@PathVariable Long id) {
        Invoice result = salesInvoiceService.sorgula(id, CurrentUser.get().userId());
        return ResponseEntity.ok(enrich(invoiceMapper.toDto(result)));
    }

    @PostMapping("/{id}/efatura/confirm")
    public ResponseEntity<InvoiceDto> confirmEfatura(@PathVariable Long id) {
        Invoice confirmed = salesInvoiceService.confirmEfatura(id, CurrentUser.get().userId());
        return ResponseEntity.ok(invoiceMapper.toDto(confirmed));
    }

    /** bkz. GÖREV bölüm 7.B.2/7.B.3 (madde 46) - "Reddedildi" simülasyon butonu: efaturaStatus
     * PENDING -> REJECTED, is onayinin stok/cari/tahsilat etkisi ters kayitla geri alinir,
     * fatura DRAFT'a (Taslak) doner - Yevmiye Fisi hic kesilmedigi icin storno GEREKMEZ. */
    @PostMapping("/{id}/efatura/reject")
    public ResponseEntity<InvoiceDto> rejectEfatura(@PathVariable Long id) {
        Invoice rejected = salesInvoiceService.rejectEfatura(id, CurrentUser.get().userId());
        return ResponseEntity.ok(invoiceMapper.toDto(rejected));
    }

    /** bkz. PROGRESS.md madde 39 - "GiB Iptal/Itiraz Isle": yalnizca APPROVED+CONFIRMED fatura
     * icin, ters kayitla (storno Yevmiye Fisi, bkz. GÖREV bölüm 7.B.3). */
    @PostMapping("/{id}/cancel")
    public ResponseEntity<InvoiceDto> cancel(@PathVariable Long id) {
        Invoice cancelled = salesInvoiceService.cancelApproved(id, CurrentUser.get().userId());
        return ResponseEntity.ok(invoiceMapper.toDto(cancelled));
    }

    /** bkz. GÖREV bölüm 11 (madde 63) - "Onaylandı/Gönderime Hazır" durumundaki (GİB'e HENÜZ
     * gönderilmemiş) bir faturanın doğrudan iptali. */
    @PostMapping("/{id}/cancel-before-gib")
    public ResponseEntity<InvoiceDto> cancelBeforeGibSend(@PathVariable Long id) {
        Invoice cancelled = salesInvoiceService.cancelBeforeGibSend(id, CurrentUser.get().userId());
        return ResponseEntity.ok(invoiceMapper.toDto(cancelled));
    }

    /** bkz. PROGRESS.md madde 39 - Taslak durumundaki fatura hicbir stok/muhasebe hareketi
     * yaratmadigindan (bkz. approve()) sadece DRAFT icin izinlidir; hard delete degil, is_deleted. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Invoice invoice = invoiceRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + id));
        if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura silinebilir: id=" + id);
        }
        // bkz. PROGRESS madde 162 FAZ 2 - bilinen bug düzeltmesi: taslak fatura silindiğinde
        // bağlı İrsaliye/Sipariş bağlantıları eskiden hiç geri alınmıyordu, bağlı İrsaliye
        // kalıcı olarak INVOICED'te sıkışıyordu (bkz. AUDIT_REPORT.md bulgu 1.2'nin TASLAK-silme
        // varyantı - cancelApproved/rejectEfatura zaten bunu yapıyordu, yalnızca bu uç eksikti).
        deliveryNoteInvoiceLinkService.revertAll(invoice);
        orderInvoiceLinkService.revertAll(invoice);
        invoice.setIsDeleted(true);
        invoiceRepository.save(invoice);
        return ResponseEntity.noContent().build();
    }
}
