package com.serp.repository;

import com.serp.domain.inventory.StockCounting;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockCountingRepository extends JpaRepository<StockCounting, Long> {

    /** bkz. GÖREV bölüm 1 (madde 88) - Stok Sayım Fişleri Listesi (`/inventory/counting/list`,
     * sidebar'daki TEK giriş noktası). Madde 87'nin "şirket başına tek aktif DRAFT" modeli
     * TAMAMEN kaldırıldı - artık her sayım kendi id'siyle bağımsız adreslenir. */
    List<StockCounting> findByCompanyIdOrderByIdDesc(Long companyId);
}
