package com.serp.repository;

import com.serp.domain.parameter.Numerator;
import com.serp.domain.parameter.NumeratorObjectType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NumeratorRepository extends JpaRepository<Numerator, Long> {

    List<Numerator> findByCompanyIdOrderByObjectTypeAsc(Long companyId);

    Optional<Numerator> findByCompanyIdAndObjectType(Long companyId, NumeratorObjectType objectType);

    /**
     * bkz. GÖREV bölüm 3.2 (Race Condition Prevention) - "SELECT FOR UPDATE" yerine BİLİNÇLİ
     * olarak TEK bir native `UPDATE ... RETURNING` tercih edildi: Postgres bu tek ifadeyi
     * satır bazında otomatik kilitler, ayrı bir SELECT+UPDATE arasında hicbir ara adim/yaris
     * penceresi olmaz (SELECT FOR UPDATE + ayri UPDATE'e gore daha az lock-sure'si ve daha
     * basit hata modeli). Yil-basi-sifirlama KONTROLU DE AYNI ifade icinde (CASE WHEN) yapilir
     * - "once sifirla, sonra artir" gibi iki adimli bir mantik OLSAYDI, tam yil sinirinda
     * (31 Aralik 23:59:59 -> 1 Ocak 00:00:00) es zamanli iki istek arasinda kisa bir yaris
     * penceresi olusabilirdi; tek ifade bunu yapisal olarak imkansiz kilar.
     */
    @Query(
            value =
                    """
                    UPDATE numerators
                    SET current_counter = CASE
                            WHEN yearly_reset = true AND (last_reset_year IS NULL OR last_reset_year <> :year) THEN 1
                            ELSE current_counter + 1
                        END,
                        last_reset_year = CASE WHEN yearly_reset = true THEN :year ELSE last_reset_year END,
                        updated_at = now()
                    WHERE id = :id
                    RETURNING current_counter
                    """,
            nativeQuery = true)
    Long incrementAndGet(@Param("id") Long id, @Param("year") int year);

    /** bkz. test.md KAT-MUHASEBE-16 - numaratör sayacını EN AZ {@code floor} değerine çeker
     * (yalnızca gerisindeyse). Sayaç bir rollback/yarış sonucu ilgili belge tablosunun gerçek
     * maksimumunun altına düşerse çakışma üretiyordu; bu self-heal onu tek atomik ifadeyle
     * onarır. {@code yearly_reset} numaratörlere DOKUNULMAZ (onlar bilinçli olarak 1'e döner). */
    @Modifying
    @Query(value =
            "UPDATE numerators SET current_counter = GREATEST(current_counter, :floor), updated_at = now() "
                    + "WHERE id = :id AND yearly_reset = false AND current_counter < :floor",
            nativeQuery = true)
    int bumpCounterFloor(@Param("id") Long id, @Param("floor") long floor);
}
