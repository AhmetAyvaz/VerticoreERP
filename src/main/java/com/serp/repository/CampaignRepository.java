package com.serp.repository;

import com.serp.domain.pricing.Campaign;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CampaignRepository extends JpaRepository<Campaign, Long> {

    List<Campaign> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<Campaign> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    boolean existsByCompanyIdAndCodeAndIsDeletedFalse(Long companyId, String code);

    /** bkz. Faz S / S1d - kupon kodu şirket içinde tekil (büyük/küçük harf duyarsız). */
    boolean existsByCompanyIdAndCouponCodeIgnoreCaseAndIsDeletedFalseAndIdNot(Long companyId, String couponCode, Long id);

    /** bkz. PROGRESS madde 158 — otomatik kod üretimi (KMP-{yıl}-NNNNNN). */
    long countByCompanyIdAndCodeStartingWith(Long companyId, String codePrefix);

    /** bkz. PROGRESS madde 143 - CampaignEngine'in aktif/tarih-aralığındaki adayları çekmesi için;
     * çağıran her iki parametreye de AYNI "şu an" değerini geçer (start &lt;= now &lt;= end). */
    List<Campaign> findByCompanyIdAndIsActiveTrueAndIsDeletedFalseAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            Long companyId, LocalDateTime now1, LocalDateTime now2);

    /** bkz. PROGRESS madde 143 FAZ 3 - fatura ONAYINDA kullanım sayacını atomik artır (delta=+1),
     * İPTALİNDE azalt (delta=-1). Sayaç 0'ın altına düşürülmez. Mevcut approve/cancel simetrisiyle
     * (StockMovement/JournalEntry ters kaydı) AYNI ilke. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Campaign c set c.currentUsageCount = "
            + "case when c.currentUsageCount + :delta < 0 then 0 else c.currentUsageCount + :delta end, "
            + "c.updatedAt = CURRENT_TIMESTAMP where c.id = :id")
    void adjustUsageCount(@Param("id") Long id, @Param("delta") int delta);
}
