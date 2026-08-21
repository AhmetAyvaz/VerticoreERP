package com.serp.repository;

import com.serp.domain.inventory.Product;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByCompanyIdAndStockCodeAndIsDeletedFalse(Long companyId, String stockCode);

    Optional<Product> findByCompanyIdAndBarcodeAndIsDeletedFalse(Long companyId, String barcode);

    /** bkz. GÖREV bölüm 3.C.2 (CategoryService silme guard'i - "altinda aktif urun olan kategori silinemez"). */
    boolean existsByCompanyIdAndCategoryIdAndIsDeletedFalse(Long companyId, Long categoryId);

    List<Product> findByCompanyIdAndCategoryIdAndIsDeletedFalse(Long companyId, Long categoryId);
}
