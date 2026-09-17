package com.serp.repository;

import com.serp.domain.parameter.ParameterValue;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParameterValueRepository extends JpaRepository<ParameterValue, Long> {

    /**
     * bkz. test.md FP-01 FAZ 2 - bir key'in bir tarihte etkili TÜM kapsam dilimleri (tek sorgu).
     * Çağıran, {@code ScopeContext} ile eşleşen en spesifik olanı bellekten seçer.
     */
    @Query("SELECT v FROM ParameterValue v WHERE v.companyId = :companyId AND v.paramKey = :key "
            + "AND v.validFrom <= :date AND (v.validTo IS NULL OR v.validTo > :date)")
    List<ParameterValue> findEffective(@Param("companyId") Long companyId, @Param("key") String key,
            @Param("date") LocalDate date);

    /** Bir key'in TÜM kapsam/versiyon geçmişi (kapalılar dahil), yeni → eski. */
    List<ParameterValue> findByCompanyIdAndParamKeyOrderByValidFromDescIdDesc(Long companyId, String key);

    /** Bir key'in AÇIK (valid_to IS NULL) override'ları. */
    List<ParameterValue> findByCompanyIdAndParamKeyAndValidToIsNullOrderByScopeTypeAscScopeIdAsc(
            Long companyId, String key);

    /**
     * bkz. test.md FP-01 FAZ 3 - Yıl-Bazlı Bordro Parametreleri ekranı: COMPANY kapsamlı, prefix'e
     * uyan tüm dilimler (eski {@code payroll_parameter_versions} listesinin karşılığı).
     *
     * <p>bkz. UI Standardizasyon turu - canlı doğrulamada bulunan bulgu: Hibernate 6, JPQL'de
     * ESCAPE belirtilmeyen HER {@code LIKE} ifadesine otomatik olarak {@code ESCAPE ''} (boş
     * escape) ekliyor - bu, PostgreSQL'in VARSAYILAN backslash-escape davranışını (ESCAPE
     * belirtilmese bile geçerli olan) etkisiz kılıyor, dolayısıyla {@code "HR\\_%"} deseni
     * ASLA eşleşmiyordu (kaçış karakteri olmadan `_` yine tek-karakter joker olduğundan pratikte
     * zararsız, ama niyet net olsun diye açıkça escape edilir). Açık {@code ESCAPE '\'} eklenerek
     * düzeltildi - bu ekran daha önce hiçbir zaman veri göstermiyordu (madde 235 sonrası UI
     * Standardizasyon turunda, "Yıl-Bazlı Bordro Parametreleri" madde 6 canlı testinde bulundu). */
    @Query("SELECT v FROM ParameterValue v WHERE v.companyId = :companyId AND v.scopeType = "
            + "com.serp.domain.parameter.catalog.ScopeType.COMPANY AND v.scopeId IS NULL "
            + "AND v.paramKey LIKE :prefix ESCAPE '\\' ORDER BY v.paramKey ASC, v.validFrom ASC")
    List<ParameterValue> findCompanyScopedByPrefix(@Param("companyId") Long companyId, @Param("prefix") String prefix);

    @Query("SELECT v FROM ParameterValue v WHERE v.companyId = :companyId AND v.paramKey = :key "
            + "AND v.scopeType = com.serp.domain.parameter.catalog.ScopeType.COMPANY AND v.scopeId IS NULL "
            + "AND v.validFrom = :validFrom")
    java.util.Optional<ParameterValue> findCompanySlice(@Param("companyId") Long companyId,
            @Param("key") String key, @Param("validFrom") LocalDate validFrom);
}
