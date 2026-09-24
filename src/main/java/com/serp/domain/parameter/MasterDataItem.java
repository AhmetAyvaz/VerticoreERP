package com.serp.domain.parameter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. serp-spec.md ve PROGRESS.md madde 38 - "Sistem Tanımlamaları" (Master
 * Data) modulu. Musteri/Tedarikci Grubu, Vergi Dairesi, Para Birimi, KDV
 * Orani, Fatura Senaryosu, Fatura Tipi, Odeme Tipi gibi dropdown kaynaklarini
 * tek, jenerik bir tabloda tutar (category ile ayirt edilir) - field_definitions/
 * system_parameters ile ayni parametrik/tek-tablo felsefesi, 8 ayri tablo yerine.
 *
 * Kritik Veri Guvenligi Kurali: bu entity/tablo icin HICBIR fiziksel silme
 * (DELETE) uc noktasi yoktur - yalnizca isActive (Aktif/Pasif) ile yonetilir
 * (bkz. MasterDataController). Pasif satirlar YENI dropdown secimlerinde
 * gizlenir ama tuketen kayitlar (customers.currency vb.) bu tabloya FK ile
 * BAGLI OLMADIGINDAN (gevsek baglanma - field_definitions.dropdown_options
 * = 'MASTER:<CATEGORY>' sentinel'i uzerinden yalnizca dogrulama/kaynak
 * olarak kullanilir) gecmis kayitlar hicbir zaman etkilenmez.
 */
@Entity
@Table(name = "master_data_items")
@Getter
@Setter
@NoArgsConstructor
public class MasterDataItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** CUSTOMER_GROUP, SUPPLIER_GROUP, TAX_OFFICE, CURRENCY, VAT_RATE, INVOICE_PROFILE, INVOICE_TYPE, PAYMENT_TYPE. */
    @Column(nullable = false, length = 30)
    private String category;

    /** Dropdown'un gercek DEGERI (orn. para biriminde ISO kodu 'USD', KDV'de oran '20'). Bos olabilir (orn. Musteri Grubu). */
    @Column(length = 50)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    /** Kategoriye gore anlami degisir: Vergi Dairesi->Il, Para Birimi->Sembol. Digerlerinde kullanilmaz. */
    @Column(name = "extra_text", length = 150)
    private String extraText;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    /** bkz. PROGRESS madde 144/2 - yalnızca CURRENCY kategorisinde anlamlı: TRY için {@code true},
     * pasife alınamaz / silinemez. Diğer kategorilerde her zaman {@code false}. */
    @Column(name = "is_system", nullable = false)
    private Boolean isSystem = false;

    @Column(name = "is_system_currency", nullable = false)
    private Boolean isSystemCurrency = false;

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 0;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
