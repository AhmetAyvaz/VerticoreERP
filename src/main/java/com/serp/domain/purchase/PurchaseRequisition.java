package com.serp.domain.purchase;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 157 - Satınalma Talebi (İç Talep). Talep giren personel (üretim/depo)
 * tedarikçi/maliyet bilmez → ENTITY MALİ VERİ TAŞIMAZ (fiyat/tutar/para birimi/cari YOK).
 */
@Entity
@Table(name = "purchase_requisitions")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseRequisition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. [[version-field-merge-trap]] - null kalır. */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "requisition_no", nullable = false, length = 50)
    private String requisitionNo;

    @Column(name = "request_date", nullable = false)
    private LocalDate requestDate;

    /** Talep eden kullanıcı (giriş yapan - otomatik). */
    @Column(name = "requester_user_id")
    private Long requesterUserId;

    /** Talep eden birim / departman (HR departman listesi). */
    @Column(name = "requester_dept", length = 120)
    private String requesterDept;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "needed_by_date")
    private LocalDate neededByDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PurchaseRequisitionStatus status = PurchaseRequisitionStatus.DRAFT;

    /** NORMAL | ACIL | KRITIK */
    @Column(nullable = false, length = 10)
    private String priority = "NORMAL";

    @Column(length = 500)
    private String notes;

    @Column(name = "reject_reason", columnDefinition = "text")
    private String rejectReason;

    @Column(name = "converted_order_id")
    private Long convertedOrderId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "requisition", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PurchaseRequisitionItem> items = new ArrayList<>();

    /** Kalem ekleme - çift yönlü ilişkiyi kurar. */
    public void addItem(PurchaseRequisitionItem item) {
        item.setRequisition(this);
        this.items.add(item);
    }
}
