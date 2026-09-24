package com.serp.service;

import com.serp.domain.inventory.BarcodeSourceType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductBarcode;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.web.dto.ProductBarcodeDto;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. GÖREV bölüm 2-3 (madde 45) - `PartyAddressUpsertService`/`PartyContactUpsertService`
 * ile AYNI desen: Ürün Kartı Kaydet isteğinin `barcodes[]` payload'ı, ürün verisiyle AYNI
 * transaction'da (çağıran `ProductController`'ın metodu) toplu upsert edilir.
 *
 * <p>bkz. GÖREV bölüm 3.1 (Çakışma Kontrolü) - burası "son savunma hattı": frontend'in
 * `onBlur` anlık kontrolü API doğrudan çağrılsa (veya iki sekme aynı anda kaydetse) bile
 * atlanabileceğinden, her satır burada da DB'ye karşı TEKRAR doğrulanır - başka bir ürüne
 * ait bir barkodla çakışma varsa TÜM kayıt işlemi (`BusinessRuleViolationException` → 409)
 * reddedilir, hangi ürünle çakıştığı mesajda açıkça belirtilir.
 */
@Service
public class ProductBarcodeUpsertService {

    private final ProductBarcodeRepository productBarcodeRepository;
    private final ProductRepository productRepository;

    public ProductBarcodeUpsertService(ProductBarcodeRepository productBarcodeRepository, ProductRepository productRepository) {
        this.productBarcodeRepository = productBarcodeRepository;
        this.productRepository = productRepository;
    }

    public void upsert(Long companyId, Long productId, List<ProductBarcodeDto> requested) {
        List<ProductBarcode> existing =
                productBarcodeRepository.findByCompanyIdAndProductIdAndIsDeletedFalseOrderByIdAsc(companyId, productId);

        Set<Long> keptIds = new HashSet<>();
        Long wantsPrimaryId = null;
        if (requested != null) {
            for (ProductBarcodeDto req : requested) {
                if (req.getBarcode() == null || req.getBarcode().isBlank()) {
                    continue;
                }
                String barcode = req.getBarcode().trim();
                checkNotUsedByOtherProduct(companyId, barcode, productId);

                ProductBarcode row = null;
                if (req.getId() != null) {
                    row = existing.stream().filter(b -> b.getId().equals(req.getId())).findFirst().orElse(null);
                }
                boolean isNew = row == null;
                if (isNew) {
                    row = new ProductBarcode();
                    row.setCompanyId(companyId);
                    row.setProductId(productId);
                    row.setCreatedAt(LocalDateTime.now());
                }
                row.setBarcode(barcode);
                row.setSourceType(
                        req.getSourceType() != null && req.getSourceType().equals("SYSTEM")
                                ? BarcodeSourceType.SYSTEM
                                : BarcodeSourceType.MANUAL);
                row.setDescription(req.getDescription());
                row.setIsPrimary(false);
                row.setUpdatedAt(LocalDateTime.now());
                ProductBarcode saved = productBarcodeRepository.save(row);
                keptIds.add(saved.getId());
                if (Boolean.TRUE.equals(req.getIsPrimary())) {
                    wantsPrimaryId = saved.getId();
                }
            }
        }

        for (ProductBarcode old : existing) {
            if (!keptIds.contains(old.getId())) {
                old.setIsDeleted(true);
                old.setUpdatedAt(LocalDateTime.now());
                productBarcodeRepository.save(old);
            }
        }

        if (wantsPrimaryId != null) {
            Long targetId = wantsPrimaryId;
            productBarcodeRepository
                    .findByCompanyIdAndProductIdAndIsDeletedFalseOrderByIdAsc(companyId, productId)
                    .stream()
                    .filter(b -> b.getId().equals(targetId))
                    .findFirst()
                    .ifPresent(b -> {
                        b.setIsPrimary(true);
                        productBarcodeRepository.save(b);
                    });
        }
    }

    /** bkz. sinif yorumu - Edit Mode Guard: excludeProductId (duzenlenen urunun kendisi) haric tutulur. */
    private void checkNotUsedByOtherProduct(Long companyId, String barcode, Long excludeProductId) {
        productBarcodeRepository
                .findFirstByCompanyIdAndBarcodeAndIsDeletedFalseAndProductIdNot(companyId, barcode, excludeProductId)
                .ifPresent(conflict -> {
                    String productName = productRepository
                            .findById(conflict.getProductId())
                            .map(Product::getProductName)
                            .orElse("bilinmeyen ürün");
                    throw new BusinessRuleViolationException(
                            "Bu barkod (" + barcode + ") \"" + productName + "\" stok kartında zaten eşleştirilmiş!");
                });
    }
}
