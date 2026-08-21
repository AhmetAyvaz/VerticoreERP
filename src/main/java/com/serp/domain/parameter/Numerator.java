package com.serp.domain.parameter;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. GÖREV bölüm 1 (madde 45) - Numaratör Yönetimi (`/settings/numerators`).
 * Her (company_id, object_type) çifti için TEK satır - kod şablonunu VE
 * atomik sayacı BİRLİKTE tutar (bkz. {@link com.serp.repository.NumeratorRepository#incrementAndGet}
 * - tek bir native `UPDATE ... RETURNING` ile hem yıl-başı-sıfırlama hem
 * artırma AYNI ANDA, race condition'a açık ARA ADIM olmadan yapılır).
 */
@Entity
@Table(name = "numerators")
@Getter
@Setter
@NoArgsConstructor
public class Numerator {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "object_type", nullable = false, length = 40)
    private NumeratorObjectType objectType;

    /** İnsan-okur etiket (Kurulum listesinde gösterim icin), orn. "Stok Karti Kodu". */
    @Column(nullable = false, length = 150)
    private String label;

    /** Sabit metin VE/VEYA dinamik token icerebilir: {CATEGORY_CODE}, {YYYY}, {YY} (bkz. NumeratorService.resolvePrefix). */
    @Column(nullable = false, length = 100)
    private String prefix = "";

    /** "-", "_", "/" ya da bos (Yok). */
    @Column(length = 5)
    private String separator = "";

    @Column(nullable = false)
    private Integer padding = 6;

    /** Atomik sayac - dogrudan degistirilmez, yalnizca NumeratorRepository.incrementAndGet ile artar. */
    @Column(name = "current_counter", nullable = false)
    private Long currentCounter = 0L;

    @Column(name = "yearly_reset", nullable = false)
    private Boolean yearlyReset = false;

    /** yearly_reset icin - sayacin EN SON hangi yil sifirlandigini/kullanildigini tutar. */
    @Column(name = "last_reset_year")
    private Integer lastResetYear;

    /** bkz. GÖREV bölüm 1.A.7 - EAN-13 Modulo-10 check digit otomatik hesaplanir; prefix+padding TOPLAM tam 12 hane olmak ZORUNDADIR (13. hane check digit). */
    @Column(name = "is_ean13", nullable = false)
    private Boolean isEan13 = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
