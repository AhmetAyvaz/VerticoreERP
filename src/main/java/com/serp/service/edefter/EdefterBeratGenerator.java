package com.serp.service.edefter;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.edefter.EdefterArtifact;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * GİB e-Defter Berat (YB/KB) üretici. Berat, defterin mükellef/dönem bilgilerini ve VERGİ DETAYINI (391/191/600/601/602
 * ana hesaplarının dönem borç/alacak hareketi, {@code period_change}) taşıyan XBRL-GL belgesidir; yevmiye beratında ayrıca
 * madde sayısı ({@code numberOfEntries}) bulunur. Segment: dosya boyutu (MB), UUID.
 *
 * <p><b>İmza:</b> GİB şeması berat sonuna {@code ds:SignatureValue|HashValue} + XAdES {@code ds:Signature} ister; bunlar
 * elektronik imza/Mali Mühür ile <i>imzalama adımında</i> eklenir. Bu sınıf imzasız ("nosign") beratı üretir - resmî
 * XSD/Schematron doğrulaması imzadan sonra tamdır (bkz. {@link EdefterSchematron#validateUnsigned}).
 * Üretim deterministiktir (UUID kaynak dosya özetinden türetilir; zaman damgası yok).
 */
@Component
public class EdefterBeratGenerator {

    public static final String BERAT_VERSION = "verticore-edefter-berat-xbrlgl/2.0.0";

    private static final String[][] TAX_ACCOUNTS = {
        {"391", "Hesaplanan KDV"}, {"191", "İndirilecek KDV"}, {"600", "Yurtiçi Satışlar"},
        {"601", "Yurtdışı Satışlar"}, {"602", "Diğer Gelirler"}};

    /**
     * @param defterXml üretilmiş defter (Y veya K) XML metni; mükellef/dönem bilgisi buradan aynen alınır
     * @param entries   dönem yevmiye fişleri (vergi detayı ve madde sayısı için)
     * @param journal   true = yevmiye beratı, false = kebir beratı
     */
    public String generateBerat(String defterXml, EdefterArtifact source, List<JournalEntry> entries, boolean journal) {
        String ctxId = journal ? "journal_context" : "ledger_context";
        int infoStart = defterXml.indexOf("<gl-cor:documentInfo>");
        int infoEnd = defterXml.indexOf("</gl-cor:entityInformation>") + "</gl-cor:entityInformation>".length();
        String info = defterXml.substring(infoStart, infoEnd).replace(".</gl-cor:entriesComment>", " beratı.</gl-cor:entriesComment>");
        String identifier = between(defterXml, "<xbrli:identifier scheme=\"http://www.gib.gov.tr\">", "</xbrli:identifier>");
        String instant = between(defterXml, "<xbrli:instant>", "</xbrli:instant>");
        String uuid = UUID.nameUUIDFromBytes(String.valueOf(source.getSha256Hash()).getBytes(StandardCharsets.UTF_8)).toString();
        BigDecimal sizeMb = BigDecimal.valueOf(source.getFileSize() == null ? 0 : source.getFileSize())
                .divide(BigDecimal.valueOf(1024L * 1024L), 2, RoundingMode.HALF_UP);

        StringBuilder sb = new StringBuilder(8192);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<edefter:berat xmlns:edefter=\"http://www.edefter.gov.tr\" xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\""
                + " xmlns:xades=\"http://uri.etsi.org/01903/v1.3.2#\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                + " xsi:schemaLocation=\"http://www.edefter.gov.tr ../xsd/edefter.xsd\">");
        sb.append("<xbrli:xbrl xmlns:gl-bus=\"http://www.xbrl.org/int/gl/bus/2006-10-25\" xmlns:gl-cor=\"http://www.xbrl.org/int/gl/cor/2006-10-25\""
                + " xmlns:gl-plt=\"http://www.xbrl.org/int/gl/plt/2006-10-25\" xmlns:iso4217=\"http://www.xbrl.org/2003/iso4217\""
                + " xmlns:iso639=\"http://www.xbrl.org/2005/iso639\" xmlns:link=\"http://www.xbrl.org/2003/linkbase\""
                + " xmlns:xbrli=\"http://www.xbrl.org/2003/instance\" xmlns:xlink=\"http://www.w3.org/1999/xlink\""
                + " xsi:schemaLocation=\"http://www.xbrl.org/int/gl/plt/2006-10-25 ../xsd/2006-10-25/plt/case-c-b/gl-plt-2006-10-25.xsd\">");
        sb.append("<link:schemaRef xlink:href=\"../xsd/2006-10-25/plt/case-c-b/gl-plt-2006-10-25.xsd\" xlink:type=\"simple\"/>");
        sb.append("<xbrli:context id=\"").append(ctxId).append("\"><xbrli:entity><xbrli:identifier scheme=\"http://www.gib.gov.tr\">")
                .append(identifier).append("</xbrli:identifier><xbrli:segment>");
        if (journal) {
            sb.append("<gl-bus:numberOfEntries contextRef=\"").append(ctxId).append("\" unitRef=\"countable\">")
                    .append(entries.size()).append("</gl-bus:numberOfEntries>");
        }
        sb.append("<gl-cor:uniqueID contextRef=\"").append(ctxId).append("\">").append(uuid).append("</gl-cor:uniqueID>");
        sb.append("<gl-bus:measurableQuantity contextRef=\"").append(ctxId).append("\" unitRef=\"countable\">")
                .append(sizeMb.toPlainString()).append("</gl-bus:measurableQuantity>");
        sb.append("</xbrli:segment></xbrli:entity><xbrli:period><xbrli:instant>").append(instant).append("</xbrli:instant></xbrli:period></xbrli:context>");
        sb.append("<xbrli:unit id=\"try\"><xbrli:measure>iso4217:TRY</xbrli:measure></xbrli:unit>");
        sb.append("<xbrli:unit id=\"countable\"><xbrli:measure>xbrli:pure</xbrli:measure></xbrli:unit>");
        sb.append("<gl-cor:accountingEntries>").append(info);
        appendTaxDetail(sb, entries, ctxId);
        sb.append("</gl-cor:accountingEntries></xbrli:xbrl>");
        // SignatureValue/HashValue + ds:Signature imzalama adımında eklenir (nosign berat)
        sb.append("</edefter:berat>\n");
        return sb.toString();
    }

    /** Vergi detayı: 391/191/600/601/602 ana hesaplarının dönem toplam borç ve alacağı (10 satır, period_change). */
    private void appendTaxDetail(StringBuilder sb, List<JournalEntry> entries, String ctxId) {
        Map<String, BigDecimal[]> totals = new LinkedHashMap<>();
        for (String[] a : TAX_ACCOUNTS) {
            totals.put(a[0], new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
        }
        for (JournalEntry e : entries) {
            for (JournalEntryLine l : e.getLines()) {
                String code = l.getAccountCode();
                BigDecimal[] t = code == null || code.length() < 3 ? null : totals.get(code.substring(0, 3));
                if (t != null) {
                    t[0] = t[0].add(l.getDebit() == null ? BigDecimal.ZERO : l.getDebit());
                    t[1] = t[1].add(l.getCredit() == null ? BigDecimal.ZERO : l.getCredit());
                }
            }
        }
        sb.append("<gl-cor:entryHeader><gl-cor:qualifierEntry contextRef=\"").append(ctxId).append("\">standard</gl-cor:qualifierEntry>");
        int line = 1;
        for (String[] a : TAX_ACCOUNTS) {
            BigDecimal[] t = totals.get(a[0]);
            for (int side = 0; side < 2; side++) {
                sb.append("<gl-cor:entryDetail><gl-cor:lineNumber contextRef=\"").append(ctxId).append("\">").append(line++).append("</gl-cor:lineNumber>");
                sb.append("<gl-cor:account><gl-cor:accountMainID contextRef=\"").append(ctxId).append("\">").append(a[0]).append("</gl-cor:accountMainID>");
                sb.append("<gl-cor:accountMainDescription contextRef=\"").append(ctxId).append("\">").append(a[1]).append("</gl-cor:accountMainDescription></gl-cor:account>");
                sb.append("<gl-cor:amount contextRef=\"").append(ctxId).append("\" decimals=\"INF\" unitRef=\"try\">")
                        .append(t[side].setScale(2, RoundingMode.HALF_UP).toPlainString()).append("</gl-cor:amount>");
                sb.append("<gl-cor:debitCreditCode contextRef=\"").append(ctxId).append("\">").append(side == 0 ? "D" : "C").append("</gl-cor:debitCreditCode>");
                sb.append("<gl-cor:xbrlInfo><gl-cor:xbrlInclude contextRef=\"").append(ctxId).append("\">period_change</gl-cor:xbrlInclude></gl-cor:xbrlInfo>");
                sb.append("</gl-cor:entryDetail>");
            }
        }
        sb.append("</gl-cor:entryHeader>");
    }

    private static String between(String s, String start, String end) {
        int i = s.indexOf(start) + start.length();
        return s.substring(i, s.indexOf(end, i));
    }
}
