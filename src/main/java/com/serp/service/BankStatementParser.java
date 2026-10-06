package com.serp.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * bkz. PROGRESS Faz T / T4b - banka ekstresi (CSV / XLSX) okuyucu. Bankadan bankaya sütun adları değiştiği için başlık satırı Türkçe/İngilizce
 * eş anlamlılardan otomatik bulunur; tarih + (tutar | alacak) sütunu şarttır. Yalnız hesaba GİREN (pozitif / alacak) hareketler döner.
 */
public final class BankStatementParser {

    public record Line(LocalDate date, BigDecimal amount, String description, String sender, String reference) {}

    private static final List<String> DATE = List.of("tarih", "islem tarihi", "date", "valor", "valor tarihi");
    private static final List<String> DESC = List.of("aciklama", "islem aciklamasi", "description", "detay", "aciklama bilgisi");
    private static final List<String> AMOUNT = List.of("tutar", "islem tutari", "amount");
    private static final List<String> CREDIT = List.of("alacak", "giren", "gelen", "credit");
    private static final List<String> SENDER = List.of("gonderen", "gonderen adi", "karsi taraf", "karsi taraf unvani", "unvan", "ad soyad", "sender");
    private static final List<String> REFERENCE = List.of("referans", "referans no", "dekont no", "islem no", "fis no", "reference");
    private static final DateTimeFormatter[] FORMATS = {
        DateTimeFormatter.ofPattern("dd.MM.uuuu"), DateTimeFormatter.ofPattern("dd/MM/uuuu"), DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("dd-MM-uuuu")};

    private BankStatementParser() {}

    public static List<Line> parse(String filename, byte[] data) {
        List<List<String>> rows = filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx") ? readXlsx(data) : readCsv(data);
        int header = -1;
        for (int i = 0; i < Math.min(rows.size(), 20) && header < 0; i++) {
            List<String> r = rows.get(i);
            if (find(r, DATE) >= 0 && (find(r, AMOUNT) >= 0 || find(r, CREDIT) >= 0)) {
                header = i;
            }
        }
        if (header < 0) {
            throw new BusinessRuleViolationException("Ekstrede başlık satırı bulunamadı. En az 'Tarih' ve 'Tutar' (ya da 'Alacak') sütunları olmalıdır; açıklama için 'Açıklama', gönderen için 'Gönderen' sütunu kullanılır.");
        }
        List<String> h = rows.get(header);
        int cDate = find(h, DATE);
        int cDesc = find(h, DESC);
        int cAmount = find(h, AMOUNT);
        int cCredit = find(h, CREDIT);
        int cSender = find(h, SENDER);
        int cRef = find(h, REFERENCE);
        List<Line> out = new ArrayList<>();
        for (int i = header + 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            LocalDate date = parseDate(cell(r, cDate));
            BigDecimal amount = parseAmount(cell(r, cCredit >= 0 ? cCredit : cAmount));
            if (date == null || amount == null || amount.signum() <= 0) {
                continue; // boş/özet satırı ya da çıkan (borç) hareket
            }
            out.add(new Line(date, amount, trim(cell(r, cDesc), 500), trim(cell(r, cSender), 200), trim(cell(r, cRef), 100)));
        }
        return out;
    }

    // ───────────────────────────── okuma ─────────────────────────────

    private static List<List<String>> readCsv(byte[] data) {
        String text = new String(data, StandardCharsets.UTF_8);
        if (text.indexOf('�') >= 0) {
            text = new String(data, Charset.forName("windows-1254")); // Türk bankaları sık sık ANSI üretir
        }
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        String firstLines = text.lines().limit(5).reduce("", (a, b) -> a + b);
        char delim = count(firstLines, ';') >= Math.max(count(firstLines, ','), count(firstLines, '\t')) ? ';' : count(firstLines, '\t') > count(firstLines, ',') ? '\t' : ',';
        List<List<String>> rows = new ArrayList<>();
        text.lines().forEach(line -> rows.add(split(line, delim)));
        return rows;
    }

    private static List<String> split(String line, char delim) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == delim && !quoted) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    private static List<List<String>> readXlsx(byte[] data) {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(data))) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter(Locale.of("tr", "TR"));
            List<List<String>> rows = new ArrayList<>();
            for (Row row : sheet) {
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        cells.add("");
                    } else if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                        cells.add(cell.getLocalDateTimeCellValue().toLocalDate().toString());
                    } else if (cell.getCellType() == CellType.NUMERIC) {
                        cells.add(BigDecimal.valueOf(cell.getNumericCellValue()).toPlainString());
                    } else {
                        cells.add(fmt.formatCellValue(cell).trim());
                    }
                }
                rows.add(cells);
            }
            return rows;
        } catch (IOException | RuntimeException e) {
            throw new BusinessRuleViolationException("Excel dosyası okunamadı; .xlsx biçiminde olmalıdır.");
        }
    }

    // ───────────────────────────── ayrıştırma ─────────────────────────────

    private static int find(List<String> header, List<String> synonyms) {
        for (int i = 0; i < header.size(); i++) {
            if (synonyms.contains(fold(header.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    private static String cell(List<String> row, int i) {
        return i < 0 || i >= row.size() ? "" : row.get(i);
    }

    static String fold(String s) {
        String n = Normalizer.normalize(s == null ? "" : s.replace('ı', 'i').replace('İ', 'i'), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    static LocalDate parseDate(String raw) {
        if (raw == null || raw.length() < 8) {
            return null;
        }
        String d = raw.trim().split("[ T]")[0];
        for (DateTimeFormatter f : FORMATS) {
            try {
                return LocalDate.parse(d, f);
            } catch (DateTimeParseException ignored) {
                // sıradaki biçim
            }
        }
        return null;
    }

    /** "1.234,56", "1,234.56", "1234.56", "-50,00" → BigDecimal; çözülemeyen/boş → null. */
    static BigDecimal parseAmount(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.replaceAll("[^0-9,.\\-]", "");
        if (s.isEmpty() || s.equals("-")) {
            return null;
        }
        int dot = s.lastIndexOf('.');
        int comma = s.lastIndexOf(',');
        if (dot >= 0 && comma >= 0) {
            s = dot > comma ? s.replace(",", "") : s.replace(".", "").replace(',', '.');
        } else if (comma >= 0) {
            s = s.length() - comma - 1 <= 2 ? s.replace(',', '.') : s.replace(",", "");
        } else if (dot >= 0 && s.length() - dot - 1 == 3 && s.indexOf('.') == dot) {
            s = s.replace(".", ""); // 1.234 → binlik ayracı
        }
        try {
            return new BigDecimal(s).setScale(2, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int count(String s, char c) {
        return (int) s.chars().filter(x -> x == c).count();
    }

    private static String trim(String s, int max) {
        String t = s == null ? "" : s.trim();
        return t.isEmpty() ? null : t.substring(0, Math.min(t.length(), max));
    }
}
