package com.serp.repository;

import com.serp.domain.inventory.KitComponentConsumption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KitComponentConsumptionRepository extends JpaRepository<KitComponentConsumption, Long> {
    List<KitComponentConsumption> findBySourceTypeAndSourceItemId(String sourceType, Long sourceItemId);

    /** bkz. PROGRESS madde 185 - kit iadesinde SERIAL bileşenin GERÇEKTEN bu kit'in bir SATIŞINDA
     * tüketildiğini doğrular (rastgele/hatalı bir seri no ile "iade" fabrikasyonunu engeller). */
    boolean existsByKitProductIdAndComponentProductIdAndSerialNoAndSourceType(
            Long kitProductId, Long componentProductId, String serialNo, String sourceType);

    /** bkz. PROGRESS madde 186 - fatura iptalinde (kullanıcı seçimi olmadan) orijinal satışın TAM
     * olarak hangi lot/seri(ler)i tükettiğini bulmak için (bkz. KitComponentService#restoreInbound
     * javadoc'u - yalnızca sourceItemId AYNI kalem id'si olduğunda eşleşir). */
    List<KitComponentConsumption> findBySourceTypeAndSourceItemIdAndKitProductIdAndComponentProductId(
            String sourceType, Long sourceItemId, Long kitProductId, Long componentProductId);
}
