package com.serp.repository;

import com.serp.domain.company.FiscalYear;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FiscalYearRepository extends JpaRepository<FiscalYear, Long> {

    List<FiscalYear> findByCompanyIdOrderByStartDateDesc(Long companyId);

    /** bkz. GÖREV bölüm 7 - bir tarihin hangi Mali Yıla ait olduğunu bulur (kapsam/kilit
     * kontrolleri için). Şirkette o tarihi kapsayan bir Mali Yıl TANIMLI DEĞİLSE (henüz
     * kurulmamışsa) boş döner - bkz. JournalEntryController, bu durumda kısıtlama UYGULANMAZ
     * (geriye dönük uyumluluk, mevcut fişler Mali Yıl kavramı olmadan girilmişti). */
    Optional<FiscalYear> findByCompanyIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            Long companyId, LocalDate onOrAfterStartDate, LocalDate onOrBeforeEndDate);
}
