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

    /** bkz. {@link com.serp.service.FiscalYearClosingService} - yalnızca `close()` yanıtında
     * dolu; kapanışta gerçekten bir KAPANIŞ fişi üretildiyse fiş numarası ve Dönem Net Kârı/
     * Zararı tutarı burada döner (üretilmediyse - net sonuç sıfırsa - null kalır). */
    private String closingEntryNumber;

    private java.math.BigDecimal closingNetResult;

    /** bkz. PROGRESS madde 127 FAZ 10 - e-Defter modülünün mali yıl seçici + durum rozeti için. */
    private Integer year;
    private Boolean edefterEnabled;
    private String uploadPreference;
    private LocalDate edefterStartDate;
}
