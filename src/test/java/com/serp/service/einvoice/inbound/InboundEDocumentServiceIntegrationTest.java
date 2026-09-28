package com.serp.service.einvoice.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.Direction;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.edocument.InboundEDocument;
import com.serp.domain.edocument.InboundEDocumentKind;
import com.serp.domain.edocument.InboundEDocumentStatus;
import com.serp.domain.inventory.Product;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.PurchaseOrderStatus;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SupplierProductMappingRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.UserRepository;
import com.serp.service.AuditLogService;
import com.serp.service.DeliveryNoteInvoiceLinkService;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind;
import com.serp.service.einvoice.UblXmlBuilder;
import com.serp.security.AuthenticatedPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 156 - gelen e-Belge staging + tedarikçi/ürün eşleme + tam eşleşmede
 * otomatik TASLAK Alış Faturası. Gerçek PostgreSQL, {@code @Transactional} rollback;
 * entegratör istemcisi mock (ağ YOK).
 */
@SpringBootTest
@Transactional
class InboundEDocumentServiceIntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired InboundEDocumentService service;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired UblXmlBuilder ublXmlBuilder;
    @Autowired SupplierProductMappingRepository supplierProductMappingRepository;
    @Autowired PurchaseOrderRepository purchaseOrderRepository;
    @Autowired UserRepository userRepository;
    @Autowired DeliveryNoteRepository deliveryNoteRepository;
    @Autowired DeliveryNoteInvoiceLinkService deliveryNoteInvoiceLinkService;

    @Autowired com.serp.repository.IntegrationConfigRepository integrationConfigRepository;

    /** V232 boş "hayalet" GENERIC satırını sildi; servis aktif bir e-Dönüşüm yapılandırması ister - testin transaction'ında eklenir. */
    @BeforeEach
    void activeIntegrator() {
        if (integrationConfigRepository.findByCompanyIdAndCategoryAndActiveTrue(COMPANY, com.serp.domain.integration.IntegrationCategory.E_TRANSFORMATION).isEmpty()) {
            com.serp.domain.integration.IntegrationConfig cfg = new com.serp.domain.integration.IntegrationConfig();
            cfg.setCompanyId(COMPANY);
            cfg.setCategory(com.serp.domain.integration.IntegrationCategory.E_TRANSFORMATION);
            cfg.setProviderCode("GENERIC");
            cfg.setName("Test e-Dönüşüm Entegratörü");
            cfg.setActive(true);
            integrationConfigRepository.save(cfg);
        }
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /** bkz. EDocumentControllerTest#auth() ile AYNI desen - PROGRESS madde 162 FAZ 5'in
     * `OrderInvoiceLinkService`/`DeliveryNoteInvoiceLinkService`'teki audit çağrıları
     * `CurrentUser.get()` okur; bu servisler burada (bir controller ARACILIĞIYLA değil)
     * doğrudan çağrıldığından SecurityContext elle kurulmalı. */
    private void auth() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "test.sealer", UserRole.MUHASEBECI, 0L), "x", List.of()));
    }

    private Long persistUser(String username) {
        User user = new User();
        user.setCompanyId(COMPANY);
        user.setUsername(username);
        user.setFullName("Test User");
        user.setRole(UserRole.MUHASEBECI);
        return userRepository.save(user).getId();
    }

    @MockBean EInvoiceIntegratorClient integratorClient;
    // bkz. PROGRESS madde 161 FAZ 7 - AuditLogService.info() REQUIRES_NEW kullanır (bilinçli,
    // AuditLog sınıf yorumuna bkz.); test @Transactional rollback'i ile AYRI bir DB bağlantısında
    // koşar, bu yüzden test transaction'ı içinde henüz COMMIT edilmemiş bir users satırını
    // GÖREMEZ - EdefterModelF1IntegrationTest ile AYNI desen: gerçek DB yazısı yerine mock'lanır.
    @MockBean AuditLogService auditLogService;

    private Supplier anySupplierWithTaxNumber() {
        return supplierRepository.findByCompanyIdAndIsDeletedFalse(COMPANY).stream()
                .filter(s -> s.getTaxNumber() != null && s.getTaxNumber().length() >= 10)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Test için vergi no'lu tedarikçi yok"));
    }

    private Product anyProduct() {
        return productRepository.findByCompanyIdAndIsDeletedFalse(COMPANY).stream()
                .filter(p -> p.getStockCode() != null && !p.getStockCode().isBlank())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Test için ürün yok"));
    }

    private String invoiceUbl(String uuid, String supplierVkn, String lineStockCode) {
        return invoiceUblWithOrder(uuid, supplierVkn, lineStockCode, null);
    }

    /** bkz. PROGRESS madde 161 FAZ 8 - {@link #invoiceUbl} ile AYNI, yalnız UBL OrderReference
     * (sipariş no) ayarlanabilir (tutar toleransı testleri için). */
    private String invoiceUblWithOrder(String uuid, String supplierVkn, String lineStockCode, String orderNumber) {
        var line = new UblXmlBuilder.Line(lineStockCode, "Gelen Test Ürünü", "Adet",
                new BigDecimal("4"), new BigDecimal("250.00"),
                new BigDecimal("1000.00"), new BigDecimal("20"), new BigDecimal("200.00"));
        var supplier = new UblXmlBuilder.Party(supplierVkn, "Gönderen Tedarikçi A.Ş.", "Test V.D.",
                "Cadde No:1", "Türkiye", "İstanbul", "Merkez");
        var customer = new UblXmlBuilder.Party("1111111111", "Biz A.Ş.", "Merkez V.D.",
                "Sokak No:2", "Türkiye", "Ankara", "Çankaya");
        var doc = new UblXmlBuilder.InvoiceUbl(
                "GIB" + System.nanoTime(), uuid, LocalDate.now(),
                "SATIS", "TICARIFATURA", "TRY", null,
                supplier, customer, List.of(line),
                new BigDecimal("1000.00"), new BigDecimal("200.00"), new BigDecimal("1200.00"),
                BigDecimal.ZERO, BigDecimal.ZERO,
                null, null, null, null, null,
                orderNumber, null, null, null,
                null);
        return ublXmlBuilder.buildInvoiceXml(doc);
    }

    @Test
    void stagesInvoiceMatchesSupplierAndAutoDraftsWhenFullyMatched() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();
        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUbl(uuid, supplier.getTaxNumber(), product.getStockCode());

        when(integratorClient.fetchInboxXml(eq(COMPANY), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);

        assertThat(doc.getId()).isNotNull();
        assertThat(doc.getSenderVkn()).isEqualTo(supplier.getTaxNumber());
        assertThat(doc.getMatchedSupplierId()).isEqualTo(supplier.getId());
        assertThat(doc.isAllLinesMatched()).isTrue();
        assertThat(doc.getStatus()).isEqualTo(InboundEDocumentStatus.AUTO_DRAFTED);
        assertThat(doc.getCreatedPurchaseInvoiceId()).isNotNull();

        PurchaseInvoice inv = purchaseInvoiceRepository.findById(doc.getCreatedPurchaseInvoiceId()).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(DocumentStatus.DRAFT);
        assertThat(inv.getSupplierId()).isEqualTo(supplier.getId());
        assertThat(inv.getEfaturaUuid()).isEqualTo(uuid);
        assertThat(inv.getGrandTotal()).isEqualByComparingTo("1200.00");
        assertThat(inv.getItems()).hasSize(1);
        assertThat(inv.getItems().get(0).getProductId()).isEqualTo(product.getId());
        assertThat(inv.getItems().get(0).getQuantity()).isEqualByComparingTo("4");
    }

    @Autowired com.serp.repository.PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;

    @Test
    void invoiceDespatchNumber_linksExistingOpenPurchaseDeliveryNote_soStockIsNotEnteredTwice() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();
        String uuid = UUID.randomUUID().toString();
        String despatchNo = "IRS-AUTO-" + System.nanoTime();

        com.serp.domain.deliverynote.DeliveryNote dn = new com.serp.domain.deliverynote.DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(com.serp.domain.common.Direction.PURCHASE);
        dn.setDeliveryNoteNumber(despatchNo);
        dn.setPartyType(com.serp.domain.common.PartyType.SUPPLIER);
        dn.setPartyId(supplier.getId());
        dn.setDeliveryDate(LocalDate.now());
        dn.setStatus(com.serp.domain.deliverynote.DeliveryNoteStatus.OPEN);
        com.serp.domain.deliverynote.DeliveryNoteItem dni = new com.serp.domain.deliverynote.DeliveryNoteItem();
        dni.setProductId(product.getId());
        dni.setQuantity(new BigDecimal("4"));
        dni.setUnitPrice(new BigDecimal("250.00"));
        dni.setDeliveryNote(dn);
        dn.getItems().add(dni);
        Long dnId = deliveryNoteRepository.save(dn).getId();

        String xml = invoiceUbl(uuid, supplier.getTaxNumber(), product.getStockCode()).replace(
                "<cbc:IssueDate>", "<cac:DespatchDocumentReference><cbc:ID>" + despatchNo + "</cbc:ID><cbc:IssueDate>" + LocalDate.now() + "</cbc:IssueDate></cac:DespatchDocumentReference><cbc:IssueDate>");
        when(integratorClient.fetchInboxXml(eq(COMPANY), any(), eq(uuid))).thenReturn(xml);
        auth();

        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);

        assertThat(doc.getCreatedPurchaseInvoiceId()).isNotNull();
        assertThat(purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(doc.getCreatedPurchaseInvoiceId()))
                .anyMatch(j -> dnId.equals(j.getId().getDeliveryNoteId()));
    }

    @Test
    void isIdempotentOnDuplicateUuid() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();
        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUbl(uuid, supplier.getTaxNumber(), product.getStockCode());
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument first = service.stageByUuid(COMPANY, InboundEDocumentKind.INVOICE, uuid);
        InboundEDocument second = service.stageByUuid(COMPANY, InboundEDocumentKind.INVOICE, uuid);

        assertThat(second.getId()).isEqualTo(first.getId());
    }

    /**
     * bkz. PROGRESS madde 161 FAZ 5 - kullanıcının "İptal Edilmiş Belgenin E-Belge Numarası ve
     * UUID Yönetimi" talebinin doğrulanması: bir ETTN (integrator_uuid) veritabanına bir kez
     * girdiyse, kayıt REJECTED (veya CANCELLED benzeri) olsa DAHİ tekil kalmaya devam etmeli -
     * aynı ETTN ile YENİ bir kayıt oluşturulamaz. {@code ux_inbound_edoc_company_uuid} (V?)
     * zaten status'tan bağımsız (WHERE'siz) UNIQUE; bu test hem DB kısıtını hem servis
     * seviyesindeki idempotency kontrolünü ({@code existsByCompanyIdAndIntegratorUuid}, status
     * filtresi UYGULAMAZ) birlikte kilitler.
     */
    @Test
    void rejectedDocumentStillBlocksReimportWithSameUuid() {
        Supplier supplier = anySupplierWithTaxNumber();
        String uuid = UUID.randomUUID().toString();
        // bkz. unmatchedProductStaysMatchedNotAutoDrafted - kasıtlı olarak EŞLEŞMEYEN stok kodu:
        // belge MATCHED'de kalır (AUTO_DRAFTED/IMPORTED olmaz), reject() guardNotConsumed'e takılmaz.
        String xml = invoiceUbl(uuid, supplier.getTaxNumber(), "NO-SUCH-STOCK-CODE-" + System.nanoTime());
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument first = service.stageByUuid(COMPANY, InboundEDocumentKind.INVOICE, uuid);
        assertThat(first.getStatus()).isEqualTo(InboundEDocumentStatus.MATCHED);
        InboundEDocument rejected = service.reject(COMPANY, first.getId(), "Test - yanlış belge");
        assertThat(rejected.getStatus()).isEqualTo(InboundEDocumentStatus.REJECTED);

        // Aynı ETTN entegratörden TEKRAR gelse (ör. tekrar poll edilse) - REJECTED olmasına
        // rağmen yeni bir kayıt OLUŞTURULMAMALI, mevcut (reddedilmiş) kayıt döner.
        InboundEDocument reImported = service.stageByUuid(COMPANY, InboundEDocumentKind.INVOICE, uuid);
        assertThat(reImported.getId()).isEqualTo(first.getId());
        assertThat(reImported.getStatus()).isEqualTo(InboundEDocumentStatus.REJECTED);
    }

    @Test
    void unmatchedProductStaysMatchedNotAutoDrafted() {
        Supplier supplier = anySupplierWithTaxNumber();
        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUbl(uuid, supplier.getTaxNumber(), "NO-SUCH-STOCK-CODE-" + System.nanoTime());
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);

        assertThat(doc.getMatchedSupplierId()).isEqualTo(supplier.getId());
        assertThat(doc.isAllLinesMatched()).isFalse();
        assertThat(doc.getStatus()).isEqualTo(InboundEDocumentStatus.MATCHED);
        assertThat(doc.getCreatedPurchaseInvoiceId()).isNull();
    }

    @Test
    void manualImportBuildsDraftWithLineProductOverride() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();
        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUbl(uuid, "0000000000", "UNKNOWN-" + System.nanoTime()); // hiçbir şey eşleşmesin
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);
        assertThat(doc.getStatus()).isEqualTo(InboundEDocumentStatus.NEW);

        InboundEDocument imported = service.importDocument(COMPANY, doc.getId(),
                new InboundEDocumentService.ImportOverrides(supplier.getId(), null, LocalDate.now().plusDays(30),
                        java.util.Map.of(0, product.getId())),
                persistUser("importer.1"));

        assertThat(imported.getStatus()).isEqualTo(InboundEDocumentStatus.IMPORTED);
        PurchaseInvoice inv = purchaseInvoiceRepository.findById(imported.getCreatedPurchaseInvoiceId()).orElseThrow();
        assertThat(inv.getSupplierId()).isEqualTo(supplier.getId());
        assertThat(inv.getItems().get(0).getProductId()).isEqualTo(product.getId());
    }

    /**
     * bkz. PROGRESS madde 161 FAZ 7 (BR-04 - tedarikçi-ürün eşleştirme hafızası). Kullanıcı ilk
     * belgede GTIN/kod eşleşmeyen bir satır için elle ürün seçtiğinde, bu (tedarikçi, ürün adı) →
     * ürün eşleştirmesi öğrenilir; AYNI tedarikçiden AYNI ürün adıyla gelen SONRAKİ bir belgede
     * artık elle seçim yapılmadan OTOMATİK eşleşir (tam eşleşme → AUTO_DRAFTED).
     */
    @Test
    void manualOverrideLearnsSupplierProductMapping_appliedAutomaticallyOnNextDocument() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();

        // 1) İlk belge: stok kodu/GTIN eşleşmiyor - kullanıcı elle "Gelen Test Ürünü" için ürünü seçer.
        String uuid1 = UUID.randomUUID().toString();
        String xml1 = invoiceUbl(uuid1, supplier.getTaxNumber(), "UNKNOWN-" + System.nanoTime());
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid1))).thenReturn(xml1);
        InboundEDocument doc1 = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid1, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);
        assertThat(doc1.isAllLinesMatched()).isFalse();

        Long importerId = persistUser("importer.2");
        service.importDocument(COMPANY, doc1.getId(),
                new InboundEDocumentService.ImportOverrides(supplier.getId(), null, null,
                        java.util.Map.of(0, product.getId())),
                importerId);

        var mapping = supplierProductMappingRepository
                .findByCompanyIdAndSupplierIdAndSupplierProductNameIgnoreCase(COMPANY, supplier.getId(), "Gelen Test Ürünü")
                .orElseThrow();
        assertThat(mapping.getProductId()).isEqualTo(product.getId());
        assertThat(mapping.getCreatedBy()).isEqualTo(importerId);

        // 2) İkinci belge: AYNI tedarikçi + AYNI ürün adı, YİNE kod eşleşmiyor - ama artık
        // öğrenilmiş eşleştirme sayesinde OTOMATİK tam eşleşir (elle seçim GEREKMEZ).
        String uuid2 = UUID.randomUUID().toString();
        String xml2 = invoiceUbl(uuid2, supplier.getTaxNumber(), "STILL-UNKNOWN-" + System.nanoTime());
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid2))).thenReturn(xml2);
        InboundEDocument doc2 = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid2, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);

        assertThat(doc2.isAllLinesMatched()).isTrue();
        assertThat(doc2.getStatus()).isEqualTo(InboundEDocumentStatus.AUTO_DRAFTED);
        PurchaseInvoice inv2 = purchaseInvoiceRepository.findById(doc2.getCreatedPurchaseInvoiceId()).orElseThrow();
        assertThat(inv2.getItems().get(0).getProductId()).isEqualTo(product.getId());
    }

    // ─────────────────────────── PROGRESS madde 161 FAZ 8 (tutar toleransı) ───────────────────────────

    /** Gelen fatura (1200,00 TL) eşleştiği sipariş (1195,00 TL) tutarından yalnızca 5 TL sapıyor -
     * varsayılan 10 TL toleransı içinde - otomatik taslak ENGELLENMEZ. */
    @Test
    void invoiceWithinAmountTolerance_stillAutoDrafts() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();
        String orderNumber = "SAS-TOL-" + System.nanoTime();
        persistPurchaseOrder(supplier, orderNumber, new BigDecimal("1195.00"));

        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUblWithOrder(uuid, supplier.getTaxNumber(), product.getStockCode(), orderNumber);
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);

        assertThat(doc.getMatchedOrderId()).isNotNull();
        assertThat(doc.getStatus()).isEqualTo(InboundEDocumentStatus.AUTO_DRAFTED);
        assertThat(doc.getErrorMessage()).isNull();
    }

    /** Gelen fatura (1200,00 TL) eşleştiği sipariş (1000,00 TL) tutarından 200 TL sapıyor - hem
     * mutlak (10 TL) hem yüzde (%1) toleransını AŞIYOR - otomatik taslak ENGELLENİR, belge
     * MATCHED'de kalır, kullanıcıya net bir uyarı mesajı bırakılır. */
    @Test
    void invoiceExceedingAmountTolerance_blocksAutoDraftWithWarning() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();
        String orderNumber = "SAS-TOL-" + System.nanoTime();
        persistPurchaseOrder(supplier, orderNumber, new BigDecimal("1000.00"));

        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUblWithOrder(uuid, supplier.getTaxNumber(), product.getStockCode(), orderNumber);
        when(integratorClient.fetchInboxXml(anyLong(), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);

        assertThat(doc.getMatchedOrderId()).isNotNull();
        assertThat(doc.isAllLinesMatched()).isTrue(); // kalemler eşleşti, yalnız TUTAR toleransı aştı
        assertThat(doc.getStatus()).isEqualTo(InboundEDocumentStatus.MATCHED);
        assertThat(doc.getCreatedPurchaseInvoiceId()).isNull();
        assertThat(doc.getErrorMessage()).contains("Tutar Toleransı Aşıldı");
    }

    // ─────────────────────────── PROGRESS madde 162 FAZ 6 ("Taslak Fatura Mühürleme") ───────────────────────────

    /** Elle girilmiş bir taslak fatura ile (aynı tedarikçi, tarih penceresi + tutar toleransı
     * içinde) gelen bir e-Fatura eşleştiğinde otomatik taslak ATLANIR, belge MATCH_CANDIDATE'e
     * geçer ve adayın id'si işaretlenir - asla sessiz/otomatik birleştirme YAPILMAZ. */
    @Test
    void manualDraftBecomesMatchCandidate_whenSupplierAndAmountAndDateMatch() {
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();

        PurchaseInvoice manualDraft = new PurchaseInvoice();
        manualDraft.setCompanyId(COMPANY);
        manualDraft.setSupplierId(supplier.getId());
        manualDraft.setInvoiceNumber("KAGIT-" + System.nanoTime());
        manualDraft.setInvoiceDate(LocalDate.now());
        manualDraft.setStatus(DocumentStatus.DRAFT);
        manualDraft.setCurrency("TRY");
        manualDraft.setCreatedAt(LocalDateTime.now());
        manualDraft.setGrandTotal(new BigDecimal("1200.00"));
        manualDraft.setNetTotal(new BigDecimal("1000.00"));
        manualDraft.setVatTotal(new BigDecimal("200.00"));
        PurchaseInvoiceItem manualItem = new PurchaseInvoiceItem();
        manualItem.setPurchaseInvoice(manualDraft);
        manualItem.setProductId(product.getId());
        manualItem.setQuantity(BigDecimal.ONE);
        manualItem.setUnitPrice(new BigDecimal("1000.00"));
        manualItem.setVatRate(new BigDecimal("20"));
        manualDraft.getItems().add(manualItem);
        manualDraft = purchaseInvoiceRepository.save(manualDraft);

        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUbl(uuid, supplier.getTaxNumber(), product.getStockCode());
        when(integratorClient.fetchInboxXml(eq(COMPANY), any(), eq(uuid))).thenReturn(xml);

        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);

        assertThat(doc.getStatus()).isEqualTo(InboundEDocumentStatus.MATCH_CANDIDATE);
        assertThat(doc.getMatchedManualInvoiceId()).isEqualTo(manualDraft.getId());
        assertThat(doc.getCreatedPurchaseInvoiceId()).isNull(); // otomatik taslak ATLANDI
    }

    /** Mührürleme'nin en riskli adımı: hedef taslağın ÖNCEDEN bir İrsaliye'den (Belge Çağır)
     * gelen kalemi/bağlantısı varsa, kalemler silinip e-Fatura verisiyle üzerine yazılmadan ÖNCE
     * bu bağlantı geri alınmalı (İrsaliye OPEN'a dönmeli) - aksi halde İrsaliye kalıcı olarak
     * INVOICED'te sıkışır. Ayrıca: aynı satır/id korunur (yeni PurchaseInvoice AÇILMAZ), kalemler
     * ve toplamlar e-Fatura'nın gerçek verisiyle değişir, sealedFromInboundDocumentId/At/By set
     * edilir, gelen e-Belge SEALED'e geçer. */
    @Test
    void seal_overwritesManualDraftWithEInvoiceData_andRevertsExistingDeliveryNoteLink() {
        auth();
        Supplier supplier = anySupplierWithTaxNumber();
        Product product = anyProduct();

        DeliveryNote dn = new DeliveryNote();
        dn.setCompanyId(COMPANY);
        dn.setDirection(Direction.PURCHASE);
        dn.setPartyType(PartyType.SUPPLIER);
        dn.setPartyId(supplier.getId());
        dn.setDeliveryNoteNumber("GIRS-SEAL-" + System.nanoTime());
        dn.setDeliveryDate(LocalDate.now());
        dn.setStatus(DeliveryNoteStatus.OPEN);
        dn.setState(DeliveryNoteState.ONAYLANDI);
        DeliveryNoteItem dnItem = new DeliveryNoteItem();
        dnItem.setDeliveryNote(dn);
        dnItem.setProductId(product.getId());
        dnItem.setQuantity(BigDecimal.ONE);
        dnItem.setUnitPrice(new BigDecimal("1000.00"));
        dn.getItems().add(dnItem);
        dn = deliveryNoteRepository.save(dn);

        PurchaseInvoice manualDraft = new PurchaseInvoice();
        manualDraft.setCompanyId(COMPANY);
        manualDraft.setSupplierId(supplier.getId());
        manualDraft.setInvoiceNumber("KAGIT-" + System.nanoTime());
        manualDraft.setInvoiceDate(LocalDate.now());
        manualDraft.setStatus(DocumentStatus.DRAFT);
        manualDraft.setEfaturaStatus(EfaturaStatus.NONE);
        manualDraft.setCurrency("TRY");
        manualDraft.setCreatedAt(LocalDateTime.now());
        manualDraft.setGrandTotal(new BigDecimal("1200.00"));
        manualDraft.setNetTotal(new BigDecimal("1000.00"));
        manualDraft.setVatTotal(new BigDecimal("200.00"));
        PurchaseInvoiceItem manualItem = new PurchaseInvoiceItem();
        manualItem.setPurchaseInvoice(manualDraft);
        manualItem.setProductId(product.getId());
        manualItem.setQuantity(BigDecimal.ONE);
        manualItem.setUnitPrice(new BigDecimal("1000.00"));
        manualItem.setVatRate(new BigDecimal("20"));
        manualItem.setSourceDeliveryNoteItemId(dnItem.getId());
        manualDraft.getItems().add(manualItem);
        manualDraft = purchaseInvoiceRepository.save(manualDraft);
        Long targetId = manualDraft.getId();

        // "Belge Çağır" ile kurulmuş gerçek bağlantıyı simüle et: İrsaliye INVOICED'e döner.
        deliveryNoteInvoiceLinkService.sync(purchaseInvoiceRepository.findById(targetId).orElseThrow());
        assertThat(deliveryNoteRepository.findById(dn.getId()).orElseThrow().getStatus())
                .isEqualTo(DeliveryNoteStatus.INVOICED);

        String uuid = UUID.randomUUID().toString();
        String xml = invoiceUbl(uuid, supplier.getTaxNumber(), product.getStockCode());
        when(integratorClient.fetchInboxXml(eq(COMPANY), any(), eq(uuid))).thenReturn(xml);
        InboundEDocument doc = service.stageDocument(
                COMPANY, InboundEDocumentKind.INVOICE, uuid, "UYUMSOFT", DocumentKind.PURCHASE_INVOICE);
        assertThat(doc.getStatus()).isEqualTo(InboundEDocumentStatus.MATCH_CANDIDATE);
        assertThat(doc.getMatchedManualInvoiceId()).isEqualTo(targetId);

        Long userId = persistUser("sealer.1");
        InboundEDocument sealed = service.seal(COMPANY, doc.getId(), targetId, userId);

        assertThat(sealed.getStatus()).isEqualTo(InboundEDocumentStatus.SEALED);
        assertThat(sealed.getCreatedPurchaseInvoiceId()).isEqualTo(targetId);

        // Kritik: bağlı İrsaliye OPEN'a geri dönmüş olmalı (kalıcı sıkışma YOK).
        assertThat(deliveryNoteRepository.findById(dn.getId()).orElseThrow().getStatus())
                .isEqualTo(DeliveryNoteStatus.OPEN);

        PurchaseInvoice result = purchaseInvoiceRepository.findById(targetId).orElseThrow();
        assertThat(result.getId()).isEqualTo(targetId); // AYNI satır/id - yeni kayıt AÇILMADI
        assertThat(result.getSealedFromInboundDocumentId()).isEqualTo(doc.getId());
        assertThat(result.getSealedBy()).isEqualTo(userId);
        assertThat(result.getSealedAt()).isNotNull();
        assertThat(result.getEfaturaUuid()).isEqualTo(uuid);
        assertThat(result.getGrandTotal()).isEqualByComparingTo("1200.00");
        assertThat(result.getItems()).hasSize(1);
        // Mühürlenmiş kalemin artık İrsaliye kaynağı YOK (gerçek e-Fatura satırından geldi).
        assertThat(result.getItems().get(0).getSourceDeliveryNoteItemId()).isNull();
    }

    private PurchaseOrder persistPurchaseOrder(Supplier supplier, String orderNumber, BigDecimal grandTotal) {
        PurchaseOrder po = new PurchaseOrder();
        po.setCompanyId(COMPANY);
        po.setSupplierId(supplier.getId());
        po.setOrderNumber(orderNumber);
        po.setOrderDate(LocalDate.now());
        po.setCreatedAt(java.time.LocalDateTime.now());
        po.setUpdatedAt(java.time.LocalDateTime.now());
        po.setStatus(PurchaseOrderStatus.APPROVED);
        po.setCurrency("TRY");
        po.setGrandTotal(grandTotal);
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setVatRate(new java.math.BigDecimal("20"));
        item.setProductId(anyProduct().getId());
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(grandTotal);
        item.setOrder(po);
        po.getItems().add(item);
        return purchaseOrderRepository.save(po);
    }
}
