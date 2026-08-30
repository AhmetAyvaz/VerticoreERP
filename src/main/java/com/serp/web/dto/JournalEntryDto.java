package com.serp.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class JournalEntryDto {
    private Long id;
    private String entryNumber;
    private LocalDate entryDate;
    private String entryType;
    /** bkz. PROGRESS madde 114 bölüm 5 - VUK 225 Fiş Tipi:
     * 'ACILIS' | 'TAHSIL' | 'TEDIYE' | 'MAHSUP' | 'KAPANIS'. Frontend "Fiş Tipi" sütunu bunu
     * okur (yoksa eski entryType'a düşer). */
    private String voucherType;
    /** bkz. PHASE 1 (Muhasebe Altyapısı) - 'DRAFT' | 'POSTED' | 'CANCELLED'. */
    private String status;
    private String description;
    private List<JournalEntryLineDto> lines;

    /** bkz. GÖREV bölüm 1 (madde 48) - "BELGE NO / KAYNAK" cross-navigation sütunu; salt-okunur,
     * sunucu tarafında çözülür (istekte gönderilse dahi göz ardı edilir). */
    private String sourceEvent;
    private Long sourceDocumentId;
    private String sourceDocumentNumber;
    /** bkz. GÖREV bölüm 1 - "SATIR (HESAPLAR)" ve "TUTAR" sütunları için satırlardan bağımsız,
     * hazır hesaplanmış özet (frontend'in her satırı toplaması yerine). */
    private List<String> lineAccountCodes;
    private java.math.BigDecimal totalAmount;

    /** bkz. GÖREV bölüm 2.4 (Denetim İzi) - salt-okunur, sunucu tarafında çözülür. */
    private String createdByName;
    private LocalDateTime createdAt;

    /** bkz. GÖREV bölüm 5.C (madde 48) - Ters Kayıt (Storno) izlenebilirliği. */
    private Long reversalOfEntryId;
    private String reversalOfEntryNumber;
    private Boolean isReversed;
    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 8/9 - {@code isReversed=true} iken BU fişi storno eden fişin KENDİ numarası
     * (UI'da "Storno Fişi: YEV-XXX" bağlantısı için; {@code reversalOfEntryNumber} TERS
     * yöndür - "bu fiş HANGİ fişin stornosudur"). */
    private String reversalEntryNumber;
    private Long reversalEntryId;
}
