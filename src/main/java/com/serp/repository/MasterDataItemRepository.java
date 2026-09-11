package com.serp.repository;

import com.serp.domain.parameter.MasterDataItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MasterDataItemRepository extends JpaRepository<MasterDataItem, Long> {

    /** bkz. PROGRESS madde 144/2 - TCMB senkronizasyonuna dahil edilecek para birimi kodları
     * (TÜM şirketlerin aktif CURRENCY kayıtlarının birleşimi - {@code exchange_rates} global).
     * TRY hariç tutulur (kur tutulmaz, 1 kabul edilir). */
    @Query("select distinct upper(m.code) from MasterDataItem m "
            + "where m.category = 'CURRENCY' and m.isActive = true and m.code is not null "
            + "and upper(m.code) <> 'TRY'")
    List<String> findActiveCurrencyCodes();

    /** bkz. CompanyProvisioningService (madde 159) - yeni şirket oluştururken şablon şirketin
     * TÜM master data kalemlerini (tüm kategoriler) klonlamak için. */
    List<MasterDataItem> findByCompanyId(Long companyId);

    List<MasterDataItem> findByCompanyIdAndCategoryOrderByDisplayOrderAscNameAsc(Long companyId, String category);

    List<MasterDataItem> findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(Long companyId, String category);

    Optional<MasterDataItem> findByIdAndCompanyId(Long id, Long companyId);

    /** bkz. PROGRESS madde 130 (test.md BUG-L-002) - Excel/Şirket Kurulum import idempotency:
     * aynı kod zaten varsa yeni satır YARATILMAZ, mevcut güncellenir. */
    Optional<MasterDataItem> findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(Long companyId, String category, String code);

    Optional<MasterDataItem> findFirstByCompanyIdAndCategoryAndNameIgnoreCase(Long companyId, String category, String name);
}
