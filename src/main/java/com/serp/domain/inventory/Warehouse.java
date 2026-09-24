package com.serp.domain.inventory;

import com.serp.domain.wms.WmsEntryType;
import com.serp.domain.wms.WmsTriggerType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "warehouses")
@Getter
@Setter
@NoArgsConstructor
public class Warehouse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "warehouse_name", nullable = false)
    private String warehouseName;

    @Enumerated(EnumType.STRING)
    @Column(name = "warehouse_type", length = 20)
    private WarehouseType warehouseType = WarehouseType.FIXED;

    @Column(name = "warehouse_code", length = 50)
    private String warehouseCode;

    @Column(name = "address")
    private String address;

    // bkz. UI/UX yeniden tasarım paketi madde 14 - Cari/Tedarikçi'deki AYNI yapılandırılmış
    // adres alanları (bkz. PartyAddress.java), ama bir depoda TEK adres olduğundan çoklu-adres
    // listesi DEĞİL, doğrudan bu entity'nin kendi alanları. Eski `address` (serbest metin)
    // kolonu geriye dönük uyumluluk için KORUNUR, artık okuma tarafında kullanılmaz.
    @Column(name = "address_country", length = 60)
    private String addressCountry;

    @Column(name = "address_city", length = 60)
    private String addressCity;

    @Column(name = "address_district", length = 60)
    private String addressDistrict;

    @Column(name = "address_neighborhood", length = 100)
    private String addressNeighborhood;

    @Column(name = "address_full", columnDefinition = "TEXT")
    private String addressFull;

    @Column(name = "address_postal_code", length = 10)
    private String addressPostalCode;

    @Column(name = "responsible_name")
    private String responsibleName;

    @Column(name = "responsible_phone", length = 50)
    private String responsiblePhone;

    @Column(name = "responsible_email")
    private String responsibleEmail;

    @Column(name = "is_default")
    private Boolean isDefault = false;

    // bkz. test.md FP-01 - depo-bazlı eksi stok politikası (INV_ALLOW_NEGATIVE_STOCK) artık
    // parameter_value (WAREHOUSE scope). Eski allow_negative_stock kolonu V141 ile taşındı, V144 ile düştü.

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    // ─────────────────────────── WMS Operasyon Kuralları (bkz. PROGRESS madde 141) ───────────────────────────
    // KRİTİK: bu 6 alan tamamen EKtir (NOT NULL + DEFAULT'lu ALTER TABLE, bkz. V128) - mevcut
    // hiçbir alan/davranış DEĞİŞMEDİ. Yalnızca WMS modülünün Mal Kabul/Sevkiyat akışlarının bu
    // depoda nasıl çalışacağını (lokasyon takibi zorunlu mu, staging var mı, tetikleyici/giriş
    // türü ne) parametrize eder; hiçbiri set edilmezse depo eskisi gibi (WMS'siz) davranır.

    @Column(name = "is_location_required", nullable = false)
    private Boolean isLocationRequired = false;

    @Column(name = "has_inbound_staging", nullable = false)
    private Boolean hasInboundStaging = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "inbound_trigger_type", nullable = false, length = 10)
    private WmsTriggerType inboundTriggerType = WmsTriggerType.FIRST_DOCUMENT;

    @Enumerated(EnumType.STRING)
    @Column(name = "inbound_entry_type", nullable = false, length = 10)
    private WmsEntryType inboundEntryType = WmsEntryType.MANUAL;

    @Column(name = "has_outbound_staging", nullable = false)
    private Boolean hasOutboundStaging = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "outbound_trigger_type", nullable = false, length = 10)
    private WmsTriggerType outboundTriggerType = WmsTriggerType.FIRST_DOCUMENT;
}
