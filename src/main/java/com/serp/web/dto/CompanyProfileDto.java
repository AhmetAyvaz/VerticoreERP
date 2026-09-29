package com.serp.web.dto;

import lombok.Getter;
import lombok.Setter;

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
 * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
 * "Gönderen Firma Bilgileri" bloğu için salt-okunur şirket profili (V42). */
@Getter
@Setter
public class CompanyProfileDto {
    private Long id;
    private String name;
    private String taxNumber;
    private String taxOffice;
    private String address;
    private String phone;
    private String fax;
    private String email;
    private String website;
    private String mersisNo;
    private String tradeRegistryNo;
    /** bkz. PROGRESS madde 153 — e-Belge / fatura PDF markası için firma logosu (tam data URI);
     * boşsa frontend VertiCore ürün logosunu kullanır. */
    private String logoDataUri;
    /** bkz. madde 159 (V165) — daha önce DTO'da hiç yoktu, entity'de vardı ama hiç dönülmüyordu. */
    private String iban;
    private String city;
    private String district;
    private String postalCode;
    private String defaultCurrency;
    /** bkz. madde 159 (V165) — GİB UBL-TR Country; öncesinde sendToGib'te hardcoded "Türkiye" idi. */
    private String country;
    private String buildingNumber;
    private String naceCode;
    /** bkz. Company.legalType javadoc'u - ŞAHIS/LIMITED/ANONIM/KOLEKTIF/KOMANDIT. */
    private String legalType;
    private String kepAddress;
    private Boolean hasMaliMuhur;
    private String accountantName;
    private String accountantEngagement;
    private String accountantPhone;
    private String accountantEmail;
    private String accountantBuildingNo;
    private String accountantStreet;
    private String accountantCity;
    private String accountantZip;
    private String accountantCountry;

    // bkz. madde 160 devam (kullanıcı direktifi) — "Şirketler" tablosunda "anlık görülmesi
    // gereken bilgiler" - PlatformAdminController#listCompanies TARAFINDAN doldurulur, salt-okunur
    // (PUT /api/company/profile isteğinde bu alanlar YOK SAYILIR - yalnızca kimlik/iletişim
    // alanları düzenlenebilir).
    private java.time.LocalDateTime createdAt;
    private Integer userCount;
    /** Yaşam döngüsü / paket (V275): yalnızca platform yöneticisi değiştirebilir (PUT /api/platform/companies/{id}/lifecycle). */
    private String status;
    private java.time.LocalDate trialEndsAt;
    private String planCode;
    private Integer maxUsers;
    private String suspendedReason;
    /** Aktif üyelik sayısı (lisans kullanımı: activeMembers / maxUsers). */
    private Integer activeMembers;
    /** integration_configs.last_health_status (E_TRANSFORMATION kategorisindeki aktif
     * yapılandırma) - null ise hiç yapılandırılmamış demektir. */
    private String eDonusumStatus;
    /** Şifresini henüz belirlememiş (INVITED) ilk kullanıcının adı - null ise bekleyen davet yok. */
    private String pendingInviteUsername;
    /** Bekleyen davetin bağlantısının süresi dolmuş mu (7 gün). */
    private Boolean pendingInviteExpired;
    private Boolean isTemplate;
}
