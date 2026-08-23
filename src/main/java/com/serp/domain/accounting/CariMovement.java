package com.serp.domain.accounting;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 10 - "Manuel Yevmiye Fişlerinin Cari Bakiyeye Etkisi (Audit Trail)". Manuel bir
 * Yevmiye Fişi'nde bir Cari Kart (120/320 alt hesabı) seçilip fiş POSTED olduğunda, ilgili
 * carinin bakiyesi DOĞRUDAN EZİLMEZ - bu tabloya bir hareket satırı yazılır ve bakiye bu
 * (yalnızca manuel fiş kaynaklı) hareketlerin kümülatif etkisiyle güncellenir (bkz.
 * {@link com.serp.service.CariMovementService}).
 *
 * <p><b>Bilinçli kapsam sınırı:</b> bu görev metninin literal isteği YALNIZCA manuel Yevmiye
 * Fişi senaryosunu kapsar - Fatura onayı/İade/Tahsilat-Ödeme/Çek-Senet gibi DİĞER cari bakiye
 * kaynakları bu tabloyu KULLANMAZ (mevcut, zaten çalışan doğrudan `balance +=` mekanizmaları
 * DEĞİŞTİRİLMEDİ - kapsamı sistem-geneli bir "ledger'a geçiş"e genişletmek bu görevin çok
 * ötesinde, ayrı bir mimari proje gerektirir). `source_type` yine de jenerik tutuldu (yalnızca
 * 'JOURNAL_ENTRY' değeriyle kullanılıyor bugün) - ileride diğer kaynaklar da bu tabloya
 * yazmaya başlarsa şema değişikliği gerekmez.
 */
@Entity
@Table(name = "cari_movements")
@Getter
@Setter
@NoArgsConstructor
public class CariMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id")
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 10)
    private PartyType partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "source_type", nullable = false, length = 30)
    private String sourceType;

    @Column(name = "source_id")
    private Long sourceId;

    @Column(name = "movement_date", nullable = false)
    private LocalDate movementDate;

    @Column(precision = 18, scale = 2, nullable = false)
    private BigDecimal debit = BigDecimal.ZERO;

    @Column(precision = 18, scale = 2, nullable = false)
    private BigDecimal credit = BigDecimal.ZERO;

    private String description;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
