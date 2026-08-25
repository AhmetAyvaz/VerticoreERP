package com.serp.service;

import com.serp.repository.PublicHolidayRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.B - "Hafta Sonu / Tatil
 * Düşümü": {@code Net İzin Gün Sayısı = Toplam Gün - Hafta Sonları - Resmi Tatiller}.
 */
@Service
public class LeaveCalendarService {

    private final PublicHolidayRepository publicHolidayRepository;

    public LeaveCalendarService(PublicHolidayRepository publicHolidayRepository) {
        this.publicHolidayRepository = publicHolidayRepository;
    }

    /** {@code start}/{@code end} DAHİL (inclusive) - toplam takvim günü sayısı. */
    public BigDecimal totalCalendarDays(LocalDate start, LocalDate end) {
        return BigDecimal.valueOf(java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1);
    }

    /** bkz. sınıf yorumu - Cumartesi/Pazar VE bu aralıktaki resmi tatiller düşülmüş net gün
     * sayısı. */
    public BigDecimal netWorkingDays(Long companyId, LocalDate start, LocalDate end) {
        Set<LocalDate> holidays = publicHolidayRepository.findByCompanyIdAndHolidayDateBetween(companyId, start, end).stream()
                .map(com.serp.domain.hr.PublicHoliday::getHolidayDate)
                .collect(Collectors.toSet());
        long netDays = 0;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            boolean weekend = d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (!weekend && !holidays.contains(d)) {
                netDays++;
            }
        }
        return BigDecimal.valueOf(netDays);
    }
}
