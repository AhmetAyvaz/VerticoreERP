package com.serp.domain.hr;

import jakarta.persistence.*;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-OZLUK-021]) - yıl-bazlı bordro parametreleri. Asgari
 * ücret, SGK tavanı, GV dilimleri yıl içinde (hatta yıl ortasında) değişir; geriye dönük
 * bordro düzeltmesi doğru versiyonla yapılabilsin diye {@code valid_from} bazlı saklanır.
 */
@Entity
@Table(name = "payroll_parameter_versions")
@Getter
@Setter
@NoArgsConstructor
public class PayrollParameterVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "param_key", nullable = false, length = 60)
    private String paramKey;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "param_value", nullable = false, length = 300)
    private String paramValue;

    @Column(length = 200)
    private String note;
}
