package com.serp.repository;

import com.serp.domain.inventory.Product;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByCompanyIdAndStockCodeAndIsDeletedFalse(Long companyId, String stockCode);

    Optional<Product> findByCompanyIdAndBarcodeAndIsDeletedFalse(Long companyId, String barcode);
}
