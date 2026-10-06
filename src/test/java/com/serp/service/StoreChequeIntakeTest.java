package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.service.StoreCheckoutService.Cheque;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** bkz. PROGRESS Faz T / T6b - ortalama vade: tutar ağırlıklı ve basit; dosya imzası ile fotoğraf türü. */
class StoreChequeIntakeTest {

    private static Cheque cheque(String amount, LocalDate due) {
        return new Cheque("CEK", "1", "Banka", null, null, "Keşideci", null, null, null, null, due, new BigDecimal(amount), List.of());
    }

    @Test
    void averageTerm_weightedByAmount_vsSimple() {
        LocalDate today = LocalDate.of(2026, 10, 6);
        // 900 TL 30 gün + 100 TL 120 gün: ağırlıklı (900*30+100*120)/1000 = 39; basit (30+120)/2 = 75
        List<Cheque> list = List.of(cheque("900", today.plusDays(30)), cheque("100", today.plusDays(120)));
        assertThat(StoreChequeIntake.averageTermDays(list, true, today)).isEqualByComparingTo("39");
        assertThat(StoreChequeIntake.averageTermDays(list, false, today)).isEqualByComparingTo("75");
    }

    @Test
    void sniff_acceptsOnlyImages() {
        assertThat(StoreChequeIntake.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 0})).isEqualTo("image/jpeg");
        assertThat(StoreChequeIntake.sniff(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 0, 0, 0})).isEqualTo("image/png");
        assertThat(StoreChequeIntake.sniff("<html>".getBytes())).isNull();
        assertThat(StoreChequeIntake.sniff("%PDF-1.4 yyyyy".getBytes())).isNull();
    }
}
