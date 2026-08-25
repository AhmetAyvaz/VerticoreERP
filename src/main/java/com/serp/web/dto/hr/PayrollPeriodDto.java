package com.serp.web.dto.hr;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C (Aylık Bordro & Maaş
 * Tahakkuk Listesi). */
@Getter
@Setter
public class PayrollPeriodDto {
    private Long id;
    private Integer periodYear;
    private Integer periodMonth;
    private String status;
    private Long postedJournalEntryId;
    private LocalDateTime postedAt;
    /** Salt-okunur - liste ekranı satırının kendisi genellikle satırları da birlikte ister
     * (bordro tek dönem odaklı bir ekrandır - bkz. PayrollPage.tsx). */
    private List<PayrollLineDto> lines;
}
