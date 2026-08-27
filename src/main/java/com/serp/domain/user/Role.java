package com.serp.domain.user;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.B - dinamik, şirket bazlı rol tanımı. Eski {@link UserRole} enum'unun
 * (hâlâ mevcut RBAC/{@code RoleModulePermission} katmanının kaynağı) YERİNE GEÇMEZ, PARALEL
 * çalışır - bkz. V67 migration sınıf yorumu.
 */
@Entity
@Table(name = "roles")
@Getter
@Setter
@NoArgsConstructor
public class Role {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    /** bkz. V67 seed - {@link UserRole} enum değerlerini yansıtan 7 satır silinemez. */
    @Column(name = "is_system", nullable = false)
    private Boolean isSystem = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
