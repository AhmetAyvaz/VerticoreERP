package com.serp.service.edefter;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.company.Company;
import com.serp.domain.edefter.EdefterPeriod;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 6 - spec §18-19. Muhasebe alanından bağımsız e-Defter XML üreteci.
 *
 * <p><b>Dürüstçe belgelenmiş kapsam sınırı (spec §1.2, {@code UblXmlBuilder} ile AYNI ilke):</b>
 * üretilen XML, GİB'in resmi e-Defter (XBRL-GL) XSD/Schematron kural setine karşı
 * DOĞRULANMAMIŞTIR. Bu, tüm gerekli veriyi (fişler, müteselsil numaralar, hesaplar, tutarlar,
 * belge referansları, dönem toplamları) yapısal olarak DOĞRU ve DETERMİNİSTİK bir "VertiCore
 * e-Defter değişim formatı"nda taşır. Gerçek GİB XBRL-GL eşlemesi {@code edefter_rule_versions}
 * ({@code XSD_VERSION}/{@code SCHEMATRON_VERSION}) ile sağlanan şema dosyaları geldiğinde
 * uygulanır - kod değişmeden yeni bir kural sürümüyle.
 *
 * <p>Determinizm (spec §38): fiş sırası ({@code edefter_journal_number}), part sırası ve hash
 * girdisi rastgele DEĞİLDİR; XML'de zaman damgası / UUID YOKTUR (bunlar berat/generation_run
 * meta verisinde tutulur).
 */
@Component
public class EdefterXmlGenerator {

    public static final String GENERATOR_VERSION = "verticore-edefter-xml/1.0.0";
    private static final String NS = "urn:verticore:edefter:1.0";

    public record XmlPart(int partNumber, String bookType, String xml, long lineCount, BigDecimal totalDebit,
            BigDecimal totalCredit) {}

    /**
     * Yevmiye Defteri XML'ini, teknik sınırlara göre parçalara bölerek üretir.
     *
     * @param maxLinesPerPart 0 = sınırsız; aksi halde bir part'taki satır sayısı bunu aşamaz
     */
    public List<XmlPart> generateJournal(Company company, EdefterPeriod period, List<JournalEntry> entriesInOrder,
            long maxLinesPerPart, long maxBytesPerPart) {
        List<List<JournalEntry>> chunks = chunk(entriesInOrder, maxLinesPerPart, maxBytesPerPart);
        List<XmlPart> parts = new ArrayList<>();
        int partNo = 1;
        for (List<JournalEntry> chunk : chunks) {
            StringBuilder sb = new StringBuilder(4096);
            BigDecimal[] totals = {BigDecimal.ZERO, BigDecimal.ZERO};
            long lineCount = 0;
            header(sb, "journal", company, period, partNo, chunks.size());
            for (JournalEntry e : chunk) {
                sb.append("  <entry journalNumber=\"").append(e.getEdefterJournalNumber())
                        .append("\" documentNumber=\"").append(esc(e.getEntryNumber()))
                        .append("\" date=\"").append(e.getEntryDate())
                        .append("\" type=\"").append(e.getEntryType() == null ? "" : e.getEntryType().name())
                        .append("\">\n");
                if (e.getDescription() != null && !e.getDescription().isBlank()) {
                    sb.append("    <description>").append(esc(e.getDescription())).append("</description>\n");
                }
                for (JournalEntryLine l : linesInOrder(e)) {
                    lineCount++;
                    totals[0] = totals[0].add(nz(l.getDebit()));
                    totals[1] = totals[1].add(nz(l.getCredit()));
                    sb.append("    <line lineNumber=\"").append(l.getEdefterLineNumber())
                            .append("\" account=\"").append(esc(l.getAccountCode()))
                            .append("\" debit=\"").append(scale2(l.getDebit()))
                            .append("\" credit=\"").append(scale2(l.getCredit()))
                            .append("\"");
                    if (l.getDocumentType() != null) {
                        sb.append(" docType=\"").append(l.getDocumentType().name()).append("\"");
                    }
                    if (l.getDocumentNumber() != null) {
                        sb.append(" docNumber=\"").append(esc(l.getDocumentNumber())).append("\"");
                    }
                    if (l.getDocumentDate() != null) {
                        sb.append(" docDate=\"").append(l.getDocumentDate()).append("\"");
                    }
                    if (l.getOriginalCurrency() != null) {
                        sb.append(" currency=\"").append(esc(l.getOriginalCurrency())).append("\"");
                        sb.append(" fxAmount=\"").append(scale2(l.getOriginalAmount())).append("\"");
                        sb.append(" fxRate=\"").append(l.getExchangeRate() == null ? "" : l.getExchangeRate().toPlainString()).append("\"");
                    }
                    if (l.getDescription() != null && !l.getDescription().isBlank()) {
                        sb.append(">\n      <lineDescription>").append(esc(l.getDescription())).append("</lineDescription>\n    </line>\n");
                    } else {
                        sb.append("/>\n");
                    }
                }
                sb.append("  </entry>\n");
            }
            footer(sb, "journal", totals[0], totals[1], lineCount);
            parts.add(new XmlPart(partNo, "JOURNAL", sb.toString(), lineCount, totals[0], totals[1]));
            partNo++;
        }
        return parts;
    }

    /** Defter-i Kebir (General Ledger) - hesap bazında toplam + hareket referansları. Tek parça
     * (hesap sayısı yevmiye satır sayısından çok küçüktür); istenirse benzer şekilde bölünebilir. */
    public XmlPart generateGeneralLedger(Company company, EdefterPeriod period, List<JournalEntry> entriesInOrder) {
        Map<String, BigDecimal[]> byAccount = new LinkedHashMap<>();
        Map<String, List<String>> refs = new LinkedHashMap<>();
        for (JournalEntry e : entriesInOrder) {
            for (JournalEntryLine l : linesInOrder(e)) {
                BigDecimal[] acc = byAccount.computeIfAbsent(l.getAccountCode(), k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                acc[0] = acc[0].add(nz(l.getDebit()));
                acc[1] = acc[1].add(nz(l.getCredit()));
                refs.computeIfAbsent(l.getAccountCode(), k -> new ArrayList<>())
                        .add(e.getEdefterJournalNumber() + ":" + l.getEdefterLineNumber());
            }
        }
        List<String> accounts = new ArrayList<>(byAccount.keySet());
        accounts.sort(Comparator.naturalOrder()); // deterministik

        StringBuilder sb = new StringBuilder(2048);
        BigDecimal td = BigDecimal.ZERO;
        BigDecimal tc = BigDecimal.ZERO;
        header(sb, "generalLedger", company, period, 1, 1);
        for (String code : accounts) {
            BigDecimal[] acc = byAccount.get(code);
            td = td.add(acc[0]);
            tc = tc.add(acc[1]);
            sb.append("  <account code=\"").append(esc(code))
                    .append("\" debit=\"").append(scale2(acc[0]))
                    .append("\" credit=\"").append(scale2(acc[1]))
                    .append("\">\n");
            for (String ref : refs.get(code)) {
                sb.append("    <posting ref=\"").append(ref).append("\"/>\n");
            }
            sb.append("  </account>\n");
        }
        footer(sb, "generalLedger", td, tc, accounts.size());
        return new XmlPart(1, "GENERAL_LEDGER", sb.toString(), accounts.size(), td, tc);
    }

    // ── splitting ───────────────────────────────────────────────────────────

    private List<List<JournalEntry>> chunk(List<JournalEntry> entries, long maxLines, long maxBytes) {
        if (entries.isEmpty()) {
            return List.of(List.of());
        }
        List<List<JournalEntry>> out = new ArrayList<>();
        List<JournalEntry> current = new ArrayList<>();
        long curLines = 0;
        long curBytes = 512; // kaba header payı
        for (JournalEntry e : entries) {
            long lines = e.getLines().size();
            long bytes = 200L + lines * 250L;
            boolean overLines = maxLines > 0 && !current.isEmpty() && curLines + lines > maxLines;
            boolean overBytes = maxBytes > 0 && !current.isEmpty() && curBytes + bytes > maxBytes;
            if (overLines || overBytes) {
                out.add(current);
                current = new ArrayList<>();
                curLines = 0;
                curBytes = 512;
            }
            current.add(e);
            curLines += lines;
            curBytes += bytes;
        }
        out.add(current);
        return out;
    }

    // ── serialization helpers ───────────────────────────────────────────────

    private void header(StringBuilder sb, String rootTag, Company company, EdefterPeriod period, int part, int totalParts) {
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<edefter:").append(rootTag).append(" xmlns:edefter=\"").append(NS).append("\"")
                .append(" generatorVersion=\"").append(GENERATOR_VERSION).append("\">\n");
        sb.append("  <context>\n");
        sb.append("    <taxpayer identifier=\"").append(esc(company == null ? "" : company.getTaxNumber()))
                .append("\" name=\"").append(esc(company == null ? "" : company.getName())).append("\"/>\n");
        sb.append("    <period year=\"").append(period.getPeriodYear())
                .append("\" month=\"").append(period.getPeriodMonth())
                .append("\" start=\"").append(period.getStartDate())
                .append("\" end=\"").append(period.getEndDate()).append("\"/>\n");
        sb.append("    <part number=\"").append(part).append("\" totalParts=\"").append(totalParts).append("\"/>\n");
        sb.append("  </context>\n");
    }

    private void footer(StringBuilder sb, String rootTag, BigDecimal debit, BigDecimal credit, long count) {
        sb.append("  <totals debit=\"").append(scale2(debit)).append("\" credit=\"").append(scale2(credit))
                .append("\" count=\"").append(count)
                .append("\" balanced=\"").append(debit.compareTo(credit) == 0).append("\"/>\n");
        sb.append("</edefter:").append(rootTag).append(">\n");
    }

    private List<JournalEntryLine> linesInOrder(JournalEntry e) {
        return e.getLines().stream()
                .sorted(Comparator.comparing(l -> l.getEdefterLineNumber() == null
                        ? (l.getId() == null ? Long.MAX_VALUE : l.getId()) : l.getEdefterLineNumber()))
                .toList();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String scale2(BigDecimal v) {
        return nz(v).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
