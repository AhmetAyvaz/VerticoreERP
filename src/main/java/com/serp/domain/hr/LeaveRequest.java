package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.B (İzin Talepleri Listesi).
 * {@code totalDays} - başlangıç/bitiş arasındaki HAM takvim günü sayısı; {@code netDays} -
 * hafta sonu + resmi tatil düşümünden SONRAKİ net gün sayısı (bkz. {@link
 * com.serp.service.LeaveCalendarService#netWorkingDays}) - hak ediş bakiyesinden VE (varsa)
 * bordro "Eksik Gün Kesintisi"nden bu {@code netDays} düşülür/hesaplanır, {@code totalDays}
 * DEĞİL.
 */
@Entity
@Table(name = "leave_requests")
@Getter
@Setter
@NoArgsConstructor
public class LeaveRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    /** bkz. Employee.employmentType ile AYNI dönüşüm ("İNSAN KAYNAKLARI KURULUM MODÜLÜ VE
     * DİNAMİK PARAMETRE ENTEGRASYONU" master prompt) - eskiden {@code LeaveType} Java enum'uydu
     * (YILLIK/MAZERET/HASTALIK_RAPORU/UCRETSIZ SABİT), artık `master_data_items` (kategori:
     * HR_LEAVE_TYPE, bkz. V49) tarafından beslenir. Kod DEĞERLERİ BİLİNÇLİ olarak eski enum
     * adlarının AYNISI - {@link com.serp.service.PayrollService#generatePeriod}deki "Eksik Gün
     * Kesintisi" mantığı (UCRETSIZ/HASTALIK_RAPORU kodlarını ARAR) veri taşıma OLMADAN çalışmaya
     * devam eder; yeni, admin-eklenen izin türleri bu iki koddan FARKLI olduğu sürece (mevcut
     * davranışla TUTARLI) eksik gün kesintisi tetiklemez. */
    @Column(name = "leave_type", nullable = false, length = 20)
    private String leaveType;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "total_days", precision = 6, scale = 2, nullable = false)
    private BigDecimal totalDays;

    @Column(name = "net_days", precision = 6, scale = 2, nullable = false)
    private BigDecimal netDays;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LeaveStatus status = LeaveStatus.BEKLIYOR;

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;
}
