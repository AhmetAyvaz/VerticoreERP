package com.serp.web.dto;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A - Kullanıcı Listesi kolonları + Ekleme/Davet formu alanları TEK
 * DTO'da (bu projenin diğer form/liste DTO'larıyla AYNI, "tek form kaynağı" ilkesi).
 * `username` bu projede kullanıcının GİRİŞ adı VE davet/sıfırlama akışlarındaki "Kurumsal
 * E-posta" ile AYNI kabul edilir - ayrı bir `email` sütunu EKLENMEDİ (bilinçli sadeleştirme,
 * bkz. UserService sınıf yorumu).
 */
@Getter
@Setter
@NoArgsConstructor
public class UserDto {
    private Long id;
    private Long companyId;
    private String username;
    private String fullName;
    private String phone;
    private String title;
    private String department;
    private String avatarDataUrl;
    /** Yalnızca oluştururken/manuel şifre belirlerken doldurulur - yanıtlarda HİÇBİR ZAMAN
     * geri döndürülmez. */
    private String password;
    private Boolean mustChangePassword;
    /** Eski, tekil RBAC rolü (bkz. UserRole enum) - geriye dönük uyumluluk için hâlâ
     * zorunludur (mevcut RbacGuardInterceptor bunu okur). */
    private String role;
    /** GÖREV bölüm 9.A "Rol(ler)" - YENİ, dinamik/çoğul rol ataması. */
    private List<Long> roleIds;
    private List<String> roleNames;
    private Boolean isActive;
    /** ACTIVE | INACTIVE | INVITED | LOCKED */
    private String status;
    private Boolean totpEnabled;
    private LocalDateTime lastLoginAt;
    private String lastLoginIp;
    private LocalDateTime createdAt;
    /** GÖREV bölüm 9.A "Özel İzin Overwrite" - {key -&gt; granted} biçiminde, yalnızca
     * override EDİLMİŞ satırlar (override edilmeyenler rolden gelir). */
    private java.util.Map<String, Boolean> permissionOverrides;
    /** bkz. madde 159 (V165) — normal (company_id bazlı) rol matrisinin DIŞINDA, "Şirketler"
     * gibi platform-geneli ekranlara erişim. FE bu alana göre menü/rota görünürlüğü kararı alır. */
    private Boolean isPlatformAdmin;
}
