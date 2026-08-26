package com.serp.domain.parameter;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "system_parameters")
@Getter
@Setter
@NoArgsConstructor
public class SystemParameter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "param_key", nullable = false, length = 100)
    private String paramKey;

    @Column(name = "param_value", nullable = false, columnDefinition = "TEXT")
    private String paramValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_type", nullable = false, length = 20)
    private ParameterDataType dataType;

    @Column(nullable = false, length = 50)
    private String module;

    @Column(columnDefinition = "TEXT")
    private String description;

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 2/3 (V55 migration) - kart başlığı,
     * `description`den AYRI (description artık salt açıklama metni). NULL ise frontend paramKey'i
     * prettify ederek varsayılan bir başlık türetir. */
    @Column(name = "display_title", length = 200)
    private String displayTitle;

    /** bkz. V55 migration - ENUM tipli parametrelerin geçerli değerleri (virgülle ayrılmış) -
     * eskiden `description`nin sonuna gömülü metin olarak tutulup frontend'de regex ile PARSE
     * ediliyordu; artık kendi alanı var. */
    @Column(name = "enum_options", length = 500)
    private String enumOptions;

    /** bkz. V55 migration - sayısal (INTEGER/DECIMAL) parametreler için birim rozeti (%, Gün, TL). */
    @Column(name = "unit_label", length = 20)
    private String unitLabel;

    /** false: placeholder, is mantigina henuz baglanmadi. */
    @Column(name = "is_active_logic")
    private Boolean isActiveLogic = true;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
