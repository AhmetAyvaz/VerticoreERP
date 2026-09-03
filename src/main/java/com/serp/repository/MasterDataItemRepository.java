package com.serp.repository;

import com.serp.domain.parameter.MasterDataItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MasterDataItemRepository extends JpaRepository<MasterDataItem, Long> {

    List<MasterDataItem> findByCompanyIdAndCategoryOrderByDisplayOrderAscNameAsc(Long companyId, String category);

    List<MasterDataItem> findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(Long companyId, String category);

    Optional<MasterDataItem> findByIdAndCompanyId(Long id, Long companyId);

    /** bkz. PROGRESS madde 130 (test.md BUG-L-002) - Excel/Şirket Kurulum import idempotency:
     * aynı kod zaten varsa yeni satır YARATILMAZ, mevcut güncellenir. */
    Optional<MasterDataItem> findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(Long companyId, String category, String code);

    Optional<MasterDataItem> findFirstByCompanyIdAndCategoryAndNameIgnoreCase(Long companyId, String category, String name);
}
