package com.serp.domain.hr;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 237 FAZ 3 ("Genelleştirilmiş Kazanç/Kesinti Kalemi" sistemi) - Yemek/Yol
 * dışında yeni bir yardım/ikramiye/kesinti TİPİ tanımlamak artık kod değişikliği GEREKTİRMEZ:
 * bu tablo bir satırı, {@link com.serp.service.PayrollService#recalculateLine}'ın {@link
 * PayrollLineItem} listesini işlerken izleyeceği kuralı ({@link PayrollItemType} +
 * {@link PayrollTaxTreatment}) tanımlar. {@code exemptDailyCapParamKey} yalnızca
 * {@code EXEMPT_WITH_DAILY_CAP} için anlamlıdır - Yemek/Yol'un {@code HR_MEAL_EXEMPT_DAILY}/
 * {@code HR_TRANSPORT_EXEMPT_DAILY} yıl-bazlı parametreleriyle AYNI mekanizmayı (bkz.
 * {@code ParameterResolver}) yeniden kullanır; motor DEĞİŞMEDEN yeni istisna anahtarları
 * eklenebilir (örn. "HR_YAKACAK_EXEMPT_DAILY").
 *
 * <p>Yemek/Yol allowance'ları (Employee.mealAllowanceDaily/transportAllowanceDaily) BİLİNÇLİ
 * olarak bu sisteme taşınmadı - onlar personel kartına bağlı, HER AY otomatik tekrar eden aylık
 * tutarlardır (Faz 1'de zaten UI'ya açıldı); bu tablo AD-HOC, ay ay değişen kalemler (İkramiye,
 * Erzak, Bayram Yardımı vb.) içindir - {@link PayrollLineItem} bir bordro SATIRINA eklenir,
 * personel kartına değil.
 */
@Entity
@Table(name = "payroll_item_definitions")
@Getter
@Setter
@NoArgsConstructor
public class PayrollItemDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "code", nullable = false, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false, length = 20)
    private PayrollItemType itemType;

    @Enumerated(EnumType.STRING)
    @Column(name = "tax_treatment", nullable = false, length = 30)
    private PayrollTaxTreatment taxTreatment = PayrollTaxTreatment.TAXABLE;

    @Column(name = "exempt_daily_cap_param_key", length = 100)
    private String exemptDailyCapParamKey;

    /** bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" motoru (bkz. {@link
     * com.serp.service.PayrollJournalBuilder}) doluysa bu kalemi kendi hesabına yönlendirir;
     * boşsa kalem bugünkü gibi bordronun genel kovalarına ("gömülü") gitmeye devam eder. */
    @Column(name = "account_code", length = 20)
    private String accountCode;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
