package com.serp.service;

import com.serp.domain.inventory.ProductImage;
import com.serp.repository.ProductImageRepository;
import com.serp.repository.ProductRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 11 - Ürün çoklu resim yönetimi. */
@Service
public class ProductImageService {

    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final int MAX_IMAGE_CHARS = 7_000_000;

    private final ProductImageRepository imageRepository;
    private final ProductRepository productRepository;

    public ProductImageService(ProductImageRepository imageRepository, ProductRepository productRepository) {
        this.imageRepository = imageRepository;
        this.productRepository = productRepository;
    }

    public List<ProductImage> list(Long companyId, Long productId) {
        return imageRepository.findByCompanyIdAndProductIdOrderBySortOrderAsc(companyId, productId);
    }

    @Transactional
    public ProductImage add(Long companyId, Long productId, String imageDataUri) {
        productRepository.findByIdAndCompanyIdAndIsDeletedFalse(productId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Ürün bulunamadı: id=" + productId));
        if (imageDataUri == null || imageDataUri.isBlank() || !imageDataUri.startsWith("data:image/")) {
            throw new BusinessRuleViolationException("Geçersiz resim verisi.");
        }
        // vitrin yalnız bu türleri sunar (SVG sunulmaz); kaydı baştan reddet
        int semi = imageDataUri.indexOf(';');
        if (semi < 0 || !ALLOWED_TYPES.contains(imageDataUri.substring(5, semi)) || !imageDataUri.startsWith(";base64,", semi)) {
            throw new BusinessRuleViolationException("Resim yalnızca JPEG, PNG, WebP veya GIF olabilir.");
        }
        if (imageDataUri.length() > MAX_IMAGE_CHARS) {
            throw new BusinessRuleViolationException("Resim çok büyük (en fazla yaklaşık 5 MB).");
        }
        List<ProductImage> existing = list(companyId, productId);
        ProductImage img = new ProductImage();
        img.setCompanyId(companyId);
        img.setProductId(productId);
        img.setImageDataUri(imageDataUri);
        img.setSortOrder(existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getSortOrder() + 1);
        // bkz. sınıf yorumu - ürünün İLK resmi otomatik ana resim olur.
        img.setIsPrimary(existing.isEmpty());
        img.setCreatedAt(LocalDateTime.now());
        return imageRepository.save(img);
    }

    @Transactional
    public void delete(Long companyId, Long imageId) {
        ProductImage img = imageRepository.findByIdAndCompanyId(imageId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Resim bulunamadı: id=" + imageId));
        boolean wasPrimary = Boolean.TRUE.equals(img.getIsPrimary());
        Long productId = img.getProductId();
        imageRepository.delete(img);
        if (wasPrimary) {
            // bkz. madde 11 - ana resim silinince kalan resimlerden ilki otomatik ana resim olur.
            list(companyId, productId).stream().findFirst().ifPresent(next -> {
                next.setIsPrimary(true);
                imageRepository.save(next);
            });
        }
    }

    @Transactional
    public void setPrimary(Long companyId, Long imageId) {
        ProductImage img = imageRepository.findByIdAndCompanyId(imageId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Resim bulunamadı: id=" + imageId));
        for (ProductImage other : list(companyId, img.getProductId())) {
            boolean shouldBePrimary = other.getId().equals(imageId);
            if (!other.getIsPrimary().equals(shouldBePrimary)) {
                other.setIsPrimary(shouldBePrimary);
                imageRepository.save(other);
            }
        }
    }

    @Transactional
    public void reorder(Long companyId, Long productId, List<Long> orderedImageIds) {
        List<ProductImage> current = list(companyId, productId);
        java.util.Map<Long, ProductImage> byId = new java.util.HashMap<>();
        for (ProductImage img : current) {
            byId.put(img.getId(), img);
        }
        int order = 0;
        for (Long id : orderedImageIds) {
            ProductImage img = byId.get(id);
            if (img == null) {
                continue;
            }
            img.setSortOrder(order++);
            imageRepository.save(img);
        }
    }
}
