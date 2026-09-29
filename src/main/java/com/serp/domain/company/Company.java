package com.serp.domain.company;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "companies")
@Getter
@Setter
@NoArgsConstructor
public class Company {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "tax_number")
    private String taxNumber;

    @Column(name = "default_currency")
    private String defaultCurrency = "TRY";

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** Yaşam döngüsü (V275): TRIAL / ACTIVE / SUSPENDED / CLOSED. Askıda veya kapalı şirkete giriş yapılamaz. */
    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "trial_ends_at")
    private java.time.LocalDate trialEndsAt;

    @Column(name = "plan_code", length = 40)
    private String planCode;

    /** Lisanslı en fazla aktif kullanıcı sayısı; null = sınırsız. */
    @Column(name = "max_users")
    private Integer maxUsers;

    @Column(name = "suspended_reason")
    private String suspendedReason;

    /** Yeni şirket kurulurken klonlama kaynağı olarak seçilebilir mi (bkz. TemplateCompanyProperties, Şablon Şirket). */
    @Column(name = "is_template", nullable = false)
    private Boolean isTemplate = false;

    /** bkz. ISLETME_KURULUM_BULGULARI.md madde 10 - "yalnızca platform" hesaplarının (superadmin
     * vb.) bağlı olduğu, gerçek bir işletmeyi TEMSİL ETMEYEN tek şirket kaydı (V300). Hiçbir
     * kurulum/klonlama akışına (şablon seçimi, Excel, raporlama) dahil edilmez; yalnızca FK
     * zorunluluğunu (company_id NOT NULL) karşılar. En fazla bir kayıtta true olabilir. */
    @Column(name = "is_platform_home", nullable = false)
    private Boolean isPlatformHome = false;

    /** bkz. TemplateCompanyProperties, V302 - yeni şirket kurulumunun (roller, hesap planı,
     * master data, numaratör, belge şablonları, yevmiye kuralları) kopyalandığı, kullanıcıya HİÇ
     * GÖRÜNMEYEN tek sistem kaydı. Gerçek bir işletme DEĞİLDİR - hiçbir listede gösterilmez,
     * "şablon" olarak işaretlenemez, kalıcı silinemez. En fazla bir kayıtta true olabilir. */
    @Column(name = "is_system_reference", nullable = false)
    private Boolean isSystemReference = false;

    /** Giriş/işlem yapılabilir mi: ACTIVE, veya süresi dolmamış TRIAL. Bitiş tarihi olmayan TRIAL güvenlik amacıyla
     * SÜRESİ DOLMUŞ sayılır (bkz. denetim bulgusu: eskiden null = sınırsız deneme demekti). */
    public boolean usable() {
        if ("ACTIVE".equals(status)) {
            return true;
        }
        return "TRIAL".equals(status) && trialEndsAt != null && !trialEndsAt.isBefore(java.time.LocalDate.now());
    }

    /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
     * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
     * "Gönderen Firma Bilgileri" bloğu için (V42). Bu alanları düzenleyen bir Kurulum ekranı
     * bu görevin kapsamı dışıdır - V42 mevcut şirket kaydını örnek/demo değerlerle seed eder. */
    private String address;
    private String phone;
    private String fax;
    private String email;
    private String website;

    @Column(name = "tax_office")
    private String taxOffice;

    @Column(name = "mersis_no")
    private String mersisNo;

    @Column(name = "trade_registry_no")
    private String tradeRegistryNo;

    /** bkz. PROGRESS madde 153 (Faz 2 — Uyumsoft e-Dönüşüm) — GİB UBL-TR PostalAddress ZORUNLU
     * alanları (CityName / CitySubdivisionName) ve PaymentMeans/PayeeFinancialAccount IBAN'ı için.
     * {@link #address} serbest metin kaldığından il/ilçe/posta kodu ayrı tutulur. */
    @Column(name = "iban", length = 34)
    private String iban;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "district", length = 100)
    private String district;

    @Column(name = "postal_code", length = 10)
    private String postalCode;

    /** bkz. PROGRESS madde 153 — e-Belge resmi görsel / PDF markası için firma logosu (tam bir
     * {@code data:image/...;base64,...} URI). Boşsa VertiCore ürün logosu fallback kullanılır
     * ({@link com.serp.service.edocument.OfficialHtmlBranding}). Yükleme ekranı ayrı bir görevdir. */
    @Column(name = "logo_data_uri", columnDefinition = "TEXT")
    private String logoDataUri;

    /** bkz. madde 159 (V165) — GİB UBL-TR AccountingSupplierParty/PostalAddress/Country.
     * Öncesinde sendToGib içinde HARDCODED "Türkiye" idi; artık şirket profili ekranından
     * düzenlenebilir gerçek bir alan (çoklu şirket - yabancı sermayeli/şubeli senaryolar için). */
    @Column(name = "country", length = 100)
    private String country = "Türkiye";
    // e-Defter (XBRL-GL) mükellef ve mali müşavir bilgileri (GİB entityInformation zorunlu alanları)
    @Column(name = "building_number", length = 20)
    private String buildingNumber;

    @Column(name = "nace_code", length = 20)
    private String naceCode;

    /** bkz. ISLETME_KURULUM_BULGULARI.md - ŞAHIS/LIMITED/ANONIM/KOLEKTIF/KOMANDIT. Kurumlar Vergisi
     * (sabit oran) yalnızca sermaye şirketleri için geçerlidir; ŞAHIS firması Gelir Vergisi'ne
     * (artan oranlı) tabidir - bkz. {@link com.serp.service.FiscalYearClosingService}. */
    @Column(name = "legal_type", length = 20)
    private String legalType = "LIMITED";

    /** e-Tebligat zorunlu şirketler için KEP (Kayıtlı Elektronik Posta) adresi. */
    @Column(name = "kep_address", length = 150)
    private String kepAddress;

    /** Mali Mühür/e-İmza (GİB e-Fatura başvurusu ön koşulu) bu şirket için TEMİN EDİLDİ mi -
     * yalnızca bilgi amaçlı, sistem tarafından doğrulanmaz. */
    @Column(name = "has_mali_muhur")
    private Boolean hasMaliMuhur = false;

    @Column(name = "accountant_name", length = 200)
    private String accountantName;

    @Column(name = "accountant_engagement", length = 300)
    private String accountantEngagement;

    @Column(name = "accountant_phone", length = 30)
    private String accountantPhone;

    @Column(name = "accountant_email", length = 150)
    private String accountantEmail;

    @Column(name = "accountant_building_no", length = 20)
    private String accountantBuildingNo;

    @Column(name = "accountant_street", length = 200)
    private String accountantStreet;

    @Column(name = "accountant_city", length = 100)
    private String accountantCity;

    @Column(name = "accountant_zip", length = 10)
    private String accountantZip;

    @Column(name = "accountant_country", length = 100)
    private String accountantCountry;
}
