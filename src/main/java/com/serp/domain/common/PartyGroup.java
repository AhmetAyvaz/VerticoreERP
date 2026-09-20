package com.serp.domain.common;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. GÖREV bölüm 1-2 (Müşteri/Tedarikçi Grup Yönetimi). Eski
 * `master_data_items` (category=CUSTOMER_GROUP/SUPPLIER_GROUP, düz/hiyerarşisiz
 * liste, bkz. PROGRESS.md madde 38) tabanlı grup tanımlarının yerini alır -
 * artık en fazla 2 seviyeli (Ana Grup / Alt Grup) gerçek bir ebeveyn-çocuk
 * ilişkisi taşır. {@link PartyAddress} ile AYNI polimorfik desen: tek tablo,
 * {@link PartyType} ile Müşteri/Tedarikçi'ye ayrı ayrı bağlanır (iki ayrı
 * tablo yerine - iş kuralları [2-seviye kısıtı, yetim-önleyici silme guard'ı]
 * ikisinde de BİREBİR aynı olduğundan kod tekrarını önler).
 */
@Entity
@Table(name = "party_groups")
@Getter
@Setter
@NoArgsConstructor
public class PartyGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 20)
    private PartyType partyType;

    /** Kullanıcının gördüğü kimlik (MG-0001/TG-0001, Numaratör Yönetimi'nden). Otomatik üretilir, değişmez. */
    @Column(name = "group_no", nullable = false, length = 50, updatable = false)
    private String groupNo;

    @Column(nullable = false, length = 150)
    private String name;

    /** NULL = Ana Grup. Doluysa Alt Grup, deger bir Ana Grubun id'sidir (bkz. PartyGroupService - en fazla 2 seviye kurali). */
    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
