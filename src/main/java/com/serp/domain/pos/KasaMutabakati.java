package com.serp.domain.pos;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS.md madde 69 (Rapor 3 - Görünüm B: "Fiziksel Sayılan Nakit" satır bazlı
 * Kaydet/Taslak, Kasa Fazlası/Açığı = Fiziksel - Sistem). Tablo adı GÖREV metninde birebir bu
 * şekilde ("kasa_mutabakatlari") istendiği için Türkçe tutuldu (istisnai - kodun geri kalanı
 * İngilizce tablo adları kullanır).
 */
@Entity
@Table(name = "kasa_mutabakatlari")
@Getter
@Setter
@NoArgsConstructor
public class KasaMutabakati {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "pos_terminal_id", nullable = false)
    private Long posTerminalId;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "system_cash_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal systemCashAmount;

    @Column(name = "counted_cash_amount", precision = 18, scale = 2)
    private BigDecimal countedCashAmount;

    @Column(name = "difference_amount", precision = 18, scale = 2)
    private BigDecimal differenceAmount;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private KasaMutabakatiStatus status = KasaMutabakatiStatus.DRAFT;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "confirmed_by")
    private Long confirmedBy;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;
}
