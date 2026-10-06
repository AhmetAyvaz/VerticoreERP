package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/** bkz. PROGRESS Faz T / T4b - banka ekstresi okuyucu: başlık bulma, TR/EN tutar biçimleri, borç satırlarını atlama, ANSI kodlama, xlsx. */
class BankStatementParserTest {

    @Test
    void parsesSemicolonCsv_trAmounts_skipsDebitsAndSummaryRows() {
        String csv = "Hesap Ekstresi;;;\n"
                + "İşlem Tarihi;Açıklama;Gönderen Adı;Tutar;Dekont No\n"
                + "05.10.2026 14:22:01;WEB-2026-000123;Ayşe Yılmaz;1.234,56;D1\n"
                + "05.10.2026;Kira;X;-500,00;D2\n"
                + "Toplam;;;734,56;\n";
        var lines = BankStatementParser.parse("ekstre.csv", csv.getBytes(StandardCharsets.UTF_8));
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).date()).isEqualTo(LocalDate.of(2026, 10, 5));
        assertThat(lines.get(0).amount()).isEqualByComparingTo("1234.56");
        assertThat(lines.get(0).description()).isEqualTo("WEB-2026-000123");
        assertThat(lines.get(0).sender()).isEqualTo("Ayşe Yılmaz");
        assertThat(lines.get(0).reference()).isEqualTo("D1");
    }

    @Test
    void usesCreditColumn_andReadsWindows1254() {
        String csv = "Tarih;Açıklama;Borç;Alacak\n06.10.2026;Çıkış ödemesi;100,00;\n06.10.2026;Gelen havale ığüşçö;;250,50\n";
        var lines = BankStatementParser.parse("a.csv", csv.getBytes(Charset.forName("windows-1254")));
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).amount()).isEqualByComparingTo("250.50");
        assertThat(lines.get(0).description()).isEqualTo("Gelen havale ığüşçö");
    }

    @Test
    void amountFormats() {
        assertThat(BankStatementParser.parseAmount("1.234,56")).isEqualByComparingTo("1234.56");
        assertThat(BankStatementParser.parseAmount("1,234.56")).isEqualByComparingTo("1234.56");
        assertThat(BankStatementParser.parseAmount("1234.5")).isEqualByComparingTo("1234.50");
        assertThat(BankStatementParser.parseAmount("1.234")).isEqualByComparingTo("1234");
        assertThat(BankStatementParser.parseAmount("120,00 TL")).isEqualByComparingTo("120");
        assertThat(BankStatementParser.parseAmount("-50,00")).isEqualByComparingTo(new BigDecimal("-50"));
        assertThat(BankStatementParser.parseAmount("")).isNull();
    }

    @Test
    void parsesXlsx() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var sheet = wb.createSheet();
            var h = sheet.createRow(0);
            h.createCell(0).setCellValue("Tarih");
            h.createCell(1).setCellValue("Açıklama");
            h.createCell(2).setCellValue("Tutar");
            var r = sheet.createRow(1);
            r.createCell(0).setCellValue("07.10.2026");
            r.createCell(1).setCellValue("B2B-2026-000045");
            r.createCell(2).setCellValue(1500.0);
            wb.write(out);
            var lines = BankStatementParser.parse("ekstre.xlsx", out.toByteArray());
            assertThat(lines).hasSize(1);
            assertThat(lines.get(0).amount()).isEqualByComparingTo("1500");
            assertThat(lines.get(0).date()).isEqualTo(LocalDate.of(2026, 10, 7));
        }
    }

    @Test
    void rejectsFileWithoutRecognizableHeader() {
        assertThatThrownBy(() -> BankStatementParser.parse("x.csv", "a;b;c\n1;2;3\n".getBytes(StandardCharsets.UTF_8))).isInstanceOf(BusinessRuleViolationException.class);
    }
}
