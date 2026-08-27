package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalTransferDto {
    private Long id;
    private String transferNumber;
    private LocalDate transferDate;
    private Long sourceAccountId;
    private Long targetAccountId;
    /** Salt-okunur (yalnizca yanitta doldurulur). */
    private String sourceAccountName;
    private String targetAccountName;
    private BigDecimal amount;
    private String description;
    private String status;
}
