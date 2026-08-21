package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. Numerator entity (GÖREV bölüm 1, madde 45). */
@Getter
@Setter
@NoArgsConstructor
public class NumeratorDto {
    private Long id;
    private String objectType;
    private String label;
    private String prefix;
    private String separator;
    private Integer padding;
    /** Salt-okunur (yalnızca yanıtta gelir) - şu ana kadar üretilmiş son sayaç değeri. */
    private Long currentCounter;
    private Boolean yearlyReset;
    private Boolean isEan13;
}
