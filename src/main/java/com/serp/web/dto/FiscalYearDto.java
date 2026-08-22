package com.serp.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class FiscalYearDto {
    private Long id;
    private LocalDate startDate;
    private LocalDate endDate;
    /** 'OPEN' | 'CLOSED' | 'LOCKED'. */
    private String status;
    private LocalDateTime createdAt;
}
