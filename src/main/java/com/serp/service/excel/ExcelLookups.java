package com.serp.service.excel;

import com.serp.domain.common.PartyType;
import com.serp.repository.CategoryRepository;
import com.serp.repository.PartyGroupRepository;
import com.serp.repository.WarehouseRepository;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 120 bölüm 3 - Excel'de yabancı anahtarlar İSİM olarak yazılır
 * (kullanıcı iç ID'leri bilmez). Import'ta isim -&gt; id, export'ta id -&gt; isim çözümü burada.
 * İsim bulunamazsa {@link IllegalArgumentException} - çağıran RowError'a çevirir.
 */
@Component
public class ExcelLookups {

    private final PartyGroupRepository partyGroupRepository;
    private final CategoryRepository categoryRepository;
    private final WarehouseRepository warehouseRepository;

    public ExcelLookups(PartyGroupRepository partyGroupRepository, CategoryRepository categoryRepository,
            WarehouseRepository warehouseRepository) {
        this.partyGroupRepository = partyGroupRepository;
        this.categoryRepository = categoryRepository;
        this.warehouseRepository = warehouseRepository;
    }

    public Long partyGroupId(Long companyId, PartyType type, String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return partyGroupRepository
                .findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(companyId, type).stream()
                .filter(g -> name.trim().equalsIgnoreCase(g.getName()))
                .map(g -> g.getId())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        (type == PartyType.CUSTOMER ? "Müşteri" : "Tedarikçi") + " grubu bulunamadı: " + name));
    }

    public String partyGroupName(Long companyId, PartyType type, Long id) {
        if (id == null) {
            return "";
        }
        return partyGroupRepository
                .findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(companyId, type).stream()
                .filter(g -> id.equals(g.getId()))
                .map(g -> g.getName())
                .findFirst()
                .orElse("");
    }

    public Long categoryId(Long companyId, String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return categoryRepository.findByCompanyIdAndIsDeletedFalseOrderByPathAsc(companyId).stream()
                .filter(c -> name.trim().equalsIgnoreCase(c.getName()))
                .map(c -> c.getId())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Kategori bulunamadı: " + name));
    }

    public String categoryName(Long companyId, Long id) {
        if (id == null) {
            return "";
        }
        return categoryRepository.findByCompanyIdAndIsDeletedFalseOrderByPathAsc(companyId).stream()
                .filter(c -> id.equals(c.getId()))
                .map(c -> c.getName())
                .findFirst()
                .orElse("");
    }

    public Long warehouseId(Long companyId, String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .filter(w -> name.trim().equalsIgnoreCase(w.getWarehouseName()))
                .map(w -> w.getId())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Depo bulunamadı: " + name));
    }

    public String warehouseName(Long companyId, Long id) {
        if (id == null) {
            return "";
        }
        return warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .filter(w -> id.equals(w.getId()))
                .map(w -> w.getWarehouseName())
                .findFirst()
                .orElse("");
    }
}
