package com.serp.repository;

import com.serp.domain.parameter.MasterDataItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MasterDataItemRepository extends JpaRepository<MasterDataItem, Long> {

    List<MasterDataItem> findByCompanyIdAndCategoryOrderByDisplayOrderAscNameAsc(Long companyId, String category);

    List<MasterDataItem> findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(Long companyId, String category);

    Optional<MasterDataItem> findByIdAndCompanyId(Long id, Long companyId);
}
