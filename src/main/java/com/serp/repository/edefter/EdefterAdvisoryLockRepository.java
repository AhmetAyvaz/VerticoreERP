package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterPeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * bkz. PROGRESS madde 127 FAZ 5 - spec §15, §49-50. Postgres transaction-kapsamlı advisory
 * lock: aynı şirket + mali yıl için AYNI ANDA yalnızca bir numaralandırma işlemi çalışabilir.
 * {@code pg_try_advisory_xact_lock} true dönerse kilit alınmıştır ve transaction sonunda
 * otomatik bırakılır; false ise başka bir numaralandırma sürüyordur.
 *
 * <p>({@code EdefterPeriod}'a bağlanır çünkü Spring Data bir entity gerektirir; sorgular
 * entity'yi kullanmaz.)
 */
public interface EdefterAdvisoryLockRepository extends JpaRepository<EdefterPeriod, Long> {

    @Query(value = "SELECT pg_try_advisory_xact_lock(:namespace, :key)", nativeQuery = true)
    boolean tryNumberingLock(@Param("namespace") int namespace, @Param("key") int key);
}
