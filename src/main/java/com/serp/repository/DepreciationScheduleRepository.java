package com.serp.repository;

import com.serp.domain.accounting.DepreciationScheduleEntry;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepreciationScheduleRepository extends JpaRepository<DepreciationScheduleEntry, Long> {
    List<DepreciationScheduleEntry> findByAssetIdOrderByPeriodYearAscPeriodMonthAsc(Long assetId);
    void deleteByAssetId(Long assetId);
    List<DepreciationScheduleEntry> findByCompanyIdAndPeriodYearAndPeriodMonthAndPostedFalse(Long companyId, Integer periodYear, Integer periodMonth);
    List<DepreciationScheduleEntry> findByCompanyIdAndPeriodYearAndPeriodMonth(Long companyId, Integer periodYear, Integer periodMonth);

    /** bkz. test.md MUH-01 - {@code postPeriod}'un, talep edilen dönemden ÖNCE atlanmış postalanmamış
     * dönem olup olmadığını bulup otomatik telafi edebilmesi için. */
    List<DepreciationScheduleEntry> findByCompanyIdAndPostedFalseOrderByPeriodYearAscPeriodMonthAsc(Long companyId);
}
