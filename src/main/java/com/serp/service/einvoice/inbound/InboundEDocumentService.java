package com.serp.service.einvoice.inbound;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.edocument.InboundEDocument;
import com.serp.domain.edocument.InboundEDocumentKind;
import com.serp.domain.edocument.InboundEDocumentStatus;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.domain.inventory.Product;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.CompanyRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InboundEDocumentRepository;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.SystemParameterService;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 156 - gelen e-Fatura / e-Arşiv / e-İrsaliye çekme, staging'e yazma,
 * tedarikçi + ürün eşleme ve (tam eşleşmede) otomatik TASLAK Alış Faturası üretimi.
 *
 * <p>Gelen belgenin tutarları GÖNDEREN tarafından hesaplanmıştır; kendi fiyat motorumuz
 * (issued belgeler için) burada ÇALIŞTIRILMAZ - UBL'deki tutarlar taşınır, TASLAK olarak
 * kaydedilir, kullanıcı onaylamadan muhasebeleşmez.
 */
@Service
public class InboundEDocumentService {

    private static final Logger log = LoggerFactory.getLogger(InboundEDocumentService.class);

    private final InboundEDocumentRepository inboundRepository;
    private final EInvoiceIntegratorClient integratorClient;
    private final UblInboundParser parser;
    private final IntegrationConfigService integrationConfigService;
    private final CompanyRepository companyRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final ProductBarcodeRepository productBarcodeRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final SystemParameterService systemParameterService;
    private final ObjectMapper objectMapper;

    public InboundEDocumentService(
            InboundEDocumentRepository inboundRepository,
            EInvoiceIntegratorClient integratorClient,
            UblInboundParser parser,
            IntegrationConfigService integrationConfigService,
            CompanyRepository companyRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            ProductBarcodeRepository productBarcodeRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            DocumentNumberGenerator documentNumberGenerator,
            SystemParameterService systemParameterService,
            ObjectMapper objectMapper) {
        this.inboundRepository = inboundRepository;
        this.integratorClient = integratorClient;
        this.parser = parser;
        this.integrationConfigService = integrationConfigService;
        this.companyRepository = companyRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.productBarcodeRepository = productBarcodeRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.systemParameterService = systemParameterService;
        this.objectMapper = objectMapper;
    }

    /**
     * @param scanned    entegratör gelen kutusunda taranan belge sayısı (tarih penceresi içinde)
     * @param staged     bu çekmede İLK KEZ görülüp kaydedilen (yeni) belge sayısı
     * @param autoDrafted otomatik TASLAK Alış Faturası'na dönüşen belge sayısı
     * @param errors     ayrıştırma / indirme hatası
     * @param pending    şu an işlem bekleyen (NEW/MATCHED) toplam staging belge sayısı
     */
    public record PollResult(int scanned, int staged, int autoDrafted, int errors, long pending,
            List<String> messages) {}

    /** Kullanıcının seçtiği tedarikçi + depo + (satır → ürün) eşlemeleri. */
    public record ImportOverrides(Long supplierId, Long warehouseId, LocalDate dueDate,
            Map<Integer, Long> productIdByLine) {}

    // ─────────────────────────────── POLL ───────────────────────────────

    /** Tüm şirketler (aktif E_TRANSFORMATION config'i olanlar) için gelen kutusunu çeker (artımlı). */
    public void pollAllCompanies() {
        companyRepository.findAll().forEach(c -> {
            try {
                if (integrationConfigService.resolveActive(c.getId(), IntegrationCategory.E_TRANSFORMATION).isPresent()) {
                    pollInbox(c.getId(), false);
                }
            } catch (RuntimeException e) {
                log.error("Gelen e-Belge çekme hatası (companyId={})", c.getId(), e);
            }
        });
    }

    /** Kullanıcı "Gelen Kutusunu Çek" düğmesi - tam tarih penceresiyle tarar. */
    public PollResult pollInbox(Long companyId) {
        return pollInbox(companyId, true);
    }

    /**
     * @param fullWindow true → tarih penceresi {@code EDOC_INBOX_FIRST_RUN_DAYS} (manuel, kapsamlı
     *                   tarama); false → artımlı ({@code son çekme − 3 gün}, zamanlanmış iş).
     */
    public PollResult pollInbox(Long companyId, boolean fullWindow) {
        IntegrationContext ctx = integrationConfigService
                .resolveActive(companyId, IntegrationCategory.E_TRANSFORMATION)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Aktif bir e-Dönüşüm entegratörü tanımlı değil - Sistem > Entegrasyonlar."));

        int scanned = 0;
        int staged = 0;
        int autoDrafted = 0;
        int errors = 0;
        List<String> messages = new ArrayList<>();

        // İlk çekmede tarih penceresi (gün) + tek çekmede işlenecek azami yeni belge sayısı
        // (kalanı bir sonraki çekmede alınır - senkron SOAP GetInbox* çağrıları uzun sürebilir).
        // Not: entegratör gelen kutusunu her çekmede tarih penceresi içinde tarar; DAHA ÖNCE
        // kaydedilmiş belgeler idempotency ile atlanır (staged'e sayılmaz) - "taranan" ≠ "yeni".
        int firstRunDays = systemParameterService.getInteger(companyId, "EDOC_INBOX_FIRST_RUN_DAYS", 30);
        int maxPerPoll = systemParameterService.getInteger(companyId, "EDOC_INBOX_MAX_PER_POLL", 60);

        for (InboundEDocumentKind kind : InboundEDocumentKind.values()) {
            DocumentKind dk = kind == InboundEDocumentKind.DESPATCH
                    ? DocumentKind.DESPATCH_ADVICE : DocumentKind.PURCHASE_INVOICE;
            LocalDate since = fullWindow
                    ? LocalDate.now().minusDays(firstRunDays)
                    : inboundRepository.findLastFetchedAt(companyId, kind)
                            .map(t -> t.toLocalDate().minusDays(3))
                            .orElse(LocalDate.now().minusDays(firstRunDays));

            List<String> uuids;
            try {
                uuids = integratorClient.fetchInboxUuids(companyId, dk, since);
            } catch (RuntimeException e) {
                errors++;
                messages.add(kind + " listesi alınamadı: " + e.getMessage());
                continue;
            }

            for (String uuid : uuids) {
                scanned++;
                if (inboundRepository.existsByCompanyIdAndIntegratorUuid(companyId, uuid)) {
                    continue; // idempotency
                }
                if (staged >= maxPerPoll) {
                    messages.add("Bu çekmede " + maxPerPoll + " yeni belge sınırına ulaşıldı; kalanı sonraki çekmede.");
                    break;
                }
                try {
                    InboundEDocument doc = stageDocument(companyId, kind, uuid, ctx.providerCode(), dk);
                    staged++;
                    if (doc.getStatus() == InboundEDocumentStatus.AUTO_DRAFTED) {
                        autoDrafted++;
                    }
                    if (systemParameterService.getBoolean(companyId, "EDOC_INBOX_MARK_READ", false)) {
                        integratorClient.markInboxProcessed(companyId, dk, uuid);
                        doc.setIntegratorMarkedReadAt(LocalDateTime.now());
                        inboundRepository.save(doc);
                    }
                } catch (RuntimeException e) {
                    errors++;
                    messages.add(uuid + ": " + e.getMessage());
                    log.warn("Gelen belge staging hatası (uuid={})", uuid, e);
                }
            }
        }
        return new PollResult(scanned, staged, autoDrafted, errors, pendingCount(companyId), messages);
    }

    /** Webhook / manuel: tek uuid'i çek + staging'e yaz (entegratör + zaten-var kontrolüyle). */
    @Transactional
    public InboundEDocument stageByUuid(Long companyId, InboundEDocumentKind kind, String uuid) {
        return inboundRepository.findByCompanyIdAndIntegratorUuid(companyId, uuid).orElseGet(() -> {
            IntegrationContext ctx = integrationConfigService
                    .resolveActive(companyId, IntegrationCategory.E_TRANSFORMATION)
                    .orElseThrow(() -> new BusinessRuleViolationException(
                            "Aktif bir e-Dönüşüm entegratörü tanımlı değil."));
            DocumentKind dk = kind == InboundEDocumentKind.DESPATCH
                    ? DocumentKind.DESPATCH_ADVICE : DocumentKind.PURCHASE_INVOICE;
            return stageDocument(companyId, kind, uuid, ctx.providerCode(), dk);
        });
    }

    /** Tek bir gelen belgeyi çeker, ayrıştırır, eşler ve (uygunsa) otomatik TASLAK üretir. */
    @Transactional
    public InboundEDocument stageDocument(Long companyId, InboundEDocumentKind kind, String uuid,
            String providerCode, DocumentKind dk) {
        String xml = integratorClient.fetchInboxXml(companyId, dk, uuid);

        InboundEDocument doc = new InboundEDocument();
        doc.setCompanyId(companyId);
        doc.setDocumentKind(kind);
        doc.setIntegratorUuid(uuid);
        doc.setProviderCode(providerCode);
        doc.setRawUblXml(xml);
        doc.setFetchedAt(LocalDateTime.now());

        try {
            if (kind == InboundEDocumentKind.INVOICE) {
                applyParsedInvoice(doc, parser.parseInvoice(xml));
            } else {
                applyParsedDespatch(doc, parser.parseDespatch(xml));
            }
            doc.setParsedAt(LocalDateTime.now());
        } catch (RuntimeException e) {
            doc.setStatus(InboundEDocumentStatus.ERROR);
            doc.setParseError(e.getMessage());
            return inboundRepository.save(doc);
        }

        matchSupplierAndLines(doc);
        InboundEDocument saved = inboundRepository.save(doc);

        boolean autoDraft = systemParameterService.getBoolean(companyId, "EDOC_INBOX_AUTO_DRAFT", true);
        if (autoDraft && kind == InboundEDocumentKind.INVOICE
                && saved.getMatchedSupplierId() != null && saved.isAllLinesMatched()) {
            try {
                PurchaseInvoice draft = buildDraftPurchaseInvoice(saved, saved.getMatchedSupplierId(), null, null, null);
                saved.setCreatedPurchaseInvoiceId(draft.getId());
                saved.setStatus(InboundEDocumentStatus.AUTO_DRAFTED);
                saved.setImportedAt(LocalDateTime.now());
                inboundRepository.save(saved);
            } catch (RuntimeException e) {
                log.warn("Otomatik taslak üretilemedi (uuid={}): {}", uuid, e.toString());
                saved.setErrorMessage("Otomatik taslak üretilemedi: " + e.getMessage());
                inboundRepository.save(saved);
            }
        }
        return saved;
    }

    // ─────────────────────────────── IMPORT (kullanıcı) ───────────────────────────────

    @Transactional
    public InboundEDocument importDocument(Long companyId, Long inboundId, ImportOverrides ov, Long userId) {
        InboundEDocument doc = getOwned(companyId, inboundId);
        if (doc.getStatus() == InboundEDocumentStatus.IMPORTED
                || doc.getStatus() == InboundEDocumentStatus.AUTO_DRAFTED) {
            throw new BusinessRuleViolationException("Bu belge zaten içe aktarılmış.");
        }
        if (doc.getStatus() == InboundEDocumentStatus.ERROR) {
            throw new BusinessRuleViolationException("Ayrıştırma hatalı belge içe aktarılamaz: " + doc.getParseError());
        }

        Long supplierId = ov != null && ov.supplierId() != null ? ov.supplierId() : doc.getMatchedSupplierId();
        if (supplierId == null) {
            throw new BusinessRuleViolationException(
                    "Tedarikçi eşleşmedi - lütfen bir tedarikçi seçin veya oluşturun (VKN: " + doc.getSenderVkn() + ").");
        }
        supplierRepository.findById(supplierId)
                .filter(s -> companyId.equals(s.getCompanyId()) && !Boolean.TRUE.equals(s.getIsDeleted()))
                .orElseThrow(() -> new BusinessRuleViolationException("Geçersiz tedarikçi: " + supplierId));

        Map<Integer, Long> productMap = ov != null && ov.productIdByLine() != null ? ov.productIdByLine() : Map.of();
        LocalDate dueDate = ov != null ? ov.dueDate() : null;
        Long warehouseId = ov != null ? ov.warehouseId() : null;

        if (doc.getDocumentKind() == InboundEDocumentKind.INVOICE) {
            PurchaseInvoice inv = buildDraftPurchaseInvoice(doc, supplierId, warehouseId, dueDate, productMap);
            doc.setCreatedPurchaseInvoiceId(inv.getId());
        } else {
            DeliveryNote dn = buildDraftPurchaseDeliveryNote(doc, supplierId, warehouseId, productMap);
            doc.setCreatedDeliveryNoteId(dn.getId());
        }
        doc.setMatchedSupplierId(supplierId);
        doc.setStatus(InboundEDocumentStatus.IMPORTED);
        doc.setImportedAt(LocalDateTime.now());
        doc.setImportedBy(userId);
        return inboundRepository.save(doc);
    }

    @Transactional
    public InboundEDocument reject(Long companyId, Long inboundId, String reason) {
        InboundEDocument doc = getOwned(companyId, inboundId);
        guardNotConsumed(doc);
        doc.setStatus(InboundEDocumentStatus.REJECTED);
        doc.setRejectReason(reason);
        return inboundRepository.save(doc);
    }

    @Transactional
    public InboundEDocument ignore(Long companyId, Long inboundId) {
        InboundEDocument doc = getOwned(companyId, inboundId);
        guardNotConsumed(doc);
        doc.setStatus(InboundEDocumentStatus.IGNORED);
        return inboundRepository.save(doc);
    }

    // ─────────────────────────────── sorgular ───────────────────────────────

    @Transactional(readOnly = true)
    public List<InboundEDocument> list(Long companyId, InboundEDocumentStatus status) {
        return status == null
                ? inboundRepository.findByCompanyIdOrderByFetchedAtDesc(companyId)
                : inboundRepository.findByCompanyIdAndStatusOrderByFetchedAtDesc(companyId, status);
    }

    @Transactional(readOnly = true)
    public InboundEDocument get(Long companyId, Long inboundId) {
        return getOwned(companyId, inboundId);
    }

    public long pendingCount(Long companyId) {
        return inboundRepository.countByCompanyIdAndStatusIn(companyId,
                List.of(InboundEDocumentStatus.NEW, InboundEDocumentStatus.MATCHED));
    }

    // ─────────────────────────────── DTO eşleme ───────────────────────────────

    @Transactional(readOnly = true)
    public com.serp.web.dto.InboundEDocumentDto toDto(InboundEDocument d, boolean includeXml) {
        String supplierName = d.getMatchedSupplierId() == null ? null
                : supplierRepository.findById(d.getMatchedSupplierId())
                        .map(Supplier::getCompanyName).orElse(null);

        List<com.serp.web.dto.InboundEDocumentDto.Line> lineDtos = new ArrayList<>();
        List<ParsedEDocument.Line> lines = parsedLines(d);
        for (int i = 0; i < lines.size(); i++) {
            ParsedEDocument.Line l = lines.get(i);
            Long pid = resolveProductId(d.getCompanyId(), l);
            String pName = pid == null ? null
                    : productRepository.findById(pid).map(Product::getProductName).orElse(null);
            lineDtos.add(new com.serp.web.dto.InboundEDocumentDto.Line(
                    i, l.name(), l.sellerItemCode(), l.buyerItemCode(), l.gtin(),
                    l.quantity(), l.unitCode(), l.unitPrice(), l.lineExtensionAmount(),
                    l.vatRate(), l.vatAmount(), pid, pName));
        }

        return new com.serp.web.dto.InboundEDocumentDto(
                d.getId(), d.getDocumentKind().name(), d.getStatus().name(), d.getIntegratorUuid(),
                d.getProviderCode(), d.getProfile(), d.getSenderVkn(), d.getSenderTitle(),
                d.getSenderTaxOffice(), d.getReceiverVkn(), d.getDocumentNumber(), d.getIssueDate(),
                d.getCurrency(), d.getPayableAmount(), d.getTaxTotal(), d.getLineExtensionAmount(),
                d.getMatchedSupplierId(), supplierName, d.isAllLinesMatched(),
                d.getCreatedPurchaseInvoiceId(), d.getCreatedDeliveryNoteId(),
                d.getParseError(), d.getErrorMessage(), d.getRejectReason(),
                d.getFetchedAt(), d.getImportedAt(), lineDtos,
                includeXml ? d.getRawUblXml() : null);
    }

    // ─────────────────────────────── iç: ayrıştırılanı staging'e uygula ───────────────────────────────

    private void applyParsedInvoice(InboundEDocument doc, ParsedEDocument.Invoice inv) {
        doc.setProfile(inv.profileId());
        doc.setSenderVkn(inv.supplier() == null ? null : inv.supplier().vknTckn());
        doc.setSenderTitle(inv.supplier() == null ? null : inv.supplier().title());
        doc.setSenderTaxOffice(inv.supplier() == null ? null : inv.supplier().taxOffice());
        doc.setReceiverVkn(inv.customer() == null ? null : inv.customer().vknTckn());
        doc.setDocumentNumber(inv.documentNumber());
        doc.setIssueDate(inv.issueDate());
        doc.setCurrency(inv.currency() == null ? "TRY" : inv.currency());
        doc.setPayableAmount(inv.payableAmount());
        doc.setTaxTotal(inv.taxTotal());
        doc.setLineExtensionAmount(inv.lineExtensionAmount());
        doc.setParsedJson(toJson(inv));
    }

    private void applyParsedDespatch(InboundEDocument doc, ParsedEDocument.Despatch d) {
        doc.setProfile(d.profileId());
        doc.setSenderVkn(d.despatchSupplier() == null ? null : d.despatchSupplier().vknTckn());
        doc.setSenderTitle(d.despatchSupplier() == null ? null : d.despatchSupplier().title());
        doc.setReceiverVkn(d.deliveryCustomer() == null ? null : d.deliveryCustomer().vknTckn());
        doc.setDocumentNumber(d.documentNumber());
        doc.setIssueDate(d.issueDate());
        doc.setParsedJson(toJson(d));
    }

    private void matchSupplierAndLines(InboundEDocument doc) {
        // tedarikçi: gönderen VKN
        if (doc.getSenderVkn() != null && !doc.getSenderVkn().isBlank()) {
            List<Supplier> hits = supplierRepository
                    .findByCompanyIdAndTaxNumberAndIsDeletedFalse(doc.getCompanyId(), doc.getSenderVkn());
            if (hits.size() == 1) {
                doc.setMatchedSupplierId(hits.get(0).getId());
            }
        }

        // kalemler: GTIN → barkod, sellerCode/buyerCode → stok kodu
        List<ParsedEDocument.Line> lines = parsedLines(doc);
        boolean allMatched = !lines.isEmpty();
        for (ParsedEDocument.Line l : lines) {
            if (resolveProductId(doc.getCompanyId(), l) == null) {
                allMatched = false;
            }
        }
        doc.setAllLinesMatched(allMatched);
        doc.setStatus(doc.getMatchedSupplierId() != null
                ? InboundEDocumentStatus.MATCHED : InboundEDocumentStatus.NEW);
    }

    private Long resolveProductId(Long companyId, ParsedEDocument.Line l) {
        for (String code : new String[] {l.gtin(), l.sellerItemCode(), l.buyerItemCode()}) {
            if (code == null || code.isBlank()) {
                continue;
            }
            Optional<Product> byCode = productRepository
                    .findByCompanyIdAndStockCodeAndIsDeletedFalse(companyId, code.trim());
            if (byCode.isPresent()) {
                return byCode.get().getId();
            }
            var byBarcode = productBarcodeRepository
                    .findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, code.trim());
            if (byBarcode.isPresent()) {
                return byBarcode.get().getProductId();
            }
        }
        return null;
    }

    // ─────────────────────────────── iç: TASLAK belge üretimi ───────────────────────────────

    private PurchaseInvoice buildDraftPurchaseInvoice(InboundEDocument doc, Long supplierId, Long warehouseId,
            LocalDate dueDate, Map<Integer, Long> productMap) {
        ParsedEDocument.Invoice inv = fromJson(doc.getParsedJson(), ParsedEDocument.Invoice.class);
        Long companyId = doc.getCompanyId();

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(companyId);
        invoice.setInvoiceNumber(inv.documentNumber() != null && !inv.documentNumber().isBlank()
                ? inv.documentNumber()
                : documentNumberGenerator.generate(companyId, NumeratorObjectType.PURCHASE_INVOICE,
                        null, "ALS", "PURCHASE_INVOICE"));
        // aynı tedarikçiden aynı belge no daha önce girildiyse çakışmayı önle (gerçek fatura no)
        if (purchaseInvoiceRepository.existsByCompanyIdAndSupplierIdAndInvoiceNumberAndIsDeletedFalse(
                companyId, supplierId, invoice.getInvoiceNumber())) {
            throw new BusinessRuleViolationException(
                    "Bu tedarikçiden '" + invoice.getInvoiceNumber() + "' numaralı fatura zaten kayıtlı.");
        }
        invoice.setSupplierId(supplierId);
        invoice.setWarehouseId(warehouseId);
        invoice.setInvoiceDate(inv.issueDate() != null ? inv.issueDate() : LocalDate.now());
        invoice.setDueDate(dueDate);
        invoice.setCurrency(inv.currency() == null ? "TRY" : inv.currency());
        invoice.setInvoiceProfile(inv.profileId());
        invoice.setInvoiceType(inv.invoiceTypeCode());
        invoice.setOrderNumber(blankNull(inv.orderNumber()));
        invoice.setWaybillNumber(blankNull(inv.despatchNumber()));
        invoice.setEfaturaProvider(doc.getProviderCode());
        invoice.setEfaturaUuid(doc.getIntegratorUuid());
        invoice.setEfaturaStatus(EfaturaStatus.NONE);
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setNotes(("Gelen e-Belge'den içe aktarıldı (ETTN: " + doc.getIntegratorUuid() + ")"
                + (inv.note() != null ? " — " + inv.note() : "")));

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal withholding = BigDecimal.ZERO;
        List<ParsedEDocument.Line> lines = inv.lines();
        for (int i = 0; i < lines.size(); i++) {
            ParsedEDocument.Line l = lines.get(i);
            Long productId = productMap != null && productMap.get(i) != null
                    ? productMap.get(i) : resolveProductId(companyId, l);

            PurchaseInvoiceItem item = new PurchaseInvoiceItem();
            item.setPurchaseInvoice(invoice);
            item.setProductId(productId);
            item.setQuantity(nz(l.quantity(), BigDecimal.ONE));
            item.setUnitPrice(nz(l.unitPrice(), BigDecimal.ZERO));
            item.setVatRate(l.vatRate() != null ? l.vatRate() : new BigDecimal("20"));
            item.setUnitCode(l.unitCode());
            BigDecimal lineNet = l.lineExtensionAmount() != null
                    ? l.lineExtensionAmount()
                    : item.getQuantity().multiply(item.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineVat = l.vatAmount() != null
                    ? l.vatAmount()
                    : lineNet.multiply(item.getVatRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            item.setLineTotal(lineNet.add(lineVat));
            invoice.getItems().add(item);
            net = net.add(lineNet);
            vat = vat.add(lineVat);
        }
        if (inv.withholdingTotal() != null) {
            withholding = inv.withholdingTotal();
        }
        invoice.setNetTotal(inv.lineExtensionAmount() != null ? inv.lineExtensionAmount() : net.setScale(2, RoundingMode.HALF_UP));
        invoice.setVatTotal(inv.taxTotal() != null && inv.taxTotal().signum() > 0
                ? inv.taxTotal() : vat.setScale(2, RoundingMode.HALF_UP));
        invoice.setWithholdingTaxTotal(withholding);
        BigDecimal grand = inv.payableAmount() != null
                ? inv.payableAmount()
                : invoice.getNetTotal().add(invoice.getVatTotal()).subtract(withholding);
        invoice.setGrandTotal(grand);
        invoice.setRemainingBalance(grand);

        return purchaseInvoiceRepository.save(invoice);
    }

    private DeliveryNote buildDraftPurchaseDeliveryNote(InboundEDocument doc, Long supplierId, Long warehouseId,
            Map<Integer, Long> productMap) {
        ParsedEDocument.Despatch d = fromJson(doc.getParsedJson(), ParsedEDocument.Despatch.class);
        Long companyId = doc.getCompanyId();

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(companyId);
        dn.setDirection(Direction.PURCHASE);
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(supplierId);
        dn.setWarehouseId(warehouseId);
        dn.setDeliveryNoteNumber(documentNumberGenerator.generate(companyId,
                NumeratorObjectType.PURCHASE_DELIVERY_NOTE, "PURCH_DN_NUMBERING_FORMAT", "GIRS",
                NumeratorObjectType.PURCHASE_DELIVERY_NOTE.name()));
        dn.setDeliveryDate(d.issueDate() != null ? d.issueDate() : LocalDate.now());
        if (d.actualDespatchDate() != null) {
            dn.setActualShipDate(d.actualDespatchDate().atStartOfDay());
        }
        dn.setVehiclePlate(blankNull(d.plateNumber()));
        dn.setCarrierTaxNumber(blankNull(d.carrierVkn()));
        dn.setCarrierTitle(blankNull(d.carrierName()));
        dn.setEttn(doc.getIntegratorUuid());
        dn.setStatus(DeliveryNoteStatus.OPEN);
        dn.setState(DeliveryNoteState.TASLAK);

        List<ParsedEDocument.Line> lines = d.lines();
        for (int i = 0; i < lines.size(); i++) {
            ParsedEDocument.Line l = lines.get(i);
            Long productId = productMap != null && productMap.get(i) != null
                    ? productMap.get(i) : resolveProductId(companyId, l);
            DeliveryNoteItem item = new DeliveryNoteItem();
            item.setDeliveryNote(dn);
            item.setProductId(productId);
            item.setQuantity(nz(l.quantity(), BigDecimal.ONE));
            item.setUnitPrice(nz(l.unitPrice(), BigDecimal.ZERO));
            item.setUnitCode(l.unitCode());
            item.setVatRate(l.vatRate());
            item.setNotes(blankNull(l.note()));
            dn.getItems().add(item);
        }
        return deliveryNoteRepository.save(dn);
    }

    // ─────────────────────────────── ortak yardımcılar ───────────────────────────────

    private InboundEDocument getOwned(Long companyId, Long id) {
        return inboundRepository.findById(id)
                .filter(d -> companyId.equals(d.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Gelen e-Belge bulunamadı: id=" + id));
    }

    private static void guardNotConsumed(InboundEDocument doc) {
        if (doc.getStatus() == InboundEDocumentStatus.IMPORTED
                || doc.getStatus() == InboundEDocumentStatus.AUTO_DRAFTED) {
            throw new BusinessRuleViolationException(
                    "Bu belgeden zaten bir kayıt oluşturulmuş; önce o kaydı iptal edin.");
        }
    }

    @SuppressWarnings("unchecked")
    private List<ParsedEDocument.Line> parsedLines(InboundEDocument doc) {
        try {
            if (doc.getDocumentKind() == InboundEDocumentKind.INVOICE) {
                return fromJson(doc.getParsedJson(), ParsedEDocument.Invoice.class).lines();
            }
            return fromJson(doc.getParsedJson(), ParsedEDocument.Despatch.class).lines();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private String toJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }

    private <T> T fromJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Ayrıştırılmış belge verisi okunamadı: " + e.getMessage());
        }
    }

    private static BigDecimal nz(BigDecimal v, BigDecimal dflt) {
        return v == null ? dflt : v;
    }

    private static String blankNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
