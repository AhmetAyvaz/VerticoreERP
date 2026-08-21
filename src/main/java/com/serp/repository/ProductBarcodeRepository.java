package com.serp.repository;

import com.serp.domain.inventory.ProductBarcode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductBarcodeRepository extends JpaRepository<ProductBarcode, Long> {

    List<ProductBarcode> findByCompanyIdAndProductIdAndIsDeletedFalseOrderByIdAsc(Long companyId, Long productId);

    /** bkz. ProductController.list() - liste ekraninda N+1 sorgu olmadan her urunun birincil barkodunu gostermek icin. */
    List<ProductBarcode> findByCompanyIdAndIsDeletedFalseAndIsPrimaryTrue(Long companyId);

    /** bkz. GÖREV bölüm 3.1 (Çakışma Kontrolü) - Edit Mode Guard: excludeProductId ile duzenlenen urunun kendi barkoduna takilmasi engellenir. */
    Optional<ProductBarcode> findFirstByCompanyIdAndBarcodeAndIsDeletedFalseAndProductIdNot(
            Long companyId, String barcode, Long excludeProductId);

    Optional<ProductBarcode> findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(Long companyId, String barcode);
}
