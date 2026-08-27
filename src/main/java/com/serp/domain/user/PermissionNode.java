package com.serp.domain.user;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.B - "Ağaç Yapılı İzin Matrisi": Modül -&gt; Sayfa -&gt; Sekme/Bölüm -&gt;
 * Buton/Aksiyon 4 seviyeli hiyerarşi, {@link #parentId} ile kendine-referanslı ağaç.
 * {@code Permission} yerine {@code PermissionNode} adlandırıldı - Spring Security'nin kendi
 * {@code java.security.Permission}/{@code GrantedAuthority} kavramlarıyla İSİM ÇAKIŞMASINI
 * önlemek için bilinçli bir isimlendirme tercihi.
 */
@Entity
@Table(name = "permissions")
@Getter
@Setter
@NoArgsConstructor
public class PermissionNode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "parent_id")
    private Long parentId;

    /** MODULE | PAGE | TAB | BUTTON */
    @Column(nullable = false, length = 10)
    private String level;

    /** bkz. sınıf yorumu - `key` Postgres'te ayrılmış bir sözcük DEĞİLDİR ama karışıklığı
     * önlemek için sütun adı çift tırnaklı belirtildi. */
    @Column(name = "\"key\"", nullable = false, unique = true, length = 100)
    private String key;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(length = 50)
    private String module;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;
}
