package com.serp.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. test.md FP-01 FAZ 2 - bir parametrenin kapsam/tarih bazlı override kaydı. */
@Getter
@Setter
@NoArgsConstructor
public class ParameterOverrideDto {
    private Long id;
    private String paramKey;
    private String scopeType;
    private Long scopeId;
    private String paramValue;
    private LocalDate validFrom;
    private LocalDate validTo;
    private String note;
    private Long createdBy;
    private LocalDateTime createdAt;
    private Long version;
    /** valid_to == null. */
    private boolean open;
}
