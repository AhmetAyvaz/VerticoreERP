package com.serp.web;

import com.serp.domain.inventory.BarcodeSourceType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductBarcode;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.CategoryService;
import com.serp.service.DeletePolicyService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.NumeratorService;
import com.serp.service.ProductBarcodeUpsertService;
import com.serp.web.dto.CategoryDto;
import com.serp.web.dto.ProductBarcodeDto;
import com.serp.web.dto.ProductDto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS3.1/SS3.2 (Urun Karti Tanimlama ve Stok/Urun Listesi). */
@RestController
@RequestMapping("/api/inventory/products")
public class ProductController {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.UnitRepository unitRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.ProductAccountMappingService productAccountMappingService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    private static final String SCREEN_KEY = "inventory.products.form";

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final DeletePolicyService deletePolicyService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final CategoryService categoryService;
    private final NumeratorService numeratorService;
    private final ProductBarcodeRepository productBarcodeRepository;
    private final ProductBarcodeUpsertService productBarcodeUpsertService;
    private final com.serp.service.SystemParameterService systemParameterService;
    private final com.serp.repository.ProductUnitRepository productUnitRepository;
    private final com.serp.repository.WarehouseStockRepository warehouseStockRepository;
    private final com.serp.repository.ConsignmentBalanceRepository consignmentBalanceRepository;
    private final com.serp.repository.ProductImageRepository productImageRepository;
    private final com.serp.repository.ProductTypeRepository productTypeRepository;

    public ProductController(
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository,
            DeletePolicyService deletePolicyService,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            CategoryService categoryService,
            NumeratorService numeratorService,
            ProductBarcodeRepository productBarcodeRepository,
            ProductBarcodeUpsertService productBarcodeUpsertService,
            com.serp.service.SystemParameterService systemParameterService,
            com.serp.repository.ProductUnitRepository productUnitRepository,
            com.serp.repository.WarehouseStockRepository warehouseStockRepository,
            com.serp.repository.ConsignmentBalanceRepository consignmentBalanceRepository,
            com.serp.repository.ProductImageRepository productImageRepository,
            com.serp.repository.ProductTypeRepository productTypeRepository) {
        this.productTypeRepository = productTypeRepository;
        this.productImageRepository = productImageRepository;
        this.warehouseStockRepository = warehouseStockRepository;
        this.consignmentBalanceRepository = consignmentBalanceRepository;
        this.productUnitRepository = productUnitRepository;
        this.systemParameterService = systemParameterService;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.deletePolicyService = deletePolicyService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.categoryService = categoryService;
        this.numeratorService = numeratorService;
        this.productBarcodeRepository = productBarcodeRepository;
        this.productBarcodeUpsertService = productBarcodeUpsertService;
    }

    /**
     * bkz. GÖREV bölüm 3.C.2 - "Pasif kategorideki ürünler yeni fatura/irsaliye oluşturma
     * seçim ekranlarında gizlenecektir; ancak geçmişe dönük kayıtlarda görünür kalmaya devam
     * edecektir." `activeCategoryOnly=true` yalnızca Satış/Satın Alma Faturası ve İrsaliye
     * OLUŞTURMA formlarındaki canlı ürün seçicileri tarafından gönderilir (bkz. ilgili React
     * bileşenleri) - Stok/Ürün Listesi (Kurulum-bitişik ana liste) ve geçmiş kayıt ekranları
     * bu parametreyi hiç göndermez, dolayısıyla HER ZAMAN tüm ürünleri görür (veri kaybı yok).
     *
     * <p>{@code warehouseId} - depo bazlı gerçek stok testi bulgusu: yalnızca SATIŞ yönlü seçim
     * ekranları (Sipariş/Teklif/Fatura) gönderir - "bu depoda fiilen stoğu (&gt;0) olmayan ürün
     * satılamaz/sevk edilemez" ilkesiyle listeyi daraltır. Satın Alma ekranları (Sipariş/Talep/
     * Fatura) bu parametreyi BİLİNÇLİ OLARAK göndermez: satın alma yeni stok/ürünü o depoya
     * İLK KEZ getirmek için var olabilir, önceden orada bulunmasını şart koşmak satın almayı
     * imkansız kılardı.
     */
    @GetMapping
    public List<ProductDto> list(
            @RequestParam(required = false) Boolean activeCategoryOnly, @RequestParam(required = false) Long warehouseId) {
        Long companyId = CurrentUser.get().companyId();
        Set<Long> inWarehouseProductIds = warehouseId == null
                ? null
                : warehouseStockRepository.findByCompanyIdAndWarehouseIdAndQuantityGreaterThan(companyId, warehouseId, BigDecimal.ZERO)
                        .stream()
                        .map(com.serp.domain.inventory.WarehouseStock::getProductId)
                        .collect(java.util.stream.Collectors.toSet());
        Map<Long, String> categoryPathLabelById = new HashMap<>();
        Set<Long> inactiveCategoryIds = new HashSet<>();
        for (CategoryDto c : categoryService.list(companyId)) {
            categoryPathLabelById.put(c.getId(), c.getPathLabel());
            if (!Boolean.TRUE.equals(c.getStatus())) {
                inactiveCategoryIds.add(c.getId());
            }
        }
        // bkz. PROGRESS.md madde 36/37'deki AYNI N+1-onleyici desen - liste ekraninda her
        // urunun birincil barkodunu gostermek icin TUM barkodlar tek sorguyla cekilir.
        Map<Long, ProductBarcode> primaryBarcodeByProductId = new HashMap<>();
        for (ProductBarcode b : productBarcodeRepository.findByCompanyIdAndIsDeletedFalseAndIsPrimaryTrue(companyId)) {
            primaryBarcodeByProductId.put(b.getProductId(), b);
        }
        // bkz. UI/UX Yeniden Tasarım Paketi madde 11 - N+1-önleyici toplu ana-resim sorgusu (bkz. birincil barkod deseni).
        Map<Long, String> primaryImageByProductId = new HashMap<>();
        for (com.serp.domain.inventory.ProductImage img : productImageRepository.findByCompanyIdAndIsPrimaryTrue(companyId)) {
            primaryImageByProductId.put(img.getProductId(), img.getImageDataUri());
        }
        // bkz. PROGRESS madde 133 FAZ B - çok seviyeli birimler liste ekranında da lazım
        // (fatura/irsaliye formu bu listeden `product.units` okur); tek sorguyla toplu çekilir.
        Map<Long, List<com.serp.web.dto.ProductUnitDto>> unitsByProduct = new HashMap<>();
        for (com.serp.domain.inventory.ProductUnit u : productUnitRepository.findByCompanyIdOrderBySortOrderAscUnitCodeAsc(companyId)) {
            unitsByProduct.computeIfAbsent(u.getProductId(), k -> new ArrayList<>()).add(toUnitDto(u));
        }
        // Yayında olduğu vitrinler (tek toplu sorgu)
        Map<Long, String> storefrontsByProduct = new HashMap<>();
        jdbc.query("SELECT sp.product_id, string_agg(DISTINCT f.name, ', ' ORDER BY f.name) FROM storefront_products sp JOIN storefronts f ON f.id = sp.storefront_id "
                + "WHERE sp.company_id = ? AND sp.is_published = TRUE AND f.is_deleted = FALSE GROUP BY sp.product_id",
                rs -> { storefrontsByProduct.put(rs.getLong(1), rs.getString(2)); }, companyId);
        // bkz. PROGRESS madde 131 (test.md CODE-02) - companyId REPO seviyesinde izole.
        List<ProductDto> dtos = new ArrayList<>();
        productRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .filter(p -> !Boolean.TRUE.equals(activeCategoryOnly)
                        || p.getCategoryId() == null
                        || !inactiveCategoryIds.contains(p.getCategoryId()))
                .filter(p -> inWarehouseProductIds == null || inWarehouseProductIds.contains(p.getId()))
                .forEach(p -> {
                    ProductDto d = toDto(p, categoryPathLabelById, null, primaryBarcodeByProductId.get(p.getId()));
                    d.setPrimaryImageDataUri(primaryImageByProductId.get(p.getId()));
                    d.setUnits(unitsByProduct.getOrDefault(p.getId(), List.of()));
                    d.setStorefrontNames(storefrontsByProduct.get(p.getId()));
                    dtos.add(d);
                });
        enrichUnits(companyId, dtos);
        return dtos;
    }

    /** Birim Tanımlama Aşama 2 - istekte `unitId` gönderilmişse teknik anahtar (`unit`/`secondaryUnit`/
     * `units[].unitCode`) bundan türetilir; böylece doğrulama ve alt akış eskisi gibi kod üzerinden çalışır.
     * Yalnızca kod gönderen istemciler (Excel aktarımı, mobil, testler) de aynen desteklenir. */
    private void normalizeUnits(Long companyId, ProductDto request) {
        if (request.getUnitId() != null) {
            request.setUnit(requireUnit(companyId, request.getUnitId()).getCode());
        }
        if (request.getSecondaryUnitId() != null) {
            request.setSecondaryUnit(requireUnit(companyId, request.getSecondaryUnitId()).getCode());
        }
        if (request.getUnits() != null) {
            for (com.serp.web.dto.ProductUnitDto d : request.getUnits()) {
                if (d.getUnitId() != null) {
                    d.setUnitCode(requireUnit(companyId, d.getUnitId()).getCode());
                }
            }
        }
    }

    private com.serp.domain.inventory.Unit requireUnit(Long companyId, Long unitId) {
        return unitRepository.findByIdAndCompanyId(unitId, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Birim bulunamadı: id=" + unitId));
    }

    private void resolveCurrencyTextFromId(ProductDto request, Long companyId) {
        if (request.getCurrencyId() != null) {
            var item = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), null);
            if (item != null) {
                request.setCurrency(com.serp.service.MasterDataLinkResolver.textOf(item));
            }
        }
    }

    /** Teknik anahtardan (units.code) birim id'si; katalogda yoksa null (eski/serbest yazım bozulmaz). */
    private Long unitIdOf(Long companyId, String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return unitRepository.findByCompanyIdAndCodeIgnoreCase(companyId, code.trim())
                .map(com.serp.domain.inventory.Unit::getId).orElse(null);
    }

    private ProductDto enrichUnits(Long companyId, ProductDto dto) {
        enrichUnits(companyId, List.of(dto));
        // Tek ürün yanıtlarında (kart/oluştur/güncelle) ürüne-özel muhasebe hesap bağlantıları da eklenir.
        if (dto.getId() != null) {
            Map<String, String> accounts = productAccountMappingService.accountCodesForProduct(companyId, dto.getId());
            dto.setStockAccountCode(accounts.get("153"));
            dto.setSalesAccountCode(accounts.get("600"));
            dto.setCogsAccountCode(accounts.get("621"));
        }
        return dto;
    }

    /** Ürün DTO'larına birim id/ad/sembol ekler (şirketin birimleri TEK sorguyla çekilir - N+1 yok). */
    private void enrichUnits(Long companyId, java.util.Collection<ProductDto> dtos) {
        Map<String, com.serp.domain.inventory.Unit> byCode = new HashMap<>();
        for (com.serp.domain.inventory.Unit u : unitRepository.findByCompanyIdOrderBySortOrderAscNameAsc(companyId)) {
            byCode.put(u.getCode().toUpperCase(), u);
        }
        for (ProductDto d : dtos) {
            com.serp.domain.inventory.Unit base = d.getUnit() == null ? null : byCode.get(d.getUnit().trim().toUpperCase());
            if (base != null) {
                d.setUnitId(base.getId());
                d.setUnitName(base.getName());
                d.setUnitSymbol(base.getSymbol());
            }
            com.serp.domain.inventory.Unit sec = d.getSecondaryUnit() == null ? null : byCode.get(d.getSecondaryUnit().trim().toUpperCase());
            if (sec != null) {
                d.setSecondaryUnitId(sec.getId());
                d.setSecondaryUnitName(sec.getName());
                d.setSecondaryUnitSymbol(sec.getSymbol());
            }
            if (d.getUnits() != null) {
                for (com.serp.web.dto.ProductUnitDto pu : d.getUnits()) {
                    com.serp.domain.inventory.Unit u = pu.getUnitCode() == null ? null : byCode.get(pu.getUnitCode().trim().toUpperCase());
                    if (u != null) {
                        pu.setUnitId(u.getId());
                        pu.setUnitName(u.getName());
                        pu.setUnitSymbol(u.getSymbol());
                    }
                }
            }
        }
    }

    private com.serp.web.dto.ProductUnitDto toUnitDto(com.serp.domain.inventory.ProductUnit u) {
        com.serp.web.dto.ProductUnitDto d = new com.serp.web.dto.ProductUnitDto();
        d.setId(u.getId());
        d.setUnitCode(u.getUnitCode());
        d.setBaseMultiplier(u.getBaseMultiplier());
        d.setIsStockUnit(u.getIsStockUnit());
        d.setIsDefaultSalesUnit(u.getIsDefaultSalesUnit());
        d.setIsPurchaseUnit(u.getIsPurchaseUnit());
        d.setBarcode(u.getBarcode());
        d.setSortOrder(u.getSortOrder());
        return d;
    }

    /** bkz. PROGRESS madde 135 BÖLÜM E ([TC-PERF-006]) - sunucu-taraflı sayfalama + arama (opt-in). */
    @GetMapping("/search")
    public com.serp.web.dto.PagedResponse<ProductDto> search(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "") String q) {
        Long companyId = CurrentUser.get().companyId();
        int safeSize = Math.min(Math.max(size, 1), 200);
        String needle = q == null || q.isBlank() ? "" : "%" + q.trim().toLowerCase() + "%";
        var pageResult = productRepository.searchByCompany(companyId, needle,
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), safeSize,
                        org.springframework.data.domain.Sort.by("productName").ascending()));
        Map<Long, String> categoryPathLabelById = categoryPathLabelMap(companyId);
        List<ProductDto> content = pageResult.getContent().stream()
                .map(p -> toDto(p, categoryPathLabelById, null, null))
                .toList();
        enrichUnits(companyId, content);
        return com.serp.web.dto.PagedResponse.of(pageResult, content);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductDto> get(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, String> categoryPathLabelById = categoryPathLabelMap(companyId);
        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-SEC-001]) - şirket-scoped erişim (IDOR koruması).
        return productRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(p -> {
                    ProductDto d = toDto(p, categoryPathLabelById, barcodesOf(companyId, id), null);
                    productImageRepository.findFirstByCompanyIdAndProductIdAndIsPrimaryTrue(companyId, id)
                            .ifPresent(img -> d.setPrimaryImageDataUri(img.getImageDataUri()));
                    return ResponseEntity.ok(enrichUnits(companyId, d));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt
     * bölüm 2.B "Barkod Input" - POS Terminali'nin her okutmada tek bir hızlı sorguyla ürünü
     * (birincil VEYA ikincil, herhangi bir barkodundan) bulması için; liste ekranı N+1-önleyici
     * amaçla yalnızca birincil barkodu taşıdığından (bkz. yukarıdaki #list yorumu) bu ayrı,
     * hedefli uç nokta eklendi. */
    @GetMapping("/by-barcode/{barcode}")
    public ResponseEntity<ProductDto> getByBarcode(@PathVariable String barcode) {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, String> categoryPathLabelById = categoryPathLabelMap(companyId);
        return productBarcodeRepository
                .findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, barcode)
                .flatMap(pb -> productRepository.findById(pb.getProductId()))
                .filter(p -> companyId.equals(p.getCompanyId()) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .map(p -> ResponseEntity.ok(enrichUnits(companyId, toDto(p, categoryPathLabelById, barcodesOf(companyId, p.getId()), null))))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @Transactional
    public ProductDto create(@RequestBody ProductDto request) {
        Long companyId = CurrentUser.get().companyId();
        normalizeUnits(companyId, request);
        resolveCurrencyTextFromId(request, companyId);
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, toFieldValues(request));

        String stockCode = request.getStockCode() != null
                ? request.getStockCode()
                : numeratorService.generate(companyId, NumeratorObjectType.PRODUCT_STOCK_CODE, request.getCategoryId());
        checkStockCodeUnique(companyId, stockCode, null);

        Product product = new Product();
        product.setCompanyId(companyId);
        product.setStockCode(stockCode);
        applyFields(companyId, product, request);
        product.setCurrentStock(BigDecimal.ZERO);
        product.setIsActive(true);
        Product saved = productRepository.save(product);

        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-UI-050]) - INV_AUTO_EAN13_BARCODE koda bağlandı:
        // barkod girilmediyse ürün id'sinden deterministik bir EAN-13 üretilir (13. hane MOD10).
        boolean noBarcode = request.getBarcodes() == null || request.getBarcodes().isEmpty()
                || request.getBarcodes().stream().allMatch(b -> b.getBarcode() == null || b.getBarcode().isBlank());
        if (noBarcode && systemParameterService.getBoolean(companyId, "INV_AUTO_EAN13_BARCODE", false)) {
            request.setBarcodes(new ArrayList<>(List.of(autoEan13Barcode(saved.getId()))));
        }

        // bkz. GÖREV bölüm 2-3 - Barkod Yonetimi (Sistem + Harici barkodlar) urunle AYNI
        // transaction'da yazilir (PartyAddress/PartyContact upsert ile ayni desen).
        productBarcodeUpsertService.upsert(companyId, saved.getId(), request.getBarcodes());
        upsertUnits(companyId, saved, request.getUnits());
        productAccountMappingService.syncProductAccounts(
                companyId, saved.getId(), request.getStockAccountCode(), request.getSalesAccountCode(), request.getCogsAccountCode());

        return enrichUnits(companyId, toDto(saved, categoryPathLabelMap(companyId), barcodesOf(companyId, saved.getId()), null));
    }

    /** bkz. ISLETME_KURULUM_BULGULARI.md madde 42 - saf hizmet şirketinde (ürün kataloğu olmayan)
     * satın alma faturasına "serbest kalem" (ofis kirası, kırtasiye vb.) girişi. Gerçek bir ürün
     * SEÇİMİ değil - kullanıcı yalnızca açıklama + gider kategorisi girer, arka planda o kategori
     * altında stoksuz (tracking_type=NONE) bir ürün İDEMPOTENT olarak bulunur/oluşturulur; mevcut
     * kategori-hesap eşleştirmesi ({@link CategoryService#seedDefaultAccountMappings}) ve
     * {@link com.serp.engine.ProductAccountRouter} DEĞİŞMEDEN kullanılır - muhasebe motoruna
     * hiçbir yeni kod yolu eklenmez. */
    public record QuickExpenseRequest(Long categoryId, String name) {}

    @PostMapping("/quick-expense")
    @Transactional
    public ProductDto quickExpense(@RequestBody QuickExpenseRequest request) {
        Long companyId = CurrentUser.get().companyId();
        if (request.categoryId() == null) {
            throw new BusinessRuleViolationException("Gider kategorisi seçilmelidir.");
        }
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw new BusinessRuleViolationException("Açıklama girilmelidir.");
        }
        Product product = productRepository
                .findByCompanyIdAndCategoryIdAndTrackingTypeAndProductNameIgnoreCaseAndIsDeletedFalse(
                        companyId, request.categoryId(), "NONE", name)
                .orElseGet(() -> {
                    Product p = new Product();
                    p.setCompanyId(companyId);
                    p.setStockCode(numeratorService.generate(companyId, NumeratorObjectType.PRODUCT_STOCK_CODE, request.categoryId()));
                    p.setProductName(name);
                    p.setCategoryId(request.categoryId());
                    p.setTrackingType("NONE");
                    p.setIsActive(true);
                    return productRepository.save(p);
                });
        return enrichUnits(companyId, toDto(product, categoryPathLabelMap(companyId), barcodesOf(companyId, product.getId()), null));
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<ProductDto> update(@PathVariable Long id, @RequestBody ProductDto request) {
        Long companyId = CurrentUser.get().companyId();
        normalizeUnits(companyId, request);
        resolveCurrencyTextFromId(request, companyId);
        fieldDefinitionValidationService.validateUpdate(companyId, SCREEN_KEY, toFieldValues(request));

        return productRepository
                .findById(id)
                .map(product -> {
                    if (request.getStockCode() != null) {
                        checkStockCodeUnique(companyId, request.getStockCode(), id);
                        product.setStockCode(request.getStockCode());
                    }
                    applyFields(companyId, product, request);
                    if (request.getIsActive() != null) {
                        product.setIsActive(request.getIsActive());
                    }
                    Product saved = productRepository.save(product);
                    productBarcodeUpsertService.upsert(companyId, saved.getId(), request.getBarcodes());
                    upsertUnits(companyId, saved, request.getUnits());
                    productAccountMappingService.syncProductAccounts(
                            companyId, saved.getId(), request.getStockAccountCode(), request.getSalesAccountCode(), request.getCogsAccountCode());
                    return ResponseEntity.ok(enrichUnits(companyId, toDto(saved, categoryPathLabelMap(companyId), barcodesOf(companyId, saved.getId()), null)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private Map<Long, String> categoryPathLabelMap(Long companyId) {
        Map<Long, String> map = new HashMap<>();
        for (CategoryDto c : categoryService.list(companyId)) {
            map.put(c.getId(), c.getPathLabel());
        }
        return map;
    }

    /** bkz. [TC-UI-050] - INV_AUTO_EAN13_BARCODE: 200 + 9 haneli ürün id + MOD10 kontrol hanesi. */
    private static ProductBarcodeDto autoEan13Barcode(Long productId) {
        String base12 = String.format("200%09d", productId % 1_000_000_000L);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = base12.charAt(i) - '0';
            sum += (i % 2 == 0) ? d : d * 3;
        }
        int check = (10 - (sum % 10)) % 10;
        ProductBarcodeDto dto = new ProductBarcodeDto();
        dto.setBarcode(base12 + check);
        dto.setSourceType("SYSTEM");
        dto.setIsPrimary(true);
        dto.setDescription("Otomatik EAN-13");
        return dto;
    }

    private List<ProductBarcodeDto> barcodesOf(Long companyId, Long productId) {
        List<ProductBarcodeDto> result = new ArrayList<>();
        for (ProductBarcode b : productBarcodeRepository.findByCompanyIdAndProductIdAndIsDeletedFalseOrderByIdAsc(companyId, productId)) {
            result.add(toBarcodeDto(b));
        }
        return result;
    }

    // bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - çok seviyeli birim upsert (replace).
    private List<com.serp.web.dto.ProductUnitDto> unitsOf(Long companyId, Long productId) {
        List<com.serp.web.dto.ProductUnitDto> out = new ArrayList<>();
        for (com.serp.domain.inventory.ProductUnit u :
                productUnitRepository.findByCompanyIdAndProductIdOrderBySortOrderAscUnitCodeAsc(companyId, productId)) {
            out.add(toUnitDto(u));
        }
        return out;
    }

    private void upsertUnits(Long companyId, Product product, List<com.serp.web.dto.ProductUnitDto> units) {
        if (units == null) {
            return; // alan gönderilmedi → mevcut birimler korunur
        }
        productUnitRepository.deleteByCompanyIdAndProductId(companyId, product.getId());
        // Silmeler yeniden eklemeden önce yazılmalı - IDENTITY kimlikte INSERT hemen çalışır, türetilmiş silme ise flush'a
        // kadar bekler; aynı anahtar yeniden kaydedilince tekil kısıt çakışıyordu (madde 242 kapanış planı adım 11).
        productUnitRepository.flush();
        String base = product.getUnit() == null ? null : product.getUnit().trim().toUpperCase();
        boolean baseSeen = false;
        int order = 0;
        for (com.serp.web.dto.ProductUnitDto d : units) {
            if (d.getUnitCode() == null || d.getUnitCode().isBlank()) {
                continue;
            }
            String code = d.getUnitCode().trim().toUpperCase();
            com.serp.domain.inventory.ProductUnit u = new com.serp.domain.inventory.ProductUnit();
            u.setCompanyId(companyId);
            u.setProductId(product.getId());
            u.setUnitCode(code);
            u.setUnitId(unitIdOf(companyId, code));
            u.setBaseMultiplier(code.equals(base) ? BigDecimal.ONE
                    : (d.getBaseMultiplier() == null || d.getBaseMultiplier().signum() <= 0 ? BigDecimal.ONE : d.getBaseMultiplier()));
            u.setIsStockUnit(Boolean.TRUE.equals(d.getIsStockUnit()) || code.equals(base));
            u.setIsDefaultSalesUnit(Boolean.TRUE.equals(d.getIsDefaultSalesUnit()));
            u.setIsPurchaseUnit(Boolean.TRUE.equals(d.getIsPurchaseUnit()));
            u.setBarcode(d.getBarcode() == null || d.getBarcode().isBlank() ? null : d.getBarcode().trim());
            u.setSortOrder(d.getSortOrder() != null ? d.getSortOrder() : (order += 10));
            productUnitRepository.save(u);
            if (code.equals(base)) {
                baseSeen = true;
            }
        }
        if (!baseSeen && base != null && !base.isBlank()) {
            com.serp.domain.inventory.ProductUnit u = new com.serp.domain.inventory.ProductUnit();
            u.setCompanyId(companyId);
            u.setProductId(product.getId());
            u.setUnitCode(base);
            u.setUnitId(unitIdOf(companyId, base));
            u.setBaseMultiplier(BigDecimal.ONE);
            u.setIsStockUnit(true);
            u.setIsDefaultSalesUnit(true);
            u.setIsPurchaseUnit(true);
            u.setSortOrder(0);
            productUnitRepository.save(u);
        }
    }

    /** bkz. GÖREV bölüm 3.B.4 - ayni Stok Kodu ile ikinci urun engellenir (servis katmani;
     * V19'daki kismi UNIQUE index veritabani seviyesinde ikinci bir savunma katmanidir). */
    private void checkStockCodeUnique(Long companyId, String stockCode, Long excludeId) {
        productRepository
                .findByCompanyIdAndStockCodeAndIsDeletedFalse(companyId, stockCode)
                .filter(p -> !p.getId().equals(excludeId))
                .ifPresent(p -> {
                    throw new BusinessRuleViolationException("Bu Stok Kodu (" + stockCode + ") baska bir üründe zaten kullaniliyor.");
                });
    }

    /** Olustur/Guncelle arasinda ORTAK alan atamalari (bkz. GÖREV bölüm 3.A - 4 sekmeli form). */
    private void applyFields(Long companyId, Product product, ProductDto request) {
        // bkz. test.md WARNING-3 / WARNING-6 - negatif fiyat/marj ve ürün adında HTML reddedilir.
        for (java.math.BigDecimal v : java.util.Arrays.asList(
                request.getPurchasePrice(), request.getSalesPrice(), request.getMinimumSalePrice(),
                request.getMinimumPurchasePrice(), request.getMinimumMarginPercent(),
                request.getDefaultDiscountRate())) {
            if (v != null && v.signum() < 0) {
                throw new BusinessRuleViolationException("Fiyat / marj / iskonto alanları negatif olamaz.");
            }
        }
        if (request.getProductName() != null
                && (request.getProductName().contains("<") || request.getProductName().contains(">"))) {
            throw new BusinessRuleViolationException("Ürün adı '<' veya '>' karakteri içeremez.");
        }
        product.setProductName(request.getProductName());
        product.setProductType(request.getProductType());
        product.setUnit(request.getUnit());
        product.setUnitId(unitIdOf(companyId, request.getUnit()));
        // bkz. GÖREV bölüm 3 - eski serbest-metin category_code yerine gercek Category FK'i;
        // var olan (ve ayni sirkete ait) bir kategori olup olmadigi dogrulanir (CATEGORY:PRODUCT
        // dropdown sentinel'i ile FieldDefinitionValidationService'te de AYRICA dogrulanir -
        // bkz. o servis; burasi ek bir savunma katmani, API dogrudan cagrilabilir).
        if (request.getCategoryId() != null) {
            categoryService
                    .list(companyId)
                    .stream()
                    .filter(c -> c.getId().equals(request.getCategoryId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Seçilen kategori bulunamadı"));
        }
        product.setCategoryId(request.getCategoryId());
        if (request.getPurchasePrice() != null) {
            product.setPurchasePrice(request.getPurchasePrice());
        }
        if (request.getSalesPrice() != null) {
            product.setSalesPrice(request.getSalesPrice());
        }
        if (request.getPurchaseVatRate() != null) {
            product.setPurchaseVatRate(request.getPurchaseVatRate());
        }
        // bkz. SalesInvoiceController'daki AYNI yorum - *VatRateId SADECE izleme amaçlı,
        // hesaplama daima yukarıdaki *VatRate sayısal alanından gelir.
        if (request.getPurchaseVatRate() != null || request.getPurchaseVatRateId() != null) {
            var purchaseVatRateItem = masterDataLinkResolver.resolveNumeric(
                    companyId, "VAT_RATE", request.getPurchaseVatRateId(),
                    request.getPurchaseVatRate() != null ? request.getPurchaseVatRate() : product.getPurchaseVatRate());
            product.setPurchaseVatRateId(purchaseVatRateItem != null ? purchaseVatRateItem.getId() : null);
        }
        if (request.getSalesVatRate() != null) {
            product.setSalesVatRate(request.getSalesVatRate());
        }
        if (request.getSalesVatRate() != null || request.getSalesVatRateId() != null) {
            var salesVatRateItem = masterDataLinkResolver.resolveNumeric(
                    companyId, "VAT_RATE", request.getSalesVatRateId(),
                    request.getSalesVatRate() != null ? request.getSalesVatRate() : product.getSalesVatRate());
            product.setSalesVatRateId(salesVatRateItem != null ? salesVatRateItem.getId() : null);
        }
        if (product.getPurchaseVatRate() == null || product.getSalesVatRate() == null) {
            throw new BusinessRuleViolationException("Ürün için alış ve satış KDV oranı seçilmelidir.");
        }
        if (request.getDefaultDiscountRate() != null) {
            product.setDefaultDiscountRate(request.getDefaultDiscountRate());
        }
        if (request.getCriticalStockLevel() != null) {
            product.setCriticalStockLevel(request.getCriticalStockLevel());
        }
        product.setMaxStockLevel(request.getMaxStockLevel());
        // bkz. GÖREV bölüm 3.A.Stok - Urun Tipi=Hizmet ise depo zorunlulugu aranmaz.
        boolean serviceType = request.getProductType() != null
                && productTypeRepository.existsByCompanyIdAndCodeIgnoreCaseAndIsServiceTrueAndIsDeletedFalse(
                        companyId, request.getProductType());
        product.setDefaultWarehouseId(serviceType ? null : request.getDefaultWarehouseId());
        var currencyItem = masterDataLinkResolver.resolve(companyId, "CURRENCY", request.getCurrencyId(), request.getCurrency());
        product.setCurrency(currencyItem != null ? com.serp.service.MasterDataLinkResolver.textOf(currencyItem) : (request.getCurrency() == null ? "TRY" : request.getCurrency()));
        product.setCurrencyId(currencyItem != null ? currencyItem.getId() : null);
        // bkz. test.md STK-07 - ikincil birim seçiliyken çarpanın 0/boş kaydedilmesine izin
        // veriliyordu (doğrulama eksikliği) - ikincil birim bazlı her miktar/maliyet çevrimi
        // sessizce sıfıra düşerdi. İkincil birim TANIMLIYSA çarpan >0 ZORUNLU.
        String secondaryUnit = request.getSecondaryUnit() == null || request.getSecondaryUnit().isBlank()
                ? null : request.getSecondaryUnit().trim();
        if (secondaryUnit != null
                && (request.getSecondaryUnitMultiplier() == null || request.getSecondaryUnitMultiplier().signum() <= 0)) {
            throw new BusinessRuleViolationException(
                    "İkincil birim ('" + secondaryUnit + "') seçiliyse, İkincil Birim Çarpanı sıfırdan büyük olmalıdır.");
        }
        product.setSecondaryUnit(secondaryUnit);
        product.setSecondaryUnitId(unitIdOf(companyId, secondaryUnit));
        product.setSecondaryUnitMultiplier(request.getSecondaryUnitMultiplier());
        product.setWithholdingCode(request.getWithholdingCode() == null || request.getWithholdingCode().isBlank() ? null : request.getWithholdingCode().trim());
        product.setGtipCode(request.getGtipCode() == null || request.getGtipCode().isBlank() ? null : request.getGtipCode().trim());
        product.setOriginCountry(request.getOriginCountry() == null || request.getOriginCountry().isBlank() ? null : request.getOriginCountry().trim());
        // bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001]) - "master anahtar" INV_TRACK_SERIAL_LOT_NUMBER
        // kapalıysa izleme tipi NONE'a zorlanır (ölü parametre artık canlı).
        boolean lotMaster = systemParameterService.getBoolean(companyId, "INV_TRACK_SERIAL_LOT_NUMBER", false);
        String tt = request.getTrackingType() == null ? "NONE" : request.getTrackingType().trim().toUpperCase();
        if (!lotMaster || !java.util.Set.of("NONE", "SERIAL", "LOT", "LOT_EXPIRY").contains(tt)) {
            tt = "NONE";
        }
        product.setTrackingType(tt);
        product.setIsCatchWeight(Boolean.TRUE.equals(request.getIsCatchWeight()));
        product.setNominalWeight(request.getNominalWeight());
        product.setWeightTolerancePct(request.getWeightTolerancePct() == null ? BigDecimal.ZERO : request.getWeightTolerancePct());
        // bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV/ÖİV alanları.
        product.setIsSpecialTaxLiable(Boolean.TRUE.equals(request.getIsSpecialTaxLiable()));
        product.setSpecialTaxCode(request.getSpecialTaxCode() == null || request.getSpecialTaxCode().isBlank()
                ? null : request.getSpecialTaxCode().trim());
        product.setSpecialTaxRate(request.getSpecialTaxRate() == null ? BigDecimal.ZERO : request.getSpecialTaxRate());
        product.setSpecialTaxFixedAmount(request.getSpecialTaxFixedAmount() == null ? BigDecimal.ZERO : request.getSpecialTaxFixedAmount());
        // bkz. PROGRESS madde 135 - lojistik / tedarik alanları.
        product.setGrossWeightKg(request.getGrossWeightKg());
        product.setNetWeightKg(request.getNetWeightKg());
        product.setWidthCm(request.getWidthCm());
        product.setHeightCm(request.getHeightCm());
        product.setDepthCm(request.getDepthCm());
        product.setVolumeM3(request.getVolumeM3());
        product.setLeadTimeDays(request.getLeadTimeDays());
        product.setMinOrderQty(request.getMinOrderQty());
        product.setPreferredSupplierId(request.getPreferredSupplierId());
        product.setIsConsignmentTracked(Boolean.TRUE.equals(request.getIsConsignmentTracked()));
        product.setIsKit(Boolean.TRUE.equals(request.getIsKit()));
        product.setShelfLocationCode(request.getShelfLocationCode());
        // bkz. PROGRESS madde 131 (test.md GAP-01 / LOGIC-02) - Fiyat Validasyon Motoru girdileri.
        product.setMinimumSalePrice(request.getMinimumSalePrice());
        product.setMinimumPurchasePrice(request.getMinimumPurchasePrice());
        product.setMinimumMarginPercent(request.getMinimumMarginPercent());
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(ProductDto request) {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("product_name", request.getProductName() == null ? "" : request.getProductName());
        values.put("product_type", request.getProductType() == null ? "" : request.getProductType());
        values.put("unit", request.getUnit() == null ? "" : request.getUnit());
        values.put("purchase_price", request.getPurchasePrice() == null ? "" : request.getPurchasePrice());
        values.put("sales_price", request.getSalesPrice() == null ? "" : request.getSalesPrice());
        values.put("purchase_vat_rate", request.getPurchaseVatRate() == null ? "" : request.getPurchaseVatRate());
        values.put("sales_vat_rate", request.getSalesVatRate() == null ? "" : request.getSalesVatRate());
        values.put("critical_stock_level", request.getCriticalStockLevel() == null ? "" : request.getCriticalStockLevel());
        values.put("raf_lokasyon_kodu", request.getShelfLocationCode() == null ? "" : request.getShelfLocationCode());
        values.put("category_id", request.getCategoryId() == null ? "" : request.getCategoryId());
        values.put("max_stock_level", request.getMaxStockLevel() == null ? "" : request.getMaxStockLevel());
        values.put("default_warehouse_id", request.getDefaultWarehouseId() == null ? "" : request.getDefaultWarehouseId());
        values.put("currency", request.getCurrency() == null ? "" : request.getCurrency());
        values.put("secondary_unit", request.getSecondaryUnit() == null ? "" : request.getSecondaryUnit());
        values.put(
                "secondary_unit_multiplier",
                request.getSecondaryUnitMultiplier() == null ? "" : request.getSecondaryUnitMultiplier());
        return values;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean force) {
        return productRepository
                .findById(id)
                .map(product -> {
                    // bkz. PROGRESS madde 177 - canlı bulgu (bug-hunting fork'u): bu kontrol
                    // eskiden yalnızca "hareket geçmişi var mı" bakıyordu - GERÇEK (sıfır olmayan)
                    // stoğu, açık stock_lots'u veya açık konsinye bakiyesi olan bir ürün bile
                    // force=true ile TEK tıkla silinebiliyordu; ürün 404/görünmez olurken stoğu
                    // DB'de sonsuza kadar "hayalet" (yönetilemez, StockCostService#valuation
                    // raporundan da sessizce düşen) kalıyordu. Bu, şirket politikasından
                    // (WARN_AND_ALLOW/ALLOW) BAĞIMSIZ, force ile bile AŞILAMAYAN koşulsuz bir
                    // engel - "ilişkili hareket var" uyarısından farklı, gerçek bir veri
                    // bütünlüğü kuralı.
                    if (product.getCurrentStock() != null && product.getCurrentStock().signum() != 0) {
                        throw new BusinessRuleViolationException(
                                product.getProductName() + ": bu üründe hâlâ " + product.getCurrentStock()
                                        + " birim stok var - silinemez. Önce bir Fire/Zayi veya Stok Çıkış Fişiyle stoğu sıfırlayın.");
                    }
                    boolean hasOpenConsignment = consignmentBalanceRepository.findByCompanyIdAndProductId(product.getCompanyId(), id)
                            .stream().anyMatch(b -> b.getQtyOnHand() != null && b.getQtyOnHand().signum() != 0);
                    if (hasOpenConsignment) {
                        throw new BusinessRuleViolationException(
                                product.getProductName() + ": bu üründe müşteride/tedarikçide bekleyen açık konsinye bakiyesi var - silinemez.");
                    }
                    boolean hasRelatedRecords = stockMovementRepository.existsByProductId(id);
                    deletePolicyService.checkDeletable(
                            product.getCompanyId(), "INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION", hasRelatedRecords, force);
                    product.setIsDeleted(true);
                    productRepository.save(product);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** Liste ekraninda (N+1 onleyici) `primaryBarcode` tek bir on-yuklu deger olarak verilir; Detay/Duzenle'de tam `barcodes[]` listesi verilir. */
    private ProductDto toDto(
            Product product, Map<Long, String> categoryPathLabelById, List<ProductBarcodeDto> barcodes, ProductBarcode primaryBarcode) {
        ProductDto dto = new ProductDto();
        dto.setId(product.getId());
        dto.setCompanyId(product.getCompanyId());
        dto.setStockCode(product.getStockCode());
        dto.setProductName(product.getProductName());
        dto.setProductType(product.getProductType());
        dto.setUnit(product.getUnit());
        dto.setPurchasePrice(product.getPurchasePrice());
        dto.setSalesPrice(product.getSalesPrice());
        dto.setPurchaseVatRate(product.getPurchaseVatRate());
        dto.setPurchaseVatRateId(product.getPurchaseVatRateId());
        dto.setSalesVatRate(product.getSalesVatRate());
        dto.setSalesVatRateId(product.getSalesVatRateId());
        dto.setDefaultDiscountRate(product.getDefaultDiscountRate());
        dto.setCriticalStockLevel(product.getCriticalStockLevel());
        dto.setCurrentStock(product.getCurrentStock());
        // bkz. PROGRESS madde 116 bölüm 33 - Stok/Ürün Listesi "Kullanılabilir Stok" =
        // currentStock - qtyReserved; "Beklenen Tedarik" = qtyOnWay (frontend türetir/gösterir).
        dto.setQtyReserved(product.getQtyReserved());
        dto.setQtyOnWay(product.getQtyOnWay());
        // bkz. test.md MINOR (KAT-STOK-02/13) - hesaplanmış alanları DTO'da hazır sun.
        java.math.BigDecimal cs = product.getCurrentStock() == null ? java.math.BigDecimal.ZERO : product.getCurrentStock();
        java.math.BigDecimal qr = product.getQtyReserved() == null ? java.math.BigDecimal.ZERO : product.getQtyReserved();
        dto.setAvailableStock(cs.subtract(qr));
        dto.setMovingAvgCost(product.getMovingAvgCost());
        dto.setShelfLocationCode(product.getShelfLocationCode());
        dto.setIsActive(product.getIsActive());
        dto.setCategoryId(product.getCategoryId());
        dto.setCategoryPathLabel(
                product.getCategoryId() == null ? null : categoryPathLabelById.get(product.getCategoryId()));
        dto.setMaxStockLevel(product.getMaxStockLevel());
        dto.setDefaultWarehouseId(product.getDefaultWarehouseId());
        dto.setCurrency(product.getCurrency());
        dto.setCurrencyId(product.getCurrencyId());
        dto.setSecondaryUnit(product.getSecondaryUnit());
        dto.setSecondaryUnitMultiplier(product.getSecondaryUnitMultiplier());
        if (product.getId() != null && barcodes != null) {
            dto.setUnits(unitsOf(product.getCompanyId(), product.getId()));
        }
        dto.setMinimumSalePrice(product.getMinimumSalePrice());
        dto.setMinimumPurchasePrice(product.getMinimumPurchasePrice());
        dto.setMinimumMarginPercent(product.getMinimumMarginPercent());
        dto.setWithholdingCode(product.getWithholdingCode());
        dto.setGtipCode(product.getGtipCode());
        dto.setTrackingType(product.getTrackingType());
        dto.setIsCatchWeight(product.getIsCatchWeight());
        dto.setNominalWeight(product.getNominalWeight());
        dto.setWeightTolerancePct(product.getWeightTolerancePct());
        dto.setIsSpecialTaxLiable(product.getIsSpecialTaxLiable());
        dto.setSpecialTaxCode(product.getSpecialTaxCode());
        dto.setSpecialTaxRate(product.getSpecialTaxRate());
        dto.setSpecialTaxFixedAmount(product.getSpecialTaxFixedAmount());
        dto.setGrossWeightKg(product.getGrossWeightKg());
        dto.setNetWeightKg(product.getNetWeightKg());
        dto.setWidthCm(product.getWidthCm());
        dto.setHeightCm(product.getHeightCm());
        dto.setDepthCm(product.getDepthCm());
        dto.setVolumeM3(product.getVolumeM3());
        dto.setLeadTimeDays(product.getLeadTimeDays());
        dto.setMinOrderQty(product.getMinOrderQty());
        dto.setPreferredSupplierId(product.getPreferredSupplierId());
        dto.setIsConsignmentTracked(product.getIsConsignmentTracked());
        dto.setIsKit(product.getIsKit());
        dto.setOriginCountry(product.getOriginCountry());
        if (barcodes != null) {
            dto.setBarcodes(barcodes);
        }
        if (primaryBarcode != null) {
            dto.setPrimaryBarcode(primaryBarcode.getBarcode());
        }
        return dto;
    }

    private static ProductBarcodeDto toBarcodeDto(ProductBarcode b) {
        ProductBarcodeDto dto = new ProductBarcodeDto();
        dto.setId(b.getId());
        dto.setBarcode(b.getBarcode());
        dto.setSourceType(b.getSourceType() == BarcodeSourceType.SYSTEM ? "SYSTEM" : "MANUAL");
        dto.setDescription(b.getDescription());
        dto.setIsPrimary(b.getIsPrimary());
        return dto;
    }
}
