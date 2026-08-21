package com.serp.web;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.InvoiceRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberingService;
import com.serp.service.PricingCalculator;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.SalesInvoiceService;
import com.serp.service.SalesRuleValidationService;
import com.serp.service.SystemParameterService;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import com.serp.web.mapper.InvoiceMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS1.3 (Satis Faturasi Olusturma). */
@RestController
@RequestMapping("/api/sales/invoices")
public class SalesInvoiceController {

    private static final String SCREEN_KEY = "sales.invoices.form";

    private final InvoiceRepository invoiceRepository;
    private final SalesInvoiceService salesInvoiceService;
    private final InvoiceMapper invoiceMapper;
    private final SalesRuleValidationService salesRuleValidationService;
    private final DocumentNumberingService documentNumberingService;
    private final DomainEventDispatcher domainEventDispatcher;
    private final SystemParameterService systemParameterService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;

    public SalesInvoiceController(
            InvoiceRepository invoiceRepository,
            SalesInvoiceService salesInvoiceService,
            InvoiceMapper invoiceMapper,
            SalesRuleValidationService salesRuleValidationService,
            DocumentNumberingService documentNumberingService,
            DomainEventDispatcher domainEventDispatcher,
            SystemParameterService systemParameterService,
            FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.invoiceRepository = invoiceRepository;
        this.salesInvoiceService = salesInvoiceService;
        this.invoiceMapper = invoiceMapper;
        this.salesRuleValidationService = salesRuleValidationService;
        this.documentNumberingService = documentNumberingService;
        this.domainEventDispatcher = domainEventDispatcher;
        this.systemParameterService = systemParameterService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<InvoiceDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return invoiceRepository.findAll().stream()
                .filter(i -> companyId.equals(i.getCompanyId()) && !Boolean.TRUE.equals(i.getIsDeleted()))
                .map(invoiceMapper::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<InvoiceDto> get(@PathVariable Long id) {
        return invoiceRepository.findById(id).map(i -> ResponseEntity.ok(invoiceMapper.toDto(i))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public InvoiceDto create(@RequestBody InvoiceDto request) {
        Long companyId = CurrentUser.get().companyId();

        Invoice invoice = new Invoice();
        invoice.setCompanyId(companyId);
        invoice.setInvoiceNumber(
                request.getInvoiceNumber() != null
                        ? request.getInvoiceNumber()
                        : documentNumberingService.generate(
                                companyId, "SALES_INV_NUMBERING_FORMAT", "FAT", invoiceRepository.count() + 1));
        invoice.setCreatedAt(LocalDateTime.now());
        Invoice saved = invoiceRepository.save(applyRequestToInvoice(invoice, request, companyId));

        domainEventDispatcher.publish(DomainEvent.of(
                DomainEventType.INVOICE_CREATED,
                companyId,
                Map.of(
                        "invoiceId", saved.getId(),
                        "invoiceNumber", saved.getInvoiceNumber(),
                        "grandTotal", saved.getGrandTotal())));

        return invoiceMapper.toDto(saved);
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
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadi: id=" + id));
        if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura duzenlenebilir: id=" + id);
        }
        invoice.getItems().clear();
        Invoice saved = invoiceRepository.save(applyRequestToInvoice(invoice, request, companyId));
        return invoiceMapper.toDto(saved);
    }

    private Invoice applyRequestToInvoice(Invoice invoice, InvoiceDto request, Long companyId) {
        DocumentSource source = request.getSource() == null ? DocumentSource.STANDARD : DocumentSource.valueOf(request.getSource());
        Long customerId = request.getCustomerId();
        // Nihai Tuketici (perakende): POS disinda da, "retailCustomer" isaretliyken musteri
        // secilmemesi gecerlidir - SALES_DEFAULT_RETAIL_TCKN ile eslesen ayni varsayilan-cari
        // mekanizmasi (POS_DEFAULT_CUSTOMER_ID) kullanilir (bkz. PROGRESS.md madde 31, madde 4.4 -
        // Faz 1 altyapi kapsaminda invoice seviyesinde ayri bir TCKN alani yok).
        boolean retailCustomer = Boolean.TRUE.equals(request.getRetailCustomer());
        if (customerId == null && (source == DocumentSource.POS || retailCustomer)) {
            customerId = systemParameterService.getLong(companyId, "POS_DEFAULT_CUSTOMER_ID");
            if (customerId == null) {
                throw new BusinessRuleViolationException(
                        "POS/nihai tuketici satisi icin musteri secilmedi ve POS_DEFAULT_CUSTOMER_ID parametresi tanimli degil."
                                + " Satis Kurulumu ekranindan varsayilan cari atayin ya da satista musteri secin.");
            }
        }

        // field_definitions dogrulamasi POS'un/Nihai Tuketici'nin otomatik cozdugu customerId ile
        // yapilir - aksi halde musteri secilmeden yapilan gecerli bir satis sahte "Musteri
        // zorunludur" hatasi alirdi.
        Map<String, Object> headerValues = new java.util.HashMap<>();
        headerValues.put("customer_id", customerId == null ? "" : customerId);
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
        invoice.setDueDate(request.getDueDate());
        invoice.setPaymentType(request.getPaymentType() == null ? null : PaymentType.valueOf(request.getPaymentType()));
        invoice.setSource(source);
        invoice.setCarrierCompany(request.getCarrierCompany());
        invoice.setDriverName(request.getDriverName());
        invoice.setVehiclePlate(request.getVehiclePlate());
        invoice.setInvoiceProfile(request.getInvoiceProfile());
        invoice.setInvoiceType(request.getInvoiceType());
        invoice.setWaybillNumber(request.getWaybillNumber());
        invoice.setOrderNumber(request.getOrderNumber());
        invoice.setContractNumber(request.getContractNumber());
        invoice.setBillingAddressId(request.getBillingAddressId());
        invoice.setCurrency(request.getCurrency() == null ? "TRY" : request.getCurrency());
        invoice.setNotes(request.getNotes());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (InvoiceItemDto itemDto : request.getItems()) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    SCREEN_KEY,
                    Map.of(
                            "product_id", itemDto.getProductId() == null ? "" : itemDto.getProductId(),
                            "quantity", itemDto.getQuantity() == null ? "" : itemDto.getQuantity(),
                            "unit_price", itemDto.getUnitPrice() == null ? "" : itemDto.getUnitPrice()));
            salesRuleValidationService.validateMaxDiscount(companyId, itemDto.getDiscount1(), itemDto.getDiscount2());
            BigDecimal unitMultiplier = itemDto.getUnitMultiplier() == null ? BigDecimal.ONE : itemDto.getUnitMultiplier();
            LineTotals totals = PricingCalculator.computeLine(
                    itemDto.getQuantity(), itemDto.getUnitPrice(), itemDto.getDiscount1(), itemDto.getDiscount2(),
                    itemDto.getDiscountAmount(), itemDto.getVatRate(), unitMultiplier);
            InvoiceItem item = new InvoiceItem();
            item.setProductId(itemDto.getProductId());
            item.setQuantity(itemDto.getQuantity());
            item.setUnitPrice(itemDto.getUnitPrice());
            item.setDiscount1(itemDto.getDiscount1());
            item.setDiscount2(itemDto.getDiscount2());
            item.setDiscountAmount(itemDto.getDiscountAmount());
            item.setVatRate(itemDto.getVatRate());
            item.setWithholdingRate(itemDto.getWithholdingRate());
            item.setUnitMultiplier(unitMultiplier);
            item.setIsSecondaryUnit(Boolean.TRUE.equals(itemDto.getIsSecondaryUnit()));
            item.setLineTotal(totals.grand());
            item.setInvoice(invoice);
            invoice.getItems().add(item);
            net = net.add(totals.net());
            vat = vat.add(totals.vat());
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        salesRuleValidationService.validateRiskLimit(companyId, request.getCustomerId(), invoice.getGrandTotal());
        salesRuleValidationService.validateOverduePolicy(companyId, request.getCustomerId());

        return invoice;
    }

    /** bkz. GÖREV bölüm 7.B.1 (madde 46) - "Onayla &amp; GİB'e Gönder": DRAFT -> APPROVED,
     * efaturaStatus NONE -> PENDING (Yevmiye Fişi HENÜZ kesilmez, bkz. confirmEfatura). */
    @PostMapping("/{id}/approve")
    public ResponseEntity<InvoiceDto> approve(@PathVariable Long id) {
        Invoice approved = salesInvoiceService.approve(id, CurrentUser.get().userId());
        return ResponseEntity.ok(invoiceMapper.toDto(approved));
    }

    /** bkz. GÖREV bölüm 7.B.2/7.B.3 (madde 46) - Giden e-Faturalar listesindeki "Onaylandı"
     * entegratör simülasyon butonu: efaturaStatus PENDING -> CONFIRMED, Yevmiye Fişi kesilir. */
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

    /** bkz. PROGRESS.md madde 39 - Taslak durumundaki fatura hicbir stok/muhasebe hareketi
     * yaratmadigindan (bkz. approve()) sadece DRAFT icin izinlidir; hard delete degil, is_deleted. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Invoice invoice = invoiceRepository
                .findById(id)
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadi: id=" + id));
        if (invoice.getStatus() != com.serp.domain.common.DocumentStatus.DRAFT) {
            throw new IllegalStateException("Sadece DRAFT durumundaki fatura silinebilir: id=" + id);
        }
        invoice.setIsDeleted(true);
        invoiceRepository.save(invoice);
        return ResponseEntity.noContent().build();
    }
}
