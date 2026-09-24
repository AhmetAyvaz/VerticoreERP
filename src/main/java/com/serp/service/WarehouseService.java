package com.serp.service;

import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.wms.WmsEntryType;
import com.serp.domain.wms.WmsTriggerType;
import com.serp.repository.StockMovementRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.WarehouseDto;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. GÖREV bölüm 4.2/4.3 (Depo Modülü Refactoring). Varsayılan depo
 * TEKİLLİĞİNİ (sistemde her zaman en fazla 1 varsayılan depo) TEK bir
 * transaction içinde garanti eder; ilk oluşturulan depo otomatik
 * varsayılan olur (kullanıcı isDefault=false gönderse bile - hiç varsayılan
 * yoksa bos birakilamaz). Silme, ilişkili stok hareketi varsa parametrik
 * kural (`INV_WAREHOUSE_DELETE_WITH_MOVEMENT_ACTION`) ile korunur, aksi
 * halde soft-delete (`is_deleted=true`) uygulanır.
 */
@Service
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;
    private final StockMovementRepository stockMovementRepository;
    private final DeletePolicyService deletePolicyService;

    public WarehouseService(
            WarehouseRepository warehouseRepository,
            StockMovementRepository stockMovementRepository,
            DeletePolicyService deletePolicyService) {
        this.warehouseRepository = warehouseRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.deletePolicyService = deletePolicyService;
    }

    @Transactional
    public Warehouse create(Long companyId, WarehouseDto request) {
        if (request.getWarehouseCode() != null && !request.getWarehouseCode().isBlank()) {
            warehouseRepository
                    .findByCompanyIdAndWarehouseCodeAndIsDeletedFalse(companyId, request.getWarehouseCode())
                    .ifPresent(w -> {
                        throw new BusinessRuleViolationException(
                                "Bu Depo Kodu (" + request.getWarehouseCode() + ") baska bir depoda zaten kullaniliyor.");
                    });
        }

        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(companyId);
        applyFields(warehouse, request);

        // bkz. GÖREV bölüm 4.2 - sistemde henuz hic depo yoksa ilk depo daima varsayilan olur.
        boolean noWarehouseYet = warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId).isEmpty();
        boolean wantsDefault = Boolean.TRUE.equals(request.getIsDefault()) || noWarehouseYet;
        // bkz. yorum - once is_default=false ile INSERT edilir (V19'daki kismi UNIQUE index
        // her SQL ifadesinde ANINDA kontrol edilir, transaction commit'ine ERTELENMEZ - once
        // true ile insert edip SONRA eskiyi false'a cekmek, ikisinin AYNI ANDA true oldugu bir
        // ara ADIMDA index ihlaline yol acardi). Varsayilan isteniyorsa ikinci bir UPDATE ile,
        // digerleri ONCE temizlendikten SONRA true'ya cekilir.
        warehouse.setIsDefault(false);
        Warehouse saved = warehouseRepository.save(warehouse);
        if (wantsDefault) {
            clearOtherDefaults(companyId, saved.getId());
            saved.setIsDefault(true);
            saved = warehouseRepository.save(saved);
        }
        return saved;
    }

    @Transactional
    public Warehouse update(Long companyId, Long id, WarehouseDto request) {
        Warehouse warehouse = warehouseRepository
                .findById(id)
                .filter(w -> companyId.equals(w.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Depo bulunamadi: id=" + id));

        if (request.getWarehouseCode() != null && !request.getWarehouseCode().isBlank()) {
            warehouseRepository
                    .findByCompanyIdAndWarehouseCodeAndIsDeletedFalse(companyId, request.getWarehouseCode())
                    .filter(w -> !w.getId().equals(id))
                    .ifPresent(w -> {
                        throw new BusinessRuleViolationException(
                                "Bu Depo Kodu (" + request.getWarehouseCode() + ") baska bir depoda zaten kullaniliyor.");
                    });
        }

        applyFields(warehouse, request);
        if (request.getIsActive() != null) {
            warehouse.setIsActive(request.getIsActive());
        }

        boolean wasDefault = Boolean.TRUE.equals(warehouse.getIsDefault());
        boolean wantsDefault = Boolean.TRUE.equals(request.getIsDefault());
        if (wantsDefault) {
            // bkz. yorum create()'te - digerleri ONCE temizlenir, bu satir SONRA true'ya cekilir
            // (kismi UNIQUE index ihlalini onlemek icin).
            clearOtherDefaults(companyId, id);
            warehouse.setIsDefault(true);
        } else if (wasDefault && request.getIsDefault() != null) {
            // bkz. yorum - tek varsayilanin kendisi kaldirilmaya calisilirsa (baska hicbiri
            // varsayilan olmadan) sistem varsayilansiz kalmasin diye reddedilir.
            throw new BusinessRuleViolationException(
                    "Sistemde en az bir varsayilan depo olmalidir - once baska bir depoyu varsayilan yapin.");
        }
        return warehouseRepository.save(warehouse);
    }

    @Transactional
    public void delete(Long companyId, Long id, boolean force) {
        Warehouse warehouse = warehouseRepository
                .findById(id)
                .filter(w -> companyId.equals(w.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Depo bulunamadi: id=" + id));

        boolean hasMovements = stockMovementRepository.existsByWarehouseId(id);
        deletePolicyService.checkDeletable(companyId, "INV_WAREHOUSE_DELETE_WITH_MOVEMENT_ACTION", hasMovements, force);

        warehouse.setIsDeleted(true);
        boolean wasDefault = Boolean.TRUE.equals(warehouse.getIsDefault());
        warehouse.setIsDefault(false);
        warehouseRepository.save(warehouse);

        // bkz. yorum - varsayilan depo silinirse, kalan depolardan biri (varsa) otomatik
        // varsayilan yapilir; sistem varsayilansiz kalmaz.
        if (wasDefault) {
            List<Warehouse> remaining = warehouseRepository.findByCompanyIdAndIsDeletedFalse(companyId);
            if (!remaining.isEmpty()) {
                Warehouse next = remaining.get(0);
                next.setIsDefault(true);
                warehouseRepository.save(next);
            }
        }
    }

    private void clearOtherDefaults(Long companyId, Long keepId) {
        for (Warehouse other : warehouseRepository.findByCompanyIdAndIsDefaultTrueAndIsDeletedFalse(companyId)) {
            if (!other.getId().equals(keepId)) {
                other.setIsDefault(false);
                warehouseRepository.save(other);
            }
        }
    }

    private void applyFields(Warehouse warehouse, WarehouseDto request) {
        warehouse.setWarehouseName(request.getWarehouseName());
        warehouse.setWarehouseType(
                request.getWarehouseType() == null ? WarehouseType.FIXED : WarehouseType.valueOf(request.getWarehouseType()));
        warehouse.setWarehouseCode(request.getWarehouseCode());
        warehouse.setAddress(request.getAddress());
        warehouse.setAddressCountry(request.getAddressCountry());
        warehouse.setAddressCity(request.getAddressCity());
        warehouse.setAddressDistrict(request.getAddressDistrict());
        warehouse.setAddressNeighborhood(request.getAddressNeighborhood());
        warehouse.setAddressFull(request.getAddressFull());
        warehouse.setAddressPostalCode(request.getAddressPostalCode());
        warehouse.setResponsibleName(request.getResponsibleName());
        warehouse.setResponsiblePhone(request.getResponsiblePhone());
        warehouse.setResponsibleEmail(request.getResponsibleEmail());
        // bkz. test.md FP-01 - depo-bazlı negatif stok politikası artık parameter_value
        // (INV_ALLOW_NEGATIVE_STOCK, WAREHOUSE scope); warehouses.allow_negative_stock V144 ile düştü.
        // bkz. PROGRESS madde 141 - WMS Operasyon Kuralları (bkz. Warehouse.java yorumu). Alan
        // gönderilmezse (null) mevcut/varsayılan değer korunur - eski istemciler (bu alanları
        // hiç bilmeyen) depoyu kaydettiğinde WMS ayarları SIFIRLANMAZ.
        if (request.getIsLocationRequired() != null) {
            warehouse.setIsLocationRequired(request.getIsLocationRequired());
        }
        if (request.getHasInboundStaging() != null) {
            warehouse.setHasInboundStaging(request.getHasInboundStaging());
        }
        if (request.getInboundTriggerType() != null && !request.getInboundTriggerType().isBlank()) {
            warehouse.setInboundTriggerType(toTrigger(request.getInboundTriggerType()));
        }
        if (request.getInboundEntryType() != null && !request.getInboundEntryType().isBlank()) {
            warehouse.setInboundEntryType(WmsEntryType.valueOf(request.getInboundEntryType()));
        }
        if (request.getHasOutboundStaging() != null) {
            warehouse.setHasOutboundStaging(request.getHasOutboundStaging());
        }
        if (request.getOutboundTriggerType() != null && !request.getOutboundTriggerType().isBlank()) {
            warehouse.setOutboundTriggerType(toTrigger(request.getOutboundTriggerType()));
        }
    }

    /** "Sipariş Onaylandığında" (ORDER) tetiklemesi hiç uygulanmıyordu (seçilince Mal Kabul/Sevkiyat zemini
     * sessizce devre dışı kalıyordu) - seçenek kaldırıldı. ORDER gönderen eski istemciler INVOICE'a
     * ("İrsaliye/Fatura kesildiğinde") çevrilir; geçersiz değerler {@code valueOf} hatası vermeye devam eder. */
    private static WmsTriggerType toTrigger(String value) {
        WmsTriggerType type = WmsTriggerType.valueOf(value.trim());
        return type == WmsTriggerType.ORDER ? WmsTriggerType.FIRST_DOCUMENT : type;
    }
}
