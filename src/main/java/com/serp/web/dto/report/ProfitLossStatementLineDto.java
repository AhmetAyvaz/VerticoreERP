package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2.D (Ekran 4 - Gelir-Gider
 * ve Özet Gelir Tablosu). {@code code} - TDHP 2 haneli sınıf öneki ("60"/"61"/"62"/"63") ya da
 * ara toplam satırlarında ({@code subtotal=true}) null. {@code comparisonAmount} - "Karşılaştırma
 * Dönemi" seçiliyse dolu, aksi halde null. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ProfitLossStatementLineDto {
    private String code;
    private String label;
    private BigDecimal amount;
    private BigDecimal comparisonAmount;
    private boolean subtotal;
}
