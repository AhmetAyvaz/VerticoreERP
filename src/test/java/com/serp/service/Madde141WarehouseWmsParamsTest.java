package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.wms.WmsEntryType;
import com.serp.domain.wms.WmsTriggerType;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.WarehouseDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 141 FAZ 1 - Depo'nun yeni WMS Operasyon Kuralları alanları: varsayılan
 * (WMS'siz) davranış korunur, alanlar kaydedilip okunabilir, kısmi güncelleme mevcut ayarları
 * sıfırlamaz. Mevcut Depo alanları/davranışı (madde 46/135) bu testte KASITLI olarak ayrıca
 * doğrulanmaz - {@link com.serp.service.WarehouseService} zaten başka testlerde kapsanır; burada
 * yalnızca YENİ eklenen alanların REGRESYONSUZ çalıştığı doğrulanır. */
@SpringBootTest
@Transactional
class Madde141WarehouseWmsParamsTest {

    private static final Long COMPANY = 1L;

    @Autowired WarehouseService warehouseService;
    @Autowired WarehouseRepository warehouseRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void newWarehouse_defaultsToWmsDisabled() {
        WarehouseDto req = new WarehouseDto();
        req.setWarehouseName("M141 Depo " + (seq++));
        req.setWarehouseType("FIXED");
        Warehouse w = warehouseService.create(COMPANY, req);
        assertThat(w.getIsLocationRequired()).isFalse();
        assertThat(w.getHasInboundStaging()).isFalse();
        assertThat(w.getInboundTriggerType()).isEqualTo(WmsTriggerType.FIRST_DOCUMENT);
        assertThat(w.getInboundEntryType()).isEqualTo(WmsEntryType.MANUAL);
        assertThat(w.getHasOutboundStaging()).isFalse();
        assertThat(w.getOutboundTriggerType()).isEqualTo(WmsTriggerType.FIRST_DOCUMENT);
    }

    @Test
    void create_withWmsParams_persistsAndReloads() {
        WarehouseDto req = new WarehouseDto();
        req.setWarehouseName("M141 Depo " + (seq++));
        req.setWarehouseType("FIXED");
        req.setIsLocationRequired(true);
        req.setHasInboundStaging(true);
        req.setInboundTriggerType("INVOICE");
        req.setInboundEntryType("BARCODE");
        req.setHasOutboundStaging(true);
        req.setOutboundTriggerType("ORDER");
        Warehouse saved = warehouseService.create(COMPANY, req);

        Warehouse reloaded = warehouseRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getIsLocationRequired()).isTrue();
        assertThat(reloaded.getHasInboundStaging()).isTrue();
        assertThat(reloaded.getInboundTriggerType()).isEqualTo(WmsTriggerType.INVOICE);
        assertThat(reloaded.getInboundEntryType()).isEqualTo(WmsEntryType.BARCODE);
        assertThat(reloaded.getHasOutboundStaging()).isTrue();
        // ORDER (Sipariş Onaylandığında) hiç uygulanmadığından kaldırıldı: gelen ORDER değeri INVOICE olarak kaydedilir.
        assertThat(reloaded.getOutboundTriggerType()).isEqualTo(WmsTriggerType.FIRST_DOCUMENT);
    }

    @Test
    void update_withoutWmsFields_doesNotResetExistingWmsSettings() {
        WarehouseDto req = new WarehouseDto();
        req.setWarehouseName("M141 Depo " + (seq++));
        req.setWarehouseType("FIXED");
        req.setHasInboundStaging(true);
        req.setInboundEntryType("BARCODE");
        Warehouse saved = warehouseService.create(COMPANY, req);

        // bkz. sınıf yorumu - eski istemci gibi WMS alanlarını HİÇ göndermeyen bir güncelleme
        // (null) mevcut ayarları SIFIRLAMAMALI.
        WarehouseDto patch = new WarehouseDto();
        patch.setWarehouseName("M141 Depo Güncel " + seq);
        patch.setWarehouseType("FIXED");
        Warehouse updated = warehouseService.update(COMPANY, saved.getId(), patch);

        assertThat(updated.getHasInboundStaging()).isTrue();
        assertThat(updated.getInboundEntryType()).isEqualTo(WmsEntryType.BARCODE);
    }
}
