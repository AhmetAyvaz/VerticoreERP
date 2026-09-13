package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseLocation;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.WarehouseLocationRepository;
import com.serp.repository.WarehouseRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. sohbet geçmişi - kullanıcı canlı ekranda "Lokasyon Takibi Gerekli mi?" işaretsiz bir
 * depoya lokasyon ekleyebildiğini bildirdi (checkbox hiçbir yerde - ne FE ne BE - gate
 * etmiyordu) + tip hiyerarşisi (ZONE/AISLE/RACK/CABINET/DRAWER/BIN) hiç doğrulanmıyordu.
 */
@SpringBootTest
@Transactional
class WarehouseLocationServiceGateTest {

    private static final Long COMPANY = 1L;

    @Autowired WarehouseLocationService locationService;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired WarehouseLocationRepository locationRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void newLocation_onWarehouseWithoutLocationTracking_isRejected() {
        Warehouse w = persistWarehouse(false);
        WarehouseLocation loc = newLocation(w.getId(), null, "ZONE", "A");

        assertThatThrownBy(() -> locationService.save(COMPANY, loc))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lokasyon Takibi Gerekli mi");
        assertThat(locationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(COMPANY, w.getId())).isEmpty();
    }

    @Test
    void newLocation_onWarehouseWithLocationTracking_isAllowed() {
        Warehouse w = persistWarehouse(true);
        WarehouseLocation loc = newLocation(w.getId(), null, "ZONE", "A");

        WarehouseLocation saved = locationService.save(COMPANY, loc);

        assertThat(saved.getId()).isNotNull();
    }

    /** bkz. sınıf yorumu - checkbox sonradan kapatılsa bile var olan lokasyon düzenlenebilmeli. */
    @Test
    void editingExistingLocation_isAllowedEvenAfterTrackingDisabled() {
        Warehouse w = persistWarehouse(true);
        WarehouseLocation saved = locationService.save(COMPANY, newLocation(w.getId(), null, "ZONE", "A"));

        w.setIsLocationRequired(false);
        warehouseRepository.save(w);

        saved.setCode("A-RENAMED");
        WarehouseLocation edited = locationService.save(COMPANY, saved);

        assertThat(edited.getCode()).isEqualTo("A-RENAMED");
    }

    @Test
    void parentChildTypeHierarchy_shallowerChildUnderDeeperParent_isRejected() {
        Warehouse w = persistWarehouse(true);
        WarehouseLocation bin = locationService.save(COMPANY, newLocation(w.getId(), null, "BIN", "B1"));

        // ZONE, bir BIN'in altına eklenemez (ZONE seviye 0, BIN seviye 4 - çocuk ebeveynden sığ).
        WarehouseLocation invalidZone = newLocation(w.getId(), bin.getId(), "ZONE", "Z1");

        assertThatThrownBy(() -> locationService.save(COMPANY, invalidZone))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("daha DERİN");
    }

    @Test
    void parentChildTypeHierarchy_deeperChildUnderShallowerParent_isAllowed() {
        Warehouse w = persistWarehouse(true);
        WarehouseLocation zone = locationService.save(COMPANY, newLocation(w.getId(), null, "ZONE", "Z1"));

        WarehouseLocation rack = locationService.save(COMPANY, newLocation(w.getId(), zone.getId(), "RACK", "Z1-R1"));

        assertThat(rack.getParentId()).isEqualTo(zone.getId());
    }

    @Test
    void bulkGenerate_onWarehouseWithoutLocationTracking_isRejected() {
        Warehouse w = persistWarehouse(false);

        assertThatThrownBy(() -> locationService.bulkGenerate(COMPANY, w.getId(), List.of("A"),
                1, 1, 1, 1, 1, 1, "-", 2, "BIN", true))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Lokasyon Takibi Gerekli mi");
    }

    @Test
    void bulkGenerate_withShallowLeafType_isRejected() {
        Warehouse w = persistWarehouse(true);

        // ara düğümler ZONE/AISLE/RACK olarak sabit üretildiğinden yaprak RACK'ten sığ olamaz.
        assertThatThrownBy(() -> locationService.bulkGenerate(COMPANY, w.getId(), List.of("A"),
                1, 1, 1, 1, 1, 1, "-", 2, "RACK", true))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("CABINET/DRAWER/BIN");
    }

    @Test
    void bulkGenerate_withValidLeafType_producesFullHierarchy() {
        Warehouse w = persistWarehouse(true);

        var result = locationService.bulkGenerate(COMPANY, w.getId(), List.of("A"),
                1, 1, 1, 1, 1, 2, "-", 2, "BIN", true);

        assertThat(result.created()).isEqualTo(2);
        List<WarehouseLocation> all = locationRepository.findByCompanyIdAndWarehouseIdOrderByCodeAsc(COMPANY, w.getId());
        assertThat(all).extracting(WarehouseLocation::getLocationType)
                .contains("ZONE", "AISLE", "RACK", "BIN");
    }

    private WarehouseLocation newLocation(Long warehouseId, Long parentId, String type, String code) {
        WarehouseLocation loc = new WarehouseLocation();
        loc.setWarehouseId(warehouseId);
        loc.setParentId(parentId);
        loc.setLocationType(type);
        loc.setCode(code + "-" + (seq++));
        return loc;
    }

    private Warehouse persistWarehouse(boolean isLocationRequired) {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("WLGate Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsLocationRequired(isLocationRequired);
        return warehouseRepository.save(w);
    }
}
