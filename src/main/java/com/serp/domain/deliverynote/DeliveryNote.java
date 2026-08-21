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

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DeliveryNoteStatus status = DeliveryNoteStatus.OPEN;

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
