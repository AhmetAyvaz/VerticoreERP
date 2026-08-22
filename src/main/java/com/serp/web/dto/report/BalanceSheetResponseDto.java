package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * PHASE 5 (Muhasebe Altyapısı) — bkz. GÖREV §34-41 (Bilanço). {@code aktifSections} = Dönen +
 * Duran Varlıklar; {@code pasifSections} = KV + UV Yabancı Kaynaklar + Özkaynaklar (590/591
 * dinamik satırı varsa Özkaynaklar bölümünün İÇİNDE bir satır olarak yer alır — bkz.
 * {@code netResultSource}). {@code balanced}/{@code difference} — GÖREV §41 Aktif=Pasif
 * denklik kontrolü.
 */
@Getter
@Setter
public class BalanceSheetResponseDto {
    private LocalDate asOfDate;
    /** 'OZET' (SINIF seviyesi) | 'DETAYLI' (ANA_HESAP seviyesi) — bkz. GÖREV §34. */
    private String detailLevel;
    private List<BalanceSheetSectionDto> aktifSections;
    private List<BalanceSheetSectionDto> pasifSections;
    private BigDecimal totalAktif;
    private BigDecimal totalPasif;
    private boolean balanced;
    private BigDecimal difference;
    /** bkz. GÖREV §37-40 — 'CLOSING_ENTRY' (gerçek POSTED KAPANIS fişindeki 590/591 bakiyesi
     * esas alındı) | 'DYNAMIC_INJECTED' (CLOSING fişi yok, Gelir Tablosu net sonucu dinamik
     * enjekte edildi) | 'NONE' (ne gerçek kayıt ne de dinamik enjeksiyon — ACCT_AUTO_PROFIT_
     * LOSS_TRANSFER=false). */
    private String netResultSource;
    private BigDecimal netResultAmount;
}
