package com.serp.web.dto;

import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. test.md FP-01 FAZ 2 - yeni kapsam/tarih override'ı oluşturma isteği. */
@Getter
@Setter
@NoArgsConstructor
public class CreateParameterOverrideRequest {
    private String scopeType;
    private Long scopeId;
    private String value;
    private LocalDate validFrom;
    private LocalDate validTo;
    private String note;
}
