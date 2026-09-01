package com.serp.service.excel.descriptor;

import java.math.BigDecimal;
import java.util.Map;

/** bkz. PROGRESS madde 120 - descriptor'lar için ortak satır-map ayrıştırma yardımcıları. */
public abstract class AbstractExcelDescriptor {

    /** Trim'lenmiş string; boşsa null. */
    protected static String s(Map<String, String> row, String header) {
        String v = row.get(header);
        if (v == null) {
            return null;
        }
        v = v.trim();
        return v.isEmpty() ? null : v;
    }

    protected static String sOr(Map<String, String> row, String header, String fallback) {
        String v = s(row, header);
        return v == null ? fallback : v;
    }

    protected static BigDecimal dec(Map<String, String> row, String header) {
        String v = s(row, header);
        if (v == null) {
            return null;
        }
        // Türkçe/Excel virgül -> nokta, binlik ayıracını temizle
        v = v.replace(".", "").replace(",", ".").replace("%", "").replace(" ", "");
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Sayısal değer okunamadı (" + header + "): " + row.get(header));
        }
    }

    protected static Integer intg(Map<String, String> row, String header) {
        BigDecimal d = dec(row, header);
        return d == null ? null : d.intValue();
    }

    /** "Evet/E/1/true/aktif" -> true, "Hayır/H/0/false/pasif" -> false, boş -> null. */
    protected static Boolean bool(Map<String, String> row, String header) {
        String v = s(row, header);
        if (v == null) {
            return null;
        }
        String t = v.toLowerCase(java.util.Locale.forLanguageTag("tr"));
        if (t.startsWith("e") || t.equals("1") || t.startsWith("t") || t.startsWith("a") || t.startsWith("var")) {
            return true;
        }
        if (t.startsWith("h") || t.equals("0") || t.startsWith("f") || t.startsWith("p") || t.startsWith("yok")) {
            return false;
        }
        return null;
    }

    protected static String yn(Boolean b) {
        if (b == null) {
            return "";
        }
        return b ? "Evet" : "Hayır";
    }

    protected static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
