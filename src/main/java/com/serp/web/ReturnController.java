package com.serp.web;

import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberingService;
import com.serp.service.NumeratorService;
import com.serp.service.PricingCalculator;
import com.serp.service.PricingCalculator.LineTotals;
import com.serp.service.ReturnService;
import com.serp.web.dto.CreditNoteDto;
import com.serp.web.dto.CreditNoteItemDto;
import com.serp.web.dto.ReturnPrefillDto;
import com.serp.web.dto.ReturnPrefillItemDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. serp-spec.md SS1.13 (Satis Iadesi) ve SS2.8 (Satin Alma Iadesi), SS15 madde 4d.
 *
 * <p>"ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4) - YENİ `GET /prefill`
 * (İade Oluşturma ekranının Otomatik Veri Yükleme'si için) ve `create()`e eklenen: (a)
 * Numaratör-tabanlı numaralandırma ({@link NumeratorService}, tanımlı değilse eski
 * {@link DocumentNumberingService}e GRACEFUL düşer), (b) Çift Katmanlı Miktar
 * Validasyonu'nun BACKEND katmanı (veritabanındaki GÜNCEL iade geçmişini tekrar kontrol
 * eder, aşım varsa 400 döner - bkz. {@link #assertNotOverReturned}).
 */
@RestController
@RequestMapping("/api/returns")
public class ReturnController {

    private final CreditNoteRepository creditNoteRepository;
    private final ReturnService returnService;
    private final DocumentNumberingService documentNumberingService;
    private final NumeratorService numeratorService;
    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    // bkz. PROGRESS madde 181 - canlı bulgu (bug-hunting fork'u): pasif (is_active=false) ürün
    // kontrolü (madde 130 BUG-C-005) yalnızca Sipariş/Fatura'da vardı - İade bundan tamamen
    // habersizdi.
    private final com.serp.service.OrderReferenceValidator orderReferenceValidator;
    private final com.serp.service.KitComponentService kitComponentService;
    private final com.serp.service.ExchangeRateService exchangeRateService;
    private final com.serp.service.ReturnEInvoiceService returnEInvoiceService;

    public ReturnController(
            CreditNoteRepository creditNoteRepository,
            ReturnService returnService,
            DocumentNumberingService documentNumberingService,
            NumeratorService numeratorService,
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            com.serp.service.OrderReferenceValidator orderReferenceValidator,
            com.serp.service.KitComponentService kitComponentService,
            com.serp.service.ExchangeRateService exchangeRateService,
            com.serp.service.ReturnEInvoiceService returnEInvoiceService) {
        this.returnEInvoiceService = returnEInvoiceService;
        this.creditNoteRepository = creditNoteRepository;
        this.returnService = returnService;
        this.documentNumberingService = documentNumberingService;
        this.numeratorService = numeratorService;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.orderReferenceValidator = orderReferenceValidator;
        this.kitComponentService = kitComponentService;
        this.exchangeRateService = exchangeRateService;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<CreditNoteDto> list(@RequestParam(required = false) String direction) {
        Long companyId = CurrentUser.get().companyId();
        return creditNoteRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .filter(cn -> direction == null || cn.getDirection().name().equals(direction))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<CreditNoteDto> get(@PathVariable Long id) {
        return creditNoteRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(cn -> ResponseEntity.ok(toDto(cn))).orElse(ResponseEntity.notFound().build());
    }

    /**
     * bkz. sınıf yorumu - İade Oluşturma ekranının Otomatik Veri Yükleme'si (master prompt
     * bölüm 4.B): orijinal fatura başlığı + Cari bilgisi + her kalem için Satılan Miktar/
     * Önceki İade (bu faturaya karşı BUGÜNE KADAR oluşturulmuş TÜM iade kalemlerinin, DRAFT
     * dahil, toplamı)/Birim Fiyat (DEĞİŞTİRİLEMEZ)/KDV % (DEĞİŞTİRİLEMEZ) TEK istekte döner.
     */
    @GetMapping("/prefill")
    @Transactional(readOnly = true)
    public ReturnPrefillDto prefill(@RequestParam String direction, @RequestParam Long originalInvoiceId) {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, BigDecimal> alreadyReturnedByProduct = alreadyReturnedByProduct(companyId, originalInvoiceId);

        ReturnPrefillDto dto = new ReturnPrefillDto();
        dto.setOriginalInvoiceId(originalInvoiceId);

        if ("SALES".equals(direction)) {
            Invoice invoice = invoiceRepository
                    .findById(originalInvoiceId)
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Orijinal fatura bulunamadı: id=" + originalInvoiceId));
            dto.setInvoiceNumber(invoice.getInvoiceNumber());
            dto.setInvoiceDate(invoice.getInvoiceDate());
            dto.setPartyId(invoice.getCustomerId());
            dto.setWarehouseId(invoice.getWarehouseId());
            if (invoice.getCustomerId() != null) {
                customerRepository.findById(invoice.getCustomerId()).ifPresent(c -> {
                    dto.setPartyName(c.getCompanyName());
                    dto.setPartyTaxNumber(c.getTaxNumber());
                });
            } else {
                dto.setPartyName("Nihai Tüketici");
            }
            for (InvoiceItem item : invoice.getItems()) {
                ReturnPrefillItemDto itemDto = new ReturnPrefillItemDto();
                itemDto.setProductId(item.getProductId());
                itemDto.setSoldQuantity(item.getQuantity());
                itemDto.setPreviouslyReturnedQuantity(alreadyReturnedByProduct.getOrDefault(item.getProductId(), BigDecimal.ZERO));
                itemDto.setUnitPrice(item.getUnitPrice());
                itemDto.setVatRate(item.getVatRate());
                fillProductInfo(itemDto, item.getProductId());
                dto.getItems().add(itemDto);
            }
        } else if ("PURCHASE".equals(direction)) {
            PurchaseInvoice invoice = purchaseInvoiceRepository
                    .findById(originalInvoiceId)
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Orijinal fatura bulunamadı: id=" + originalInvoiceId));
            dto.setInvoiceNumber(invoice.getInvoiceNumber());
            dto.setInvoiceDate(invoice.getInvoiceDate());
            dto.setPartyId(invoice.getSupplierId());
            dto.setWarehouseId(invoice.getWarehouseId());
            supplierRepository.findById(invoice.getSupplierId()).ifPresent(s -> {
                dto.setPartyName(s.getCompanyName());
                dto.setPartyTaxNumber(s.getTaxNumber());
            });
            for (PurchaseInvoiceItem item : invoice.getItems()) {
                ReturnPrefillItemDto itemDto = new ReturnPrefillItemDto();
                itemDto.setProductId(item.getProductId());
                itemDto.setSoldQuantity(item.getQuantity());
                itemDto.setPreviouslyReturnedQuantity(alreadyReturnedByProduct.getOrDefault(item.getProductId(), BigDecimal.ZERO));
                itemDto.setUnitPrice(item.getUnitPrice());
                itemDto.setVatRate(item.getVatRate());
                fillProductInfo(itemDto, item.getProductId());
                dto.getItems().add(itemDto);
            }
        } else {
            throw new BusinessRuleViolationException("Geçersiz yon: " + direction + " (SALES ya da PURCHASE olmalı)");
        }
        return dto;
    }

    /** bkz. PROGRESS madde 205 - {@code originalInvoiceId} verilmişse (kaynaklı iade), o
     * faturanın (SALES: {@code Invoice}, PURCHASE: {@code PurchaseInvoice}) `currency`'sini
     * (+ iade TARİHİNDEKİ TCMB satış kuru snapshot'ını, {@code SalesInvoiceController}'daki AYNI
     * desen) iade belgesine kopyalar; kaynaksız (manuel) bir iadede TRY varsayılanı korunur. */
    private void applyOriginalInvoiceCurrency(CreditNote creditNote, Direction direction, Long originalInvoiceId) {
        String currency = null;
        if (originalInvoiceId != null) {
            if (direction == Direction.SALES) {
                currency = invoiceRepository.findById(originalInvoiceId).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(Invoice::getCurrency).orElse(null);
            } else {
                currency = purchaseInvoiceRepository.findById(originalInvoiceId).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(PurchaseInvoice::getCurrency).orElse(null);
            }
        }
        if (currency == null || currency.isBlank()) {
            currency = "TRY";
        }
        creditNote.setCurrency(currency);
        if (!"TRY".equalsIgnoreCase(currency)) {
            creditNote.setExchangeRate(exchangeRateService.buyingRateInTry(creditNote.getCompanyId(), currency, creditNote.getCreditNoteDate()));
        }
    }

    private void fillProductInfo(ReturnPrefillItemDto itemDto, Long productId) {
        if (productId == null) return;
        productRepository.findById(productId).ifPresent(p -> {
            itemDto.setProductName(p.getProductName());
            itemDto.setUnit(p.getUnit());
        });
    }

    /** bkz. sınıf yorumu - `originalInvoiceId`ye karşı DRAFT dahil TÜM (silinmemiş) iade
     * kalemlerinin ürün bazında TOPLAMI ("bugüne kadarki iade geçmişi"). */
    private Map<Long, BigDecimal> alreadyReturnedByProduct(Long companyId, Long originalInvoiceId) {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (CreditNote cn : creditNoteRepository.findByCompanyIdAndOriginalInvoiceIdAndIsDeletedFalse(companyId, originalInvoiceId)) {
            for (CreditNoteItem item : cn.getItems()) {
                result.merge(item.getProductId(), item.getQuantity(), BigDecimal::add);
            }
        }
        return result;
    }

    @PostMapping
    @Transactional
    public CreditNoteDto create(@RequestBody CreditNoteDto request) {
        Long companyId = CurrentUser.get().companyId();
        Direction direction = Direction.valueOf(request.getDirection());

        orderReferenceValidator.requireProducts(companyId,
                request.getItems().stream().map(CreditNoteItemDto::getProductId).toList());

        // bkz. sınıf yorumu (b) - Çift Katmanlı Miktar Validasyonu'nun BACKEND katmanı:
        // UI anlık kontrol eder ama iki kullanıcı AYNI ANDA aynı faturaya iade girerse UI'nin
        // gördüğü "önceki iade" değeri BAYATLAMIŞ olabilir - kayıt anında veritabanındaki
        // GÜNCEL durum TEKRAR okunup kontrol edilir (bkz. GÖREV §"Concurrency Guard").
        if (request.getOriginalInvoiceId() != null) {
            assertNotOverReturned(companyId, direction, request.getOriginalInvoiceId(), request.getItems());
            // bkz. "İADE FATURALARI STOK HAREKETLERİ..." master prompt bölüm 1 "Fiyat Kontrolü" -
            // `source_invoice_id`ye bağlı bir iadede girilen birim fiyat orijinal faturadaki
            // birim fiyatı KESİNLİKLE AŞAMAZ (UI zaten disabled/salt-okunur gösterir - bkz.
            // ReturnFormPage.tsx "Değiştirilemez Alan Kısıtı"; burası backend'in KENDİ, bağımsız
            // doğrulaması - UI'yi atlayan doğrudan API çağrılarına karşı).
            assertPriceNotExceeded(companyId, direction, request.getOriginalInvoiceId(), request.getItems());
        }

        CreditNote creditNote = new CreditNote();
        creditNote.setCompanyId(companyId);
        creditNote.setDirection(direction);
        creditNote.setOriginalInvoiceId(request.getOriginalInvoiceId());
        creditNote.setCreditNoteNumber(request.getCreditNoteNumber() != null ? request.getCreditNoteNumber() : nextCreditNoteNumber(companyId, direction));
        creditNote.setPartyType(PartyType.valueOf(request.getPartyType()));
        creditNote.setPartyId(request.getPartyId());
        creditNote.setWarehouseId(request.getWarehouseId());
        creditNote.setCreditNoteDate(request.getCreditNoteDate());
        creditNote.setReason(request.getReason());
        creditNote.setCreatedAt(LocalDateTime.now());
        // bkz. PROGRESS madde 205 - canlı bulgu: madde 203/204'ün kapattığı bug sınıfının üçüncü
        // örneği - orijinal faturanın (varsa) para birimi buraya da taşınmalıydı, TRY varsayılan
        // olarak bırakılmamalıydı (kalem birim fiyatları zaten faturanın KENDİ para biriminde -
        // "Fiyat Kontrolü" kuralı gereği faturayı AŞAMAZ, dolayısıyla AYNI para biriminde).
        applyOriginalInvoiceCurrency(creditNote, direction, request.getOriginalInvoiceId());

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (CreditNoteItemDto itemDto : request.getItems()) {
            LineTotals totals = PricingCalculator.computeLine(
                    itemDto.getQuantity(), itemDto.getUnitPrice(), null, null, itemDto.getVatRate());
            CreditNoteItem item = new CreditNoteItem();
            item.setProductId(itemDto.getProductId());
            item.setQuantity(itemDto.getQuantity());
            item.setUnitPrice(itemDto.getUnitPrice());
            item.setVatRate(itemDto.getVatRate());
            item.setLineTotal(totals.grand());
            item.setComponentSerialSelectionsJson(kitComponentService.serializeSelections(itemDto.getComponentSerialSelections()));
            item.setLotNo(itemDto.getLotNo());
            item.setSerialNo(itemDto.getSerialNo());
            if (itemDto.getSerialNumbers() != null && !itemDto.getSerialNumbers().isEmpty()) {
                item.setSerialNumbers(String.join(",", itemDto.getSerialNumbers()));
            }
            item.setCreditNote(creditNote);
            creditNote.getItems().add(item);
            net = net.add(totals.net());
            vat = vat.add(totals.vat());
        }
        creditNote.setNetTotal(net);
        creditNote.setVatTotal(vat);
        creditNote.setGrandTotal(net.add(vat));

        return toDto(creditNoteRepository.save(creditNote));
    }

    /** bkz. sınıf yorumu (b). `(mevcutIadeToplami + yeniIstenenMiktar) > satılanMiktar` olan
     * HERHANGİ bir kalem varsa GÖREV'in EXPLICIT "HTTP 400" şartı gereği
     * {@code IllegalArgumentException} fırlatılır ({@link com.serp.web.GlobalExceptionHandler}
     * bunu BAD_REQUEST'e çevirir - projenin AYRIK {@code BusinessRuleViolationException}i
     * CONFLICT/409'a eşlendiğinden burada BİLİNÇLİ olarak KULLANILMADI). */
    private void assertNotOverReturned(Long companyId, Direction direction, Long originalInvoiceId, List<CreditNoteItemDto> requestedItems) {
        Map<Long, BigDecimal> soldByProduct = new HashMap<>();
        if (direction == Direction.SALES) {
            invoiceRepository
                    .findById(originalInvoiceId)
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .ifPresent(inv -> inv.getItems().forEach(it -> soldByProduct.merge(it.getProductId(), it.getQuantity(), BigDecimal::add)));
        } else {
            purchaseInvoiceRepository
                    .findById(originalInvoiceId)
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .ifPresent(inv -> inv.getItems().forEach(it -> soldByProduct.merge(it.getProductId(), it.getQuantity(), BigDecimal::add)));
        }
        Map<Long, BigDecimal> alreadyReturned = alreadyReturnedByProduct(companyId, originalInvoiceId);
        Map<Long, BigDecimal> requestedByProduct = new HashMap<>();
        for (CreditNoteItemDto itemDto : requestedItems) {
            requestedByProduct.merge(itemDto.getProductId(), itemDto.getQuantity(), BigDecimal::add);
        }
        for (Map.Entry<Long, BigDecimal> entry : requestedByProduct.entrySet()) {
            BigDecimal sold = soldByProduct.getOrDefault(entry.getKey(), BigDecimal.ZERO);
            BigDecimal already = alreadyReturned.getOrDefault(entry.getKey(), BigDecimal.ZERO);
            BigDecimal totalAfter = already.add(entry.getValue());
            if (totalAfter.compareTo(sold) > 0) {
                throw new IllegalArgumentException(
                        "Urun id=" + entry.getKey() + " için satilan miktardan (" + sold + ") fazla iade edilemez "
                                + "(onceki iade: " + already + ", bu istekteki: " + entry.getValue() + ").");
            }
        }
    }

    /** bkz. sınıf yorumu - "Fiyat Kontrolü": her kalemin girilen `unitPrice`i, orijinal
     * faturadaki AYNI ürünün birim fiyatını (aynı ürün birden fazla satırda farklı fiyatla
     * geçebileceğinden EN YÜKSEĞİNİ - hiçbir meşru senaryo yanlışlıkla reddedilmez) AŞAMAZ. */
    private void assertPriceNotExceeded(Long companyId, Direction direction, Long originalInvoiceId, List<CreditNoteItemDto> requestedItems) {
        Map<Long, BigDecimal> maxUnitPriceByProduct = new HashMap<>();
        if (direction == Direction.SALES) {
            invoiceRepository
                    .findById(originalInvoiceId)
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .ifPresent(inv -> inv.getItems().forEach(it ->
                            maxUnitPriceByProduct.merge(it.getProductId(), it.getUnitPrice(), BigDecimal::max)));
        } else {
            purchaseInvoiceRepository
                    .findById(originalInvoiceId)
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .ifPresent(inv -> inv.getItems().forEach(it ->
                            maxUnitPriceByProduct.merge(it.getProductId(), it.getUnitPrice(), BigDecimal::max)));
        }
        for (CreditNoteItemDto itemDto : requestedItems) {
            BigDecimal maxAllowed = maxUnitPriceByProduct.get(itemDto.getProductId());
            if (maxAllowed != null && itemDto.getUnitPrice() != null && itemDto.getUnitPrice().compareTo(maxAllowed) > 0) {
                throw new IllegalArgumentException(
                        "Urun id=" + itemDto.getProductId() + " için girilen iade birim fiyati (" + itemDto.getUnitPrice()
                                + ") orijinal faturadaki birim fiyati (" + maxAllowed + ") asamaz.");
            }
        }
    }

    /** bkz. sınıf yorumu (a). */
    private String nextCreditNoteNumber(Long companyId, Direction direction) {
        NumeratorObjectType objectType = direction == Direction.SALES ? NumeratorObjectType.SALES_RETURN : NumeratorObjectType.PURCHASE_RETURN;
        try {
            return numeratorService.generate(companyId, objectType, null);
        } catch (IllegalStateException notConfigured) {
            // bkz. sınıf yorumu - Numaratör (henuz) tanımlı değilse GRACEFUL fallback (eski
            // sistem, madde 45'teki diğer belge türleriyle AYNI son çare).
            return documentNumberingService.next("IADE", java.time.LocalDate.now().getYear(), creditNoteRepository.count() + 1);
        }
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<CreditNoteDto> approve(@PathVariable Long id) {
        CreditNote approved = returnService.approve(id, CurrentUser.get().userId());
        return ResponseEntity.ok(toDto(approved));
    }

    /** Alıştan iade: IADE tipli e-faturayı GİB'e gönderir (bkz. ReturnEInvoiceService). */
    @PostMapping("/{id}/send-to-gib")
    public ResponseEntity<CreditNoteDto> sendToGib(@PathVariable Long id) {
        return ResponseEntity.ok(toDto(returnEInvoiceService.sendToGib(id)));
    }

    /** Onaylı iadeyi geri alır (stok, cari bakiye ve yevmiye ters kayıt). */
    @PostMapping("/{id}/cancel")
    public ResponseEntity<CreditNoteDto> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(toDto(returnService.cancelApproved(id, CurrentUser.get().userId(), null)));
    }

    @PostMapping("/{id}/sorgula")
    public ResponseEntity<CreditNoteDto> sorgula(@PathVariable Long id) {
        return ResponseEntity.ok(toDto(returnEInvoiceService.sorgula(id)));
    }

    private CreditNoteDto toDto(CreditNote creditNote) {
        CreditNoteDto dto = new CreditNoteDto();
        dto.setId(creditNote.getId());
        dto.setCompanyId(creditNote.getCompanyId());
        dto.setDirection(creditNote.getDirection().name());
        dto.setOriginalInvoiceId(creditNote.getOriginalInvoiceId());
        dto.setCreditNoteNumber(creditNote.getCreditNoteNumber());
        dto.setPartyType(creditNote.getPartyType().name());
        dto.setPartyId(creditNote.getPartyId());
        dto.setWarehouseId(creditNote.getWarehouseId());
        dto.setCreditNoteDate(creditNote.getCreditNoteDate());
        dto.setReason(creditNote.getReason());
        dto.setStatus(creditNote.getStatus().name());
        dto.setNetTotal(creditNote.getNetTotal());
        dto.setVatTotal(creditNote.getVatTotal());
        dto.setGrandTotal(creditNote.getGrandTotal());
        dto.setCurrency(creditNote.getCurrency());
        dto.setExchangeRate(creditNote.getExchangeRate());
        dto.setEfaturaStatus(creditNote.getEfaturaStatus().name());
        dto.setGibInvoiceNumber(creditNote.getGibInvoiceNumber());
        dto.setEfaturaSendError(creditNote.getEfaturaSendError());
        List<CreditNoteItemDto> items = new ArrayList<>();
        for (CreditNoteItem item : creditNote.getItems()) {
            CreditNoteItemDto itemDto = new CreditNoteItemDto();
            itemDto.setProductId(item.getProductId());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setVatRate(item.getVatRate());
            itemDto.setLineTotal(item.getLineTotal());
            itemDto.setComponentSerialSelections(kitComponentService.parseSelections(item.getComponentSerialSelectionsJson()));
            itemDto.setLotNo(item.getLotNo());
            itemDto.setSerialNo(item.getSerialNo());
            itemDto.setExpiryDate(item.getExpiryDate());
            if (item.getSerialNumbers() != null && !item.getSerialNumbers().isBlank()) {
                itemDto.setSerialNumbers(java.util.Arrays.stream(item.getSerialNumbers().split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).toList());
            }
            items.add(itemDto);
        }
        dto.setItems(items);
        return dto;
    }
}
