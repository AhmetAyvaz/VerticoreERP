package com.serp.service;

import com.serp.domain.accounting.ProductAccountMapping;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.domain.inventory.Category;
import com.serp.repository.CategoryRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.ProductAccountMappingRepository;
import com.serp.repository.ProductRepository;
import com.serp.web.dto.CategoryDto;
import com.serp.web.dto.CategoryRollupDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. GÖREV bölüm 3 (Stok Modülü - Kategori İlişki Listesi / Sınırsız
 * Hiyerarşi). Materialized-path (ID tabanlı `path`) ağaç yönetimi:
 * oluşturma, yeniden-ebeveynleme (drag&drop + Düzenle formundaki Ana
 * Kategori dropdown'u AYNI bu metodu kullanır), döngüsel bağlantı guard'ı,
 * silme/pasife-alma kuralları ve Recursive CTE tabanlı stok rollup'ı.
 */
@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductAccountMappingRepository productAccountMappingRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public CategoryService(CategoryRepository categoryRepository, ProductRepository productRepository,
            ProductAccountMappingRepository productAccountMappingRepository, ChartOfAccountRepository chartOfAccountRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.productAccountMappingRepository = productAccountMappingRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    /** Kurulum ekrani (Kategori Iliski Listesi) - aktif+pasif, agac client tarafinda parentId'den kurulur. */
    public List<CategoryDto> list(Long companyId) {
        List<Category> all = categoryRepository.findByCompanyIdAndIsDeletedFalseOrderByPathAsc(companyId);
        Set<Long> parentIds = new HashSet<>();
        for (Category c : all) {
            if (c.getParentId() != null) {
                parentIds.add(c.getParentId());
            }
        }
        Map<Long, String> nameById = new HashMap<>();
        for (Category c : all) {
            nameById.put(c.getId(), c.getName());
        }
        return all.stream().map(c -> toDto(c, parentIds.contains(c.getId()), nameById)).toList();
    }

    /** bkz. GÖREV bölüm 3.B.2 - Urun Karti / Fatura-Stok secim ekranlarindaki Autocomplete/Cascader icin: yalnizca AKTIF kategoriler, tam yol etiketiyle. */
    public List<CategoryDto> listActive(Long companyId) {
        List<Category> active = categoryRepository.findByCompanyIdAndStatusTrueAndIsDeletedFalseOrderByPathAsc(companyId);
        Map<Long, String> nameById = new HashMap<>();
        for (Category c : categoryRepository.findByCompanyIdAndIsDeletedFalseOrderByPathAsc(companyId)) {
            nameById.put(c.getId(), c.getName());
        }
        return active.stream().map(c -> toDto(c, false, nameById)).toList();
    }

    @Transactional
    public CategoryDto create(Long companyId, CategoryDto request) {
        String name = requireName(request);
        Category parent = resolveParent(companyId, request.getParentId());
        checkSiblingNameUnique(companyId, request.getParentId(), name, null);

        Category category = new Category();
        category.setCompanyId(companyId);
        category.setName(name);
        category.setCode(normalizeCode(request.getCode()));
        category.setParentId(parent == null ? null : parent.getId());
        category.setStatus(request.getStatus() == null || request.getStatus());
        category.setCreatedAt(LocalDateTime.now());
        category.setUpdatedAt(LocalDateTime.now());
        Category saved = categoryRepository.save(category);

        // bkz. sinif yorumu - path, ID uretildikten SONRA hesaplanip ikinci bir UPDATE ile yazilir.
        saved.setPath((parent == null ? "/" : parent.getPath()) + saved.getId() + "/");
        saved = categoryRepository.save(saved);
        seedDefaultAccountMappings(companyId, saved.getId());

        // bkz. GÖREV bölüm 3.A - pathLabel'in ATA zincirinin TAMAMINI (yalnizca kendi adini
        // degil) icermesi icin sirketin TUM kategori adlari haritalanir (bkz. list()'teki AYNI desen).
        Map<Long, String> nameById = new HashMap<>();
        for (Category c : categoryRepository.findByCompanyIdAndIsDeletedFalseOrderByPathAsc(companyId)) {
            nameById.put(c.getId(), c.getName());
        }
        return toDto(saved, false, nameById);
    }

    /** Ad ve/veya ebeveyn degisikligi - ebeveyn degisirse reparent() ile AYNI dongusel-baglanti guard'indan gecer (bkz. GÖREV bölüm 3.C.1). */
    @Transactional
    public CategoryDto update(Long companyId, Long id, CategoryDto request) {
        Category category = categoryRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Kategori bulunamadı: id=" + id));

        if (request.getName() != null && !request.getName().isBlank()) {
            String newName = request.getName().trim();
            Long effectiveParentId = request.getParentId();
            checkSiblingNameUnique(companyId, effectiveParentId, newName, id);
            category.setName(newName);
        }
        if (request.getCode() != null) {
            category.setCode(normalizeCode(request.getCode()));
        }
        category.setUpdatedAt(LocalDateTime.now());
        Category saved = categoryRepository.save(category);

        // bkz. sinif yorumu - PUT bu projede "full replace" semantigi tasir (diger tum
        // controller'larla tutarli); request.parentId her zaman ISTENEN NIHAI durumdur.
        if (!java.util.Objects.equals(saved.getParentId(), request.getParentId())) {
            saved = doReparent(companyId, saved, request.getParentId());
        }

        Long savedId = saved.getId();
        return list(companyId).stream().filter(c -> c.getId().equals(savedId)).findFirst().orElseThrow();
    }

    /** Ayni davranisi (döngüsel-bağlantı guard'ı dahil) hem Düzenle formu hem de Tree View'daki gerçek drag&drop çağırır. */
    @Transactional
    public CategoryDto reparent(Long companyId, Long id, Long newParentId) {
        Category category = categoryRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Kategori bulunamadı: id=" + id));
        Category saved = doReparent(companyId, category, newParentId);
        return list(companyId).stream().filter(c -> c.getId().equals(saved.getId())).findFirst().orElseThrow();
    }

    private Category doReparent(Long companyId, Category category, Long newParentId) {
        if (newParentId != null && newParentId.equals(category.getId())) {
            throw new IllegalArgumentException("Bir kategori kendi kendinin ust kategorisi olamaz");
        }
        Category newParent = resolveParent(companyId, newParentId);

        // bkz. GÖREV bölüm 3.C.1 (Döngüsel Bağlantı Engeli) - yeni ebeveyn, taşınan düğümün
        // KENDİ alt ağacında (kendisi dahil) olamaz; A'nın üst kategorisi kendi torunu C yapılamaz.
        if (newParentId != null) {
            List<Long> subtreeIds = categoryRepository.findSubtreeIds(companyId, category.getId());
            if (subtreeIds.contains(newParentId)) {
                throw new BusinessRuleViolationException(
                        "Dongusel baglanti: bir kategori kendi alt kategorisinin altina tasinamaz.");
            }
        }

        String oldPrefix = category.getPath();
        String newPrefix = (newParent == null ? "/" : newParent.getPath()) + category.getId() + "/";

        category.setParentId(newParentId);
        category.setPath(newPrefix);
        category.setUpdatedAt(LocalDateTime.now());
        Category saved = categoryRepository.save(category);

        // bkz. sinif yorumu - alt agactaki TUM path'ler tek UPDATE ile eski onek -> yeni onek olarak yeniden yazilir.
        categoryRepository.rewritePathPrefix(companyId, oldPrefix, newPrefix);
        return saved;
    }

    /** bkz. GÖREV bölüm 3.C.2 - Pasife Alma Silsilesi: bir ana kategori pasife alinirsa TUM alt kategoriler de pasiflesir (kaskad). Aktife alma KASKAD DEGILDIR (bilinçli tasarım - bkz. sınıf yorumu üstünde). */
    @Transactional
    public CategoryDto setStatus(Long companyId, Long id, boolean status) {
        Category category = categoryRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Kategori bulunamadı: id=" + id));
        category.setStatus(status);
        category.setUpdatedAt(LocalDateTime.now());
        categoryRepository.save(category);

        if (!status) {
            for (Long descendantId : categoryRepository.findSubtreeIds(companyId, id)) {
                if (descendantId.equals(id)) {
                    continue;
                }
                categoryRepository.findByIdAndCompanyIdAndIsDeletedFalse(descendantId, companyId).ifPresent(descendant -> {
                    descendant.setStatus(false);
                    descendant.setUpdatedAt(LocalDateTime.now());
                    categoryRepository.save(descendant);
                });
            }
        }
        return list(companyId).stream().filter(c -> c.getId().equals(id)).findFirst().orElseThrow();
    }

    /**
     * bkz. GÖREV bölüm 3.C.2 - "Altında aktif ürün olan veya geçmiş stok hareketi bulunan
     * bir kategori veritabanından silinemez." Bu guncel/aktif kod bazindaki tum tabloyu
     * kapsayan gercek bir kural oldugundan (delete_policy parametresinden BAGIMSIZ kesin
     * bir engel), DeletePolicyService'in BLOCK/WARN_AND_ALLOW/ALLOW parametrik desenine
     * DEGIL, "Cascade Delete kesinlikle uygulanmayacaktir" ilkesiyle tutarli olarak, bkz.
     * bölüm 2.B.3'teki AYNI yetim-önleyici (orphan-prevention) mantığa da tabidir: çocuk
     * kategorisi olan bir düğüm silinemez (kaskatlı silme yerine önce taşınmalı/silinmelidir).
     */
    @Transactional
    public void delete(Long companyId, Long id) {
        Category category = categoryRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Kategori bulunamadı: id=" + id));

        if (categoryRepository.existsByCompanyIdAndParentIdAndIsDeletedFalse(companyId, id)) {
            throw new DeleteBlockedException(
                    "Bu kategoriye bagli alt kategoriler bulunmaktadir. Once alt kategorileri siliniz veya baska bir kategoriye tasiyiniz.");
        }
        if (productRepository.existsByCompanyIdAndCategoryIdAndIsDeletedFalse(companyId, id)) {
            throw new DeleteBlockedException(
                    "Bu kategoride aktif ürünler bulunmaktadir. Kategori silinemez - bunun yerine Pasife Al kullanabilirsiniz.");
        }
        if (categoryRepository.existsStockMovementForCategory(companyId, id)) {
            throw new DeleteBlockedException(
                    "Bu kategoriye ait gecmis stok hareketleri bulunmaktadir. Kategori silinemez - bunun yerine Pasife Al kullanabilirsiniz.");
        }
        category.setIsDeleted(true);
        category.setUpdatedAt(LocalDateTime.now());
        categoryRepository.save(category);
    }

    /** bkz. GÖREV bölüm 3.C.3 - Recursive CTE ile hesaplanan miras alma (inheritance) toplamı. */
    public CategoryRollupDto rollup(Long companyId, Long id) {
        categoryRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Kategori bulunamadı: id=" + id));
        List<Object[]> rows = categoryRepository.aggregateStockBySubtree(companyId, id);
        Object[] row = rows.isEmpty() ? new Object[] {BigDecimal.ZERO, 0L} : rows.get(0);
        BigDecimal totalStock = row[0] == null ? BigDecimal.ZERO : new BigDecimal(row[0].toString());
        long productCount = row[1] == null ? 0L : ((Number) row[1]).longValue();
        return new CategoryRollupDto(id, totalStock, productCount);
    }

    /** bkz. ISLETME_KURULUM_BULGULARI.md madde 19/26 - yeni bir kategori açıldığında Stok Hesap
     * Bağlantısı boş geliyordu, ilk fatura onayında 409 ({@link
     * com.serp.engine.AccountingStrictnessPolicy#allowProductAccountFormulaFallback} üretimde
     * her zaman katı). Bu KATILIĞI KALDIRMAZ - yalnızca en yaygın/varsayılan hesaplar (153.01
     * Stok / 600.01 Satış Geliri / 621.01 STMM Gider) hesap planında GERÇEKTEN VAR olduğunda
     * açık bir satır önceden yazar; kullanıcı Stok Hesap Bağlantısı ekranından değiştirebilir. */
    private void seedDefaultAccountMappings(Long companyId, Long categoryId) {
        java.util.Set<String> accountCodes = new HashSet<>();
        for (var a : chartOfAccountRepository.findByCompanyId(companyId)) {
            if (!Boolean.TRUE.equals(a.getIsDeleted())) {
                accountCodes.add(a.getAccountCode());
            }
        }
        String[][] roles = {{"153", "153.01"}, {"600", "600.01"}, {"621", "621.01"}};
        for (String[] role : roles) {
            String base = role[0];
            String defaultCode = role[1];
            if (!accountCodes.contains(defaultCode)) {
                continue;
            }
            if (productAccountMappingRepository.existsByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCode(
                    companyId, ProductAccountMappingDimensionType.URUN_KATEGORISI, categoryId, base)) {
                continue;
            }
            ProductAccountMapping m = new ProductAccountMapping();
            m.setCompanyId(companyId);
            m.setDimensionType(ProductAccountMappingDimensionType.URUN_KATEGORISI);
            m.setDimensionValueId(categoryId);
            m.setBaseCode(base);
            m.setTargetAccountCode(defaultCode);
            productAccountMappingRepository.save(m);
        }
    }

    private Category resolveParent(Long companyId, Long parentId) {
        if (parentId == null) {
            return null;
        }
        return categoryRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(parentId, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Seçilen ust kategori bulunamadı"));
    }

    private void checkSiblingNameUnique(Long companyId, Long parentId, String name, Long excludeId) {
        boolean duplicate = parentId == null
                ? categoryRepository.existsByCompanyIdAndParentIdIsNullAndNameIgnoreCaseAndIsDeletedFalse(companyId, name)
                : categoryRepository.existsByCompanyIdAndParentIdAndNameIgnoreCaseAndIsDeletedFalse(companyId, parentId, name);
        if (!duplicate) {
            return;
        }
        // excludeId kendisiyle ayni isimse (Duzenle'de isim degismedi) engellenmez - ayrintili kontrol icin ayni parent+id'yi ele.
        if (excludeId != null) {
            List<Category> siblings = parentId == null
                    ? categoryRepository.findByCompanyIdAndIsDeletedFalseOrderByPathAsc(companyId).stream()
                            .filter(c -> c.getParentId() == null)
                            .toList()
                    : categoryRepository.findByCompanyIdAndParentIdAndIsDeletedFalse(companyId, parentId);
            boolean onlySelf = siblings.stream()
                    .filter(c -> c.getName().equalsIgnoreCase(name))
                    .allMatch(c -> c.getId().equals(excludeId));
            if (onlySelf) {
                return;
            }
        }
        throw new BusinessRuleViolationException("Bu isimde bir kategori zaten ayni ust kategori altinda mevcut: " + name);
    }

    private String requireName(CategoryDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Kategori Adi zorunludur");
        }
        return request.getName().trim();
    }

    /** bkz. GÖREV bölüm 1 (madde 45) - bos string'i null'a cevirir, bosluklari kirpar (numaratör tokeni icin tutarli). */
    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return code.trim();
    }

    private CategoryDto toDto(Category category, boolean hasChildren, Map<Long, String> nameById) {
        CategoryDto dto = new CategoryDto();
        dto.setId(category.getId());
        dto.setName(category.getName());
        dto.setCode(category.getCode());
        dto.setParentId(category.getParentId());
        dto.setStatus(category.getStatus());
        dto.setHasChildren(hasChildren);
        dto.setPathLabel(pathLabel(category.getPath(), nameById));
        return dto;
    }

    /** "/1/14/53/" -> "Gida > Mantar Ürünleri > Taze Mantar" (ID'ler dinamik olarak isme cevrilir - bkz. GÖREV bölüm 3.A). */
    private String pathLabel(String path, Map<Long, String> nameById) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String[] parts = path.split("/");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            try {
                Long segmentId = Long.parseLong(part);
                String name = nameById.get(segmentId);
                if (name != null) {
                    if (sb.length() > 0) {
                        sb.append(" > ");
                    }
                    sb.append(name);
                }
            } catch (NumberFormatException ignored) {
                // path her zaman ID tabanlidir - beklenmeyen bir segment sessizce atlanir.
            }
        }
        return sb.toString();
    }
}
