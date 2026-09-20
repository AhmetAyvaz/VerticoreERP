package com.serp.repository;

import com.serp.domain.inventory.ProductType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" tanım modülü. */
public interface ProductTypeRepository extends JpaRepository<ProductType, Long> {

    List<ProductType> findByCompanyIdAndIsDeletedFalseOrderBySortOrderAscNameAsc(Long companyId);

    List<ProductType> findByCompanyIdAndStatusTrueAndIsDeletedFalseOrderBySortOrderAscNameAsc(Long companyId);

    Optional<ProductType> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    boolean existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(Long companyId, String code);

    Optional<ProductType> findByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(Long companyId, String code);

    boolean existsByCompanyIdAndNameIgnoreCaseAndIsDeletedFalse(Long companyId, String name);

    /** bkz. PROGRESS madde 125 bölüm 1 - stok hareket muafiyeti + kritik stok alarm dışlaması. */
    List<ProductType> findByCompanyIdAndIsServiceTrueAndIsDeletedFalse(Long companyId);

    /** Ürün tipi kodunun "Hizmet Ürünü (Stok Takibi Yapılmaz)" işaretli olup olmadığı - sabit "HIZMET" kod kontrollerinin yerini alır. */
    boolean existsByCompanyIdAndCodeIgnoreCaseAndIsServiceTrueAndIsDeletedFalse(Long companyId, String code);
}
