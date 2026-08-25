package com.serp.web.dto.hr;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.B (İzin Talepleri Listesi). */
@Getter
@Setter
public class LeaveRequestDto {
    private Long id;
    private Long employeeId;
    /** Salt-okunur (yalnızca yanıtta) - N+1 önleyici, liste ekranında personel adı çözümü. */
    private String employeeName;
    private String leaveType;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal totalDays;
    private BigDecimal netDays;
    private String status;
    private String reason;
}
