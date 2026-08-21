package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. GÖREV bölüm 3 (Stok Modülü - Kategori İlişki Listesi / Sınırsız
 * Hiyerarşi). `products.category_code` (serbest metin, hiyerarşisiz - bkz.
 * V19) yerini alır. İsim senkronizasyon darboğazını önlemek için
 * {@link #path} ID TABANLI tutulur (örn. "/1/14/53/") - bir kategorinin
 * ADI değiştiğinde hiçbir başka satır güncellenmez; yalnızca gerçek bir
 * REPARENT (ebeveyn değişimi, bkz. CategoryService.reparent) işleminde,
 * yalnızca o alt ağacın path'leri güncellenir.
 */
@Entity
@Table(name = "categories")
@Getter
@Setter
@NoArgsConstructor
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 150)
    private String name;

    /** bkz. GÖREV bölüm 1 (madde 45) - Numaratör Önek dinamik tokeni {CATEGORY_CODE} bu alani cozer. Opsiyonel, kisa (orn. "GID"). */
    @Column(length = 20)
    private String code;

    /** NULL = en ust seviye kok kategori. */
    @Column(name = "parent_id")
    private Long parentId;

    /** ID tabanli tam yol, orn. "/1/14/53/" - bkz. sinif yorumu. */
    @Column(length = 500)
    private String path;

    /** Aktif/Pasif (bkz. GÖREV bölüm 3.C.2 - pasife alma silsilesi). */
    @Column(nullable = false)
    private Boolean status = true;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
