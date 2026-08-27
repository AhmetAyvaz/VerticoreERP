package com.serp.domain.user;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A - "Özel İzin Overwrite (Granüler İstisnalar)": rolden BAĞIMSIZ,
 * kişiye özel ek izin ({@link #granted} = true) veya kısıtlama ({@link #granted} = false,
 * rolden gelen izni GERİ ALIR - bkz. UserPermissionService#hasPermission çözümleme sırası). */
@Entity
@Table(name = "user_permission_overrides")
@Getter
@Setter
@NoArgsConstructor
public class UserPermissionOverride {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "permission_id", nullable = false)
    private Long permissionId;

    @Column(nullable = false)
    private Boolean granted;
}
