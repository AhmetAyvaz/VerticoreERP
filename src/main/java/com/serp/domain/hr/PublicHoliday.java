package com.serp.domain.hr;

import jakarta.persistence.*;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.B - "Hafta Sonu / Tatil
 * Düşümü": izin gün hesaplamasında Cumartesi/Pazar İLE bu tabloda tanımlı resmi tatiller
 * toplam gün sayısından düşülür (bkz. {@link com.serp.service.LeaveCalendarService}). */
@Entity
@Table(name = "public_holidays")
@Getter
@Setter
@NoArgsConstructor
public class PublicHoliday {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "holiday_date", nullable = false)
    private LocalDate holidayDate;

    @Column(nullable = false, length = 150)
    private String name;
}
