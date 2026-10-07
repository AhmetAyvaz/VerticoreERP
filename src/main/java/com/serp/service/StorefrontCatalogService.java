package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.storefront.Storefront;
import com.serp.domain.storefront.StorefrontCategory;
import com.serp.domain.storefront.StorefrontPage;
import com.serp.domain.storefront.StorefrontProduct;
import com.serp.repository.ProductImageRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StorefrontCategoryRepository;
import com.serp.repository.StorefrontPageRepository;
import com.serp.repository.StorefrontProductRepository;
import com.serp.repository.StorefrontRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §4 (ekran 2-3) - Faz S / S2c. Vitrin ürünleri, kategorileri ve içerik sayfaları. Her sorgu
 * company_id ile süzülür; vitrin, ürün ve kategori aynı şirkete ait olmalıdır. Metinler DÜZ METİNdir (vitrin kaçışlayarak basar).
 */
@Service
public class StorefrontCatalogService {

    public record ProductEntryDto(Long id, Long storefrontId, Long productId, String productCode, String productName, Long categoryId,
            String slug, String displayName, String shortDescription, String description, String seoTitle, String seoDescription,
            Integer sortOrder, Boolean isPublished, Long version, String categoryName, BigDecimal salesPrice, Integer imageCount, BigDecimal availableStock) {

        /** Düzenleme ve oluşturma için: ERP'den okunan liste bilgileri (kategori adı, fiyat, görsel adedi, stok) boş kalır. */
        public ProductEntryDto(Long id, Long storefrontId, Long productId, String productCode, String productName, Long categoryId, String slug, String displayName,
                String shortDescription, String description, String seoTitle, String seoDescription, Integer sortOrder, Boolean isPublished, Long version) {
            this(id, storefrontId, productId, productCode, productName, categoryId, slug, displayName, shortDescription, description, seoTitle, seoDescription,
                    sortOrder, isPublished, version, null, null, null, null);
        }

        ProductEntryDto withStats(String categoryName, BigDecimal salesPrice, Integer imageCount, BigDecimal availableStock) {
            return new ProductEntryDto(id, storefrontId, productId, productCode, productName, categoryId, slug, displayName, shortDescription, description, seoTitle,
                    seoDescription, sortOrder, isPublished, version, categoryName, salesPrice, imageCount, availableStock);
        }
    }

    public record CategoryDto(Long id, Long storefrontId, Long parentId, String name, String slug, Integer sortOrder, Boolean isActive) {}

    public record PageDto(Long id, Long storefrontId, String pageType, String slug, String title, String body, Boolean isPublished,
            Boolean showInFooter, Integer sortOrder, Boolean isRequired) {}

    /** En az bir süzgeç zorunlu: ürün id listesi, ürün türü ya da ERP kategorisi. */
    public record BulkPublishRequest(Long storefrontId, String productType, Long erpCategoryId, List<Long> productIds) {}

    public record BulkResult(int created, int published, int unchanged) {}

    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    private static final int MAX_SLUG = 100;
    private static final int MAX_BULK = 5000;
    private static final int MAX_BODY = 100_000;
    private static final Set<String> PAGE_TYPES = Set.of("LEGAL_PRIVACY", "LEGAL_DISTANCE_SALES", "LEGAL_RETURNS", "LEGAL_COOKIES",
            "LEGAL_TERMS", "ABOUT", "CONTACT", "FAQ", "CUSTOM");
    private static final Set<String> LEGAL_TYPES = Set.of("LEGAL_PRIVACY", "LEGAL_DISTANCE_SALES", "LEGAL_RETURNS", "LEGAL_COOKIES", "LEGAL_TERMS");

    /** Vitrin açılırken oluşturulan zorunlu sayfalar: {tür, slug, başlık}. Gövdeyi kurum doldurur (hukuki metin kuruma aittir). */
    private static final List<String[]> REQUIRED_B2C = List.of(
            new String[] {"LEGAL_PRIVACY", "gizlilik-ve-kvkk", "Gizlilik ve KVKK Aydınlatma Metni"},
            new String[] {"LEGAL_DISTANCE_SALES", "mesafeli-satis-sozlesmesi", "Mesafeli Satış Sözleşmesi"},
            new String[] {"LEGAL_RETURNS", "iade-ve-cayma", "İade ve Cayma Koşulları"},
            new String[] {"LEGAL_COOKIES", "cerez-politikasi", "Çerez Politikası"},
            new String[] {"LEGAL_TERMS", "kullanim-kosullari", "Kullanım Koşulları"});
    private static final List<String[]> REQUIRED_B2B = List.of(
            new String[] {"LEGAL_PRIVACY", "gizlilik-ve-kvkk", "Gizlilik ve KVKK Aydınlatma Metni"},
            new String[] {"LEGAL_COOKIES", "cerez-politikasi", "Çerez Politikası"},
            new String[] {"LEGAL_TERMS", "kullanim-kosullari", "Kullanım Koşulları"});

    private final StorefrontRepository storefronts;
    private final StorefrontProductRepository products;
    private final StorefrontCategoryRepository categories;
    private final StorefrontPageRepository pages;
    private final ProductRepository erpProducts;
    private final ProductImageRepository productImages;
    private final StoreCatalogService storeCatalog;

    public StorefrontCatalogService(StorefrontRepository storefronts, StorefrontProductRepository products,
            StorefrontCategoryRepository categories, StorefrontPageRepository pages, ProductRepository erpProducts,
            ProductImageRepository productImages, StoreCatalogService storeCatalog) {
        this.storefronts = storefronts;
        this.products = products;
        this.categories = categories;
        this.pages = pages;
        this.erpProducts = erpProducts;
        this.productImages = productImages;
        this.storeCatalog = storeCatalog;
    }

    // ───────────────────────────── ürünler ─────────────────────────────

    @Transactional(readOnly = true)
    public List<ProductEntryDto> listProducts(Long companyId, Long storefrontId) {
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(storefrontId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı: id=" + storefrontId));
        List<StorefrontProduct> rows = products.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, storefrontId);
        Map<Long, Product> erp = new HashMap<>();
        erpProducts.findAllById(rows.stream().map(StorefrontProduct::getProductId).toList()).forEach(p -> erp.put(p.getId(), p));
        Map<Long, String> categoryNames = new HashMap<>();
        categories.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, storefrontId).forEach(c -> categoryNames.put(c.getId(), c.getName()));
        return rows.stream().map(r -> {
            Product p = erp.get(r.getProductId());
            ProductEntryDto base = toDto(r, p);
            return p == null ? base : base.withStats(r.getCategoryId() == null ? null : categoryNames.get(r.getCategoryId()), p.getSalesPrice(),
                    (int) productImages.countByCompanyIdAndProductId(companyId, p.getId()), storeCatalog.available(sf, p));
        }).toList();
    }

    @Transactional
    public ProductEntryDto createProduct(Long companyId, ProductEntryDto d) {
        storefront(companyId, d.storefrontId());
        Product erp = erpProduct(companyId, d.productId());
        if (products.existsByStorefrontIdAndProductId(d.storefrontId(), d.productId())) {
            throw new BusinessRuleViolationException("Bu ürün vitrinde zaten tanımlı.");
        }
        StorefrontProduct p = new StorefrontProduct();
        p.setCompanyId(companyId);
        p.setStorefrontId(d.storefrontId());
        p.setProductId(d.productId());
        String name = blank(d.displayName()) ? erp.getProductName() : d.displayName().trim();
        p.setSlug(blank(d.slug()) ? uniqueSlug(name, slug -> products.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(d.storefrontId(), slug, -1L))
                : explicitSlug(d.slug(), products.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(d.storefrontId(), d.slug().trim(), -1L)));
        applyProduct(p, d, companyId, erp, name);
        return toDto(products.saveAndFlush(p), erp);
    }

    @Transactional
    public ProductEntryDto updateProduct(Long companyId, Long id, ProductEntryDto d) {
        StorefrontProduct p = products.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin ürünü bulunamadı: id=" + id));
        if (d.version() != null && !d.version().equals(p.getRowVersion())) {
            throw new BusinessRuleViolationException("Kayıt başka bir kullanıcı tarafından değiştirilmiş; sayfayı yenileyip tekrar deneyin.");
        }
        Product erp = erpProduct(companyId, p.getProductId());
        if (!blank(d.slug()) && !d.slug().trim().equalsIgnoreCase(p.getSlug())) {
            p.setSlug(explicitSlug(d.slug(), products.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(p.getStorefrontId(), d.slug().trim(), id)));
        }
        applyProduct(p, d, companyId, erp, blank(d.displayName()) ? erp.getProductName() : d.displayName().trim());
        p.setUpdatedAt(LocalDateTime.now());
        return toDto(products.saveAndFlush(p), erp);
    }

    @Transactional
    public void deleteProduct(Long companyId, Long id) {
        products.delete(products.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin ürünü bulunamadı: id=" + id)));
    }

    /** ERP ürünlerini süzgece göre vitrine ekler/yayınlar (yalnız aktif, silinmemiş ürünler). */
    @Transactional
    public BulkResult bulkPublish(Long companyId, BulkPublishRequest r) {
        storefront(companyId, r.storefrontId());
        boolean hasIds = r.productIds() != null && !r.productIds().isEmpty();
        if (!hasIds && blank(r.productType()) && r.erpCategoryId() == null) {
            throw new BusinessRuleViolationException("Toplu yayın için ürün seçin ya da ürün türü / kategori süzgeci verin.");
        }
        List<Product> matched = erpProducts.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                .filter(p -> !hasIds || r.productIds().contains(p.getId()))
                .filter(p -> blank(r.productType()) || r.productType().equals(p.getProductType()))
                .filter(p -> r.erpCategoryId() == null || r.erpCategoryId().equals(p.getCategoryId()))
                .toList();
        if (matched.size() > MAX_BULK) {
            throw new BusinessRuleViolationException("Tek seferde en fazla " + MAX_BULK + " ürün yayınlanabilir; süzgeci daraltın.");
        }
        Map<Long, StorefrontProduct> existing = new HashMap<>();
        products.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, r.storefrontId())
                .forEach(e -> existing.put(e.getProductId(), e));
        int created = 0;
        int published = 0;
        int unchanged = 0;
        for (Product erp : matched) {
            StorefrontProduct e = existing.get(erp.getId());
            if (e == null) {
                e = new StorefrontProduct();
                e.setCompanyId(companyId);
                e.setStorefrontId(r.storefrontId());
                e.setProductId(erp.getId());
                e.setDisplayName(clip(erp.getProductName(), 250));
                Long sf = r.storefrontId();
                e.setSlug(uniqueSlug(erp.getProductName(), s -> products.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(sf, s, -1L)));
                e.setIsPublished(true);
                products.saveAndFlush(e);
                created++;
            } else if (!Boolean.TRUE.equals(e.getIsPublished())) {
                e.setIsPublished(true);
                e.setUpdatedAt(LocalDateTime.now());
                products.save(e);
                published++;
            } else {
                unchanged++;
            }
        }
        return new BulkResult(created, published, unchanged);
    }

    private void applyProduct(StorefrontProduct p, ProductEntryDto d, Long companyId, Product erp, String name) {
        if (name.length() > 250) {
            throw new BusinessRuleViolationException("Görünen ad en fazla 250 karakter olabilir.");
        }
        p.setDisplayName(name);
        p.setShortDescription(limit(d.shortDescription(), 500, "Kısa açıklama"));
        p.setDescription(limit(d.description(), MAX_BODY, "Açıklama"));
        p.setSeoTitle(limit(d.seoTitle(), 70, "SEO başlığı"));
        p.setSeoDescription(limit(d.seoDescription(), 160, "SEO açıklaması"));
        p.setSortOrder(d.sortOrder() == null ? 0 : d.sortOrder());
        if (d.categoryId() != null) {
            StorefrontCategory c = categories.findByIdAndCompanyId(d.categoryId(), companyId)
                    .filter(x -> x.getStorefrontId().equals(p.getStorefrontId()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Vitrin kategorisi bulunamadı: id=" + d.categoryId()));
            p.setCategoryId(c.getId());
        } else {
            p.setCategoryId(null);
        }
        boolean publish = Boolean.TRUE.equals(d.isPublished());
        if (publish && !Boolean.TRUE.equals(erp.getIsActive())) {
            throw new BusinessRuleViolationException("Pasif ERP ürünü vitrinde yayınlanamaz.");
        }
        p.setIsPublished(publish);
    }

    // ───────────────────────────── kategoriler ─────────────────────────────

    @Transactional(readOnly = true)
    public List<CategoryDto> listCategories(Long companyId, Long storefrontId) {
        storefront(companyId, storefrontId);
        return categories.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, storefrontId).stream()
                .map(StorefrontCatalogService::toDto).toList();
    }

    @Transactional
    public CategoryDto createCategory(Long companyId, CategoryDto d) {
        storefront(companyId, d.storefrontId());
        StorefrontCategory c = new StorefrontCategory();
        c.setCompanyId(companyId);
        c.setStorefrontId(d.storefrontId());
        applyCategory(c, d, companyId, null);
        return toDto(categories.saveAndFlush(c));
    }

    @Transactional
    public CategoryDto updateCategory(Long companyId, Long id, CategoryDto d) {
        StorefrontCategory c = category(companyId, id);
        applyCategory(c, d, companyId, id);
        return toDto(categories.saveAndFlush(c));
    }

    @Transactional
    public void deleteCategory(Long companyId, Long id) {
        StorefrontCategory c = category(companyId, id);
        if (categories.existsByParentId(id) || products.existsByCategoryId(id)) {
            throw new BusinessRuleViolationException("Alt kategorisi ya da ürünü olan kategori silinemez.");
        }
        categories.delete(c);
    }

    private void applyCategory(StorefrontCategory c, CategoryDto d, Long companyId, Long selfId) {
        if (blank(d.name()) || d.name().length() > 150) {
            throw new BusinessRuleViolationException("Kategori adı 1-150 karakter olmalıdır.");
        }
        c.setName(d.name().trim());
        long self = selfId == null ? -1L : selfId;
        Long sf = c.getStorefrontId();
        c.setSlug(blank(d.slug()) ? uniqueSlug(d.name(), s -> categories.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(sf, s, self))
                : explicitSlug(d.slug(), categories.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(sf, d.slug().trim(), self)));
        if (d.parentId() != null) {
            StorefrontCategory parent = category(companyId, d.parentId());
            if (!parent.getStorefrontId().equals(sf)) {
                throw new BusinessRuleViolationException("Üst kategori aynı vitrine ait olmalıdır.");
            }
            for (StorefrontCategory a = parent; a != null; a = a.getParentId() == null ? null : category(companyId, a.getParentId())) {
                if (a.getId().equals(selfId)) {
                    throw new BusinessRuleViolationException("Kategori kendi alt kategorisinin altına taşınamaz.");
                }
            }
        }
        c.setParentId(d.parentId());
        c.setSortOrder(d.sortOrder() == null ? 0 : d.sortOrder());
        c.setIsActive(d.isActive() == null || d.isActive());
    }

    // ───────────────────────────── içerik sayfaları ─────────────────────────────

    @Transactional(readOnly = true)
    public List<PageDto> listPages(Long companyId, Long storefrontId) {
        storefront(companyId, storefrontId);
        return pages.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, storefrontId).stream()
                .map(StorefrontCatalogService::toDto).toList();
    }

    @Transactional
    public PageDto createPage(Long companyId, PageDto d) {
        storefront(companyId, d.storefrontId());
        StorefrontPage p = new StorefrontPage();
        p.setCompanyId(companyId);
        p.setStorefrontId(d.storefrontId());
        String type = d.pageType() == null ? "CUSTOM" : d.pageType();
        if (!PAGE_TYPES.contains(type) || LEGAL_TYPES.contains(type)) {
            throw new BusinessRuleViolationException("Hukuki sayfalar vitrinle birlikte oluşturulur; yeni sayfa türü ABOUT, CONTACT, FAQ veya CUSTOM olmalıdır.");
        }
        p.setPageType(type);
        p.setSlug(blank(d.slug()) ? uniqueSlug(d.title(), s -> pages.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(d.storefrontId(), s, -1L))
                : explicitSlug(d.slug(), pages.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(d.storefrontId(), d.slug().trim(), -1L)));
        applyPage(p, d);
        return toDto(pages.saveAndFlush(p));
    }

    @Transactional
    public PageDto updatePage(Long companyId, Long id, PageDto d) {
        StorefrontPage p = page(companyId, id);
        if (!blank(d.slug()) && !d.slug().trim().equalsIgnoreCase(p.getSlug())) {
            if (Boolean.TRUE.equals(p.getIsRequired())) {
                throw new BusinessRuleViolationException("Zorunlu sayfanın adresi (slug) değiştirilemez.");
            }
            p.setSlug(explicitSlug(d.slug(), pages.existsByStorefrontIdAndSlugIgnoreCaseAndIdNot(p.getStorefrontId(), d.slug().trim(), id)));
        }
        applyPage(p, d);
        return toDto(pages.saveAndFlush(p));
    }

    @Transactional
    public void deletePage(Long companyId, Long id) {
        StorefrontPage p = page(companyId, id);
        if (Boolean.TRUE.equals(p.getIsRequired())) {
            throw new BusinessRuleViolationException("Zorunlu (hukuki) sayfa silinemez.");
        }
        pages.delete(p);
    }

    /** Vitrin oluşturulurken çağrılır: tipine göre zorunlu hukuki sayfa yuvalarını boş gövdeyle açar. */
    @Transactional
    public void seedRequiredPages(Long companyId, Long storefrontId, String storefrontType) {
        int order = 0;
        for (String[] t : "B2B".equals(storefrontType) ? REQUIRED_B2B : REQUIRED_B2C) {
            StorefrontPage p = new StorefrontPage();
            p.setCompanyId(companyId);
            p.setStorefrontId(storefrontId);
            p.setPageType(t[0]);
            p.setSlug(t[1]);
            p.setTitle(t[2]);
            p.setIsRequired(true);
            p.setSortOrder(order++);
            pages.save(p);
        }
    }

    private void applyPage(StorefrontPage p, PageDto d) {
        if (blank(d.title()) || d.title().length() > 200) {
            throw new BusinessRuleViolationException("Sayfa başlığı 1-200 karakter olmalıdır.");
        }
        p.setTitle(d.title().trim());
        p.setBody(limit(d.body(), MAX_BODY, "Sayfa içeriği"));
        boolean publish = Boolean.TRUE.equals(d.isPublished());
        if (publish && blank(p.getBody())) {
            throw new BusinessRuleViolationException("İçeriği boş olan sayfa yayınlanamaz.");
        }
        p.setIsPublished(publish);
        p.setShowInFooter(d.showInFooter() == null || d.showInFooter());
        p.setSortOrder(d.sortOrder() == null ? p.getSortOrder() : d.sortOrder());
        p.setUpdatedAt(LocalDateTime.now());
    }

    // ───────────────────────────── yardımcılar ─────────────────────────────

    private void storefront(Long companyId, Long storefrontId) {
        if (storefrontId == null || storefronts.findByIdAndCompanyIdAndIsDeletedFalse(storefrontId, companyId).isEmpty()) {
            throw new BusinessRuleViolationException("Vitrin bulunamadı: id=" + storefrontId);
        }
    }

    private Product erpProduct(Long companyId, Long productId) {
        return erpProducts.findByIdAndCompanyIdAndIsDeletedFalse(productId == null ? -1L : productId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Ürün bulunamadı: id=" + productId));
    }

    /** Kategori (ve alt kategorileri) pasife alınırsa vitrinde gizlenecek yayındaki ürün sayısı. */
    @Transactional(readOnly = true)
    public int publishedProductsUnder(Long companyId, Long categoryId) {
        StorefrontCategory c = category(companyId, categoryId);
        List<StorefrontCategory> all = categories.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, c.getStorefrontId());
        Set<Long> ids = new HashSet<>(Set.of(categoryId));
        boolean grew = true;
        while (grew) {
            grew = false;
            for (StorefrontCategory x : all) {
                if (x.getParentId() != null && ids.contains(x.getParentId()) && ids.add(x.getId())) {
                    grew = true;
                }
            }
        }
        return (int) products.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(companyId, c.getStorefrontId()).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsPublished()) && p.getCategoryId() != null && ids.contains(p.getCategoryId())).count();
    }

    private StorefrontCategory category(Long companyId, Long id) {
        return categories.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin kategorisi bulunamadı: id=" + id));
    }

    private StorefrontPage page(Long companyId, Long id) {
        return pages.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Sayfa bulunamadı: id=" + id));
    }

    /** Türkçe harfleri sadeleştirip URL için güvenli slug üretir (yerelden bağımsız). */
    static String slugify(String text) {
        String s = text == null ? "" : text.replace('ç', 'c').replace('Ç', 'c').replace('ğ', 'g').replace('Ğ', 'g')
                .replace('ı', 'i').replace('İ', 'i').replace('ö', 'o').replace('Ö', 'o').replace('ş', 's').replace('Ş', 's')
                .replace('ü', 'u').replace('Ü', 'u');
        s = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.length() > MAX_SLUG ? s.substring(0, MAX_SLUG).replaceAll("-+$", "") : s;
    }

    private static String uniqueSlug(String source, java.util.function.Predicate<String> taken) {
        String base = slugify(source);
        if (base.isEmpty()) {
            throw new BusinessRuleViolationException("Adres (slug) üretilemedi; ad ya da adres girin.");
        }
        String candidate = base;
        for (int i = 2; taken.test(candidate); i++) {
            String suffix = "-" + i;
            candidate = (base.length() + suffix.length() > MAX_SLUG ? base.substring(0, MAX_SLUG - suffix.length()) : base) + suffix;
        }
        return candidate;
    }

    private static String explicitSlug(String slug, boolean taken) {
        String s = slug.trim().toLowerCase(Locale.ROOT);
        if (s.length() > MAX_SLUG || !SLUG.matcher(s).matches()) {
            throw new BusinessRuleViolationException("Adres (slug) yalnız küçük harf, rakam ve tire içermeli (örn. kirmizi-tisort).");
        }
        if (taken) {
            throw new BusinessRuleViolationException("Bu adres (slug) bu vitrinde zaten kullanılıyor: " + s);
        }
        return s;
    }

    private static String limit(String v, int max, String label) {
        if (v == null || v.isBlank()) {
            return null;
        }
        if (v.length() > max) {
            throw new BusinessRuleViolationException(label + " en fazla " + max + " karakter olabilir.");
        }
        return v.trim();
    }

    private static String clip(String v, int max) {
        return v.length() > max ? v.substring(0, max) : v;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static ProductEntryDto toDto(StorefrontProduct p, Product erp) {
        return new ProductEntryDto(p.getId(), p.getStorefrontId(), p.getProductId(), erp == null ? null : erp.getStockCode(),
                erp == null ? null : erp.getProductName(), p.getCategoryId(), p.getSlug(), p.getDisplayName(), p.getShortDescription(),
                p.getDescription(), p.getSeoTitle(), p.getSeoDescription(), p.getSortOrder(), p.getIsPublished(), p.getRowVersion());
    }

    private static CategoryDto toDto(StorefrontCategory c) {
        return new CategoryDto(c.getId(), c.getStorefrontId(), c.getParentId(), c.getName(), c.getSlug(), c.getSortOrder(), c.getIsActive());
    }

    private static PageDto toDto(StorefrontPage p) {
        return new PageDto(p.getId(), p.getStorefrontId(), p.getPageType(), p.getSlug(), p.getTitle(), p.getBody(), p.getIsPublished(),
                p.getShowInFooter(), p.getSortOrder(), p.getIsRequired());
    }
}
