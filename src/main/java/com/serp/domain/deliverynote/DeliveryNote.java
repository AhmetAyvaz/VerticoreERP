package com.serp.domain.deliverynote;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "delivery_notes")
@Getter
@Setter
@NoArgsConstructor
public class DeliveryNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. PROGRESS madde 130 (test.md BUG-C-002/BUG-C-003) - optimistic locking:
     * es zamanli ikinci UPDATE ObjectOptimisticLockingFailureException -> 409 OPTIMISTIC_LOCK. */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Direction direction;

    @Column(name = "delivery_note_number", nullable = false, length = 50)
    private String deliveryNoteNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 10)
    private PartyType partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "delivery_date", nullable = false)
    private LocalDate deliveryDate;

    /** bkz. PROGRESS.md madde 34 (V15) - carinin party_addresses'teki SHIPPING/BOTH adreslerinden secilir. */
    @Column(name = "shipping_address_id")
    private Long shippingAddressId;

    /** bkz. PROGRESS.md madde 39 (V18) - field_definitions: sales/purchases.delivery_notes.form /
     * actual_ship_date, vehicle_plate, carrier_tax_number (e-Irsaliye icin Faz 1 altyapisi). */
    @Column(name = "actual_ship_date")
    private LocalDateTime actualShipDate;

    @Column(name = "vehicle_plate", length = 20)
    private String vehiclePlate;

    @Column(name = "carrier_tax_number", length = 11)
    private String carrierTaxNumber;

    /** bkz. GÖREV bölüm 3 (madde 48) - Şoför Adı/Soyadı. */
    @Column(name = "driver_name", length = 150)
    private String driverName;

    /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
     * Architecture" master prompt bölüm 6.C - "Şoför Seç" oto-doldurmasının ürettiği Taşıyıcı
     * Firma İsmi (vehiclePlate/carrierTaxNumber/driverName zaten VARDI). */
    @Column(name = "carrier_title", length = 150)
    private String carrierTitle;

    /** bkz. aynı bölüm - HANGİ şoförün seçildiğini hatırlar (raporlama için); yasal/e-İrsaliye
     * kaydı HER ZAMAN yukarıdaki snapshot alanlarındandır - şoför kartı sonradan değişse bu
     * irsaliye ETKİLENMEZ (unitPrice/unitMultiplier satır-snapshot ilkesiyle AYNI). */
    @Column(name = "driver_id")
    private Long driverId;

    /** bkz. PROGRESS madde 135 ([TC-SEVK-001]) - e-İrsaliye eksik alanları. */
    @Column(name = "driver2_name", length = 120)
    private String driver2Name;
    @Column(name = "driver2_tckn", length = 11)
    private String driver2Tckn;
    @Column(name = "trailer_plate", length = 20)
    private String trailerPlate;
    @Column(name = "package_count")
    private Integer packageCount;
    @Column(name = "package_type", length = 30)
    private String packageType;
    @Column(name = "transport_mode", length = 20)
    private String transportMode;
    @Column(name = "departure_time")
    private java.time.LocalDateTime departureTime;
    @Column(name = "receiver_name", length = 120)
    private String receiverName;
    @Column(name = "receiver_tckn", length = 11)
    private String receiverTckn;
    /** bkz. PROGRESS madde 135 ([TC-SAT-010]) - konsinye irsaliye. */
    @Column(name = "is_consignment", nullable = false)
    private Boolean isConsignment = false;

    /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
     * e-İrsaliye Visual Template" master prompt bölüm 4.5 - resmi GİB e-İrsaliye şablonunun
     * "ETTN (UUID)" alanı için (V42). `invoices.efatura_uuid` ile AYNI ilke - kayıt anında
     * üretilir, hiç değişmez; bu migration'dan ÖNCEKİ irsaliyelerde NULL kalır (şablonda "-"). */
    @Column(length = 36)
    private String ettn;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DeliveryNoteStatus status = DeliveryNoteStatus.OPEN;

    /** bkz. "e-İRSALİYE KESİN STATE MACHINE VE DURUM BAZLI İŞ AKIŞI REFACTORING" master prompt
     * bölüm 1/2 - TEK ve MERKEZİ state machine alanı (bkz. {@link DeliveryNoteState}); eskiden
     * bu {@code approvalStatus}(DRAFT/PENDING_APPROVAL/APPROVED) + {@code edespatchStatus}
     * (NONE/SUBMITTING/PENDING/ACCEPTED/PARTIALLY_ACCEPTED/REJECTED/ERROR) olmak üzere İKİ AYRI,
     * ortogonal alanla temsil ediliyordu - GÖREV'in "sadece ve sadece 7 statü" talimatıyla TEK
     * alana birleştirildi (bkz. V36 migration - eski ikili kombinasyonlar bu 7 duruma map
     * edilerek taşındı, veri KAYBEDİLMEDİ). Mevcut {@link #status}'tan (OPEN/INVOICED/CANCELLED,
     * "faturalaştırıldı mı/iptal mi" ekseni) KASITLI OLARAK AYRI, ORTOGONAL bir alan olmaya
     * devam eder - `status` bu state machine'in KAPSAMI DIŞINDADIR (bkz. DeliveryNoteListPage.tsx
     * `classifyDespatch()` - status CANCELLED/INVOICED ise state machine hiç değerlendirilmez).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "state", length = 40, nullable = false)
    private DeliveryNoteState state = DeliveryNoteState.TASLAK;

    /** bkz. sınıf yorumu - ONAY_BEKLIYOR'dan TASLAK'a "Reddet" geçişinin gerekçesi. */
    @Column(name = "approval_rejection_reason", columnDefinition = "TEXT")
    private String approvalRejectionReason;

    /** bkz. kullanicinin "GİB'e Gönder... gerçek UBL-TR XML... entegratöre POST" talimati (V65) -
     * V36'da dusurulen gib_error_message'in GERI DONUSU: artik HATA_ALINDI durumunun gercek bir
     * ureticisi var (basarisiz entegrator cagrisi), bkz. DeliveryNoteState.java. */
    @Column(name = "gib_error_message", columnDefinition = "TEXT")
    private String gibErrorMessage;

    /** bkz. ayni talimat (V65) - Invoice.efaturaSentAt ile AYNI ilke: son gonderim denemesinin
     * zamani (basarili/basarisiz fark etmeksizin); GONDERIME_HAZIR durumunun "henuz hic
     * gonderilmedi" ile "gonderildi, sonuc bekleniyor" alt-anlamlarini ayirt etmek icin de
     * kullanilir (bkz. DeliveryNoteService#sendToGib). */
    @Column(name = "integrator_sent_at")
    private LocalDateTime integratorSentAt;

    /** bkz. GÖREV bölüm 3 "REDDEDILDI (Yeni İrsaliye Oluştur)" - reddedilen belge
     * DEĞİŞTİRİLMEDEN kopyalanıp yeni bir TASLAK irsaliye oluşturulduğunda, kopyanın orijinaline
     * geri işaret eden soy (lineage) alanı; kendine referanslı, nullable (yalnızca kopya
     * irsaliyelerde dolu). */
    @Column(name = "original_delivery_note_id")
    private Long originalDeliveryNoteId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DocumentSource source = DocumentSource.STANDARD;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    @OneToMany(mappedBy = "deliveryNote", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DeliveryNoteItem> items = new ArrayList<>();
}
