package com.serp.service.edefter;

import com.serp.domain.accounting.JournalDocumentType;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.company.Company;
import com.serp.domain.edefter.EdefterPeriod;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * GİB e-Defter (XBRL-GL) biçiminde Yevmiye (Y) ve Defter-i Kebir (K) üretir. Biçim, GİB e-Defter Paketi'ndeki
 * {@code edefter.xsd} + Schematron kurallarına göredir (bkz. {@link EdefterOfficialSchema}, {@code /edefter}):
 * kök {@code edefter:defter} → {@code xbrli:xbrl} → {@code gl-cor:accountingEntries} (documentInfo, entityInformation,
 * entryHeader/entryDetail). Yevmiye satır numaraları ve madde sayaçları dosya içinde müteselsildir; Kebir, aynı satır
 * numaralarını hesap bazında yeniden gruplar (her hesap bir entryHeader, toplamların biri 0 = net bakiye).
 * Sıfır tutarlı satırlar XBRL-GL'de geçersiz olduğundan (amount &gt; 0) yazılmaz.
 */
@Component
public class EdefterXmlGenerator {

    public static final String GENERATOR_VERSION = "verticore-edefter-xbrlgl/2.0.0";
    /** GİB Yazılım Uyumluluk Onayı yazısındaki yazılım adı/sürümüyle birebir aynı olmalıdır (sourceApplication). */
    public static final String SOFTWARE_NAME = "VertiCore SERP e-Defter";
    public static final String SOFTWARE_VERSION = "1.0";

    public record XmlPart(int partNumber, String bookType, String xml, long lineCount, BigDecimal totalDebit,
            BigDecimal totalCredit) {}

    /** Üretim bağlamı: firma, mali yıl aralığı, hesap adları (kod → ad), kullanıcı adları (id → ad). */
    public record Ctx(Company company, LocalDate fiscalStart, LocalDate fiscalEnd, Map<String, String> accountNames,
            Function<Long, String> userName) {}

    // ───────────────────────────── Yevmiye ─────────────────────────────

    /** Yevmiye Defteri (Y). {@code maxLinesPerPart}: 0 = sınırsız. Eksik mükellef bilgisi için {@link EdefterException} (ENTITY_PROFILE_INCOMPLETE). */
    public List<XmlPart> generateJournal(Ctx ctx, EdefterPeriod period, List<JournalEntry> entriesInOrder,
            long maxLinesPerPart, long maxBytesPerPart) {
        requireEntityProfile(ctx.company());
        List<List<JournalEntry>> chunks = chunk(entriesInOrder, maxLinesPerPart, maxBytesPerPart);
        Map<JournalEntry, Long> ordinal = ordinals(entriesInOrder);
        List<XmlPart> parts = new ArrayList<>();
        int partNo = 1;
        for (List<JournalEntry> chunk : chunks) {
            StringBuilder sb = new StringBuilder(8192);
            header(sb, "journal", "YEV", ctx, period, partNo, "Yevmiye defteri");
            BigDecimal[] totals = {BigDecimal.ZERO, BigDecimal.ZERO};
            long lineCount = 0;
            for (JournalEntry e : chunk) {
                List<JournalEntryLine> lines = payableLines(e);
                BigDecimal debit = sum(lines, true);
                BigDecimal credit = sum(lines, false);
                totals[0] = totals[0].add(debit);
                totals[1] = totals[1].add(credit);
                String entryNo = entryNumber(e);
                sb.append("<gl-cor:entryHeader>");
                el(sb, "gl-cor:enteredBy", enteredBy(ctx, e));
                el(sb, "gl-cor:enteredDate", e.getEntryDate());
                el(sb, "gl-cor:entryNumber", entryNo);
                if (e.getDescription() != null && !e.getDescription().isBlank()) {
                    el(sb, "gl-cor:entryComment", e.getDescription());
                }
                money(sb, "gl-bus:totalDebit", debit);
                money(sb, "gl-bus:totalCredit", credit);
                counter(sb, "gl-cor:entryNumberCounter", ordinal.get(e));
                for (JournalEntryLine l : lines) {
                    lineCount++;
                    detail(sb, ctx, l, e.getEntryDate(), entryNo, ordinal.get(e), lineNo(l), "journal_context");
                }
                sb.append("</gl-cor:entryHeader>");
            }
            footer(sb);
            parts.add(new XmlPart(partNo, "JOURNAL", sb.toString(), lineCount, totals[0], totals[1]));
            partNo++;
        }
        return parts;
    }

    // ───────────────────────────── Defter-i Kebir ─────────────────────────────

    /** Defter-i Kebir (K): hesap (alt hesap varsa alt hesap, yoksa ana hesap) başına bir entryHeader; toplamlar net bakiyedir. */
    public XmlPart generateGeneralLedger(Ctx ctx, EdefterPeriod period, List<JournalEntry> entriesInOrder) {
        requireEntityProfile(ctx.company());
        Map<JournalEntry, Long> ordinal = ordinals(entriesInOrder);
        record Posting(JournalEntry entry, JournalEntryLine line) {}
        Map<String, List<Posting>> byAccount = new TreeMap<>();
        for (JournalEntry e : entriesInOrder) {
            for (JournalEntryLine l : payableLines(e)) {
                byAccount.computeIfAbsent(l.getAccountCode(), k -> new ArrayList<>()).add(new Posting(e, l));
            }
        }
        StringBuilder sb = new StringBuilder(8192);
        header(sb, "ledger", "KEB", ctx, period, 1, "Büyük defter");
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        long lineCount = 0;
        for (Map.Entry<String, List<Posting>> acc : byAccount.entrySet()) {
            BigDecimal d = BigDecimal.ZERO;
            BigDecimal c = BigDecimal.ZERO;
            for (Posting p : acc.getValue()) {
                d = d.add(amountOf(p.line(), true));
                c = c.add(amountOf(p.line(), false));
            }
            totalDebit = totalDebit.add(d);
            totalCredit = totalCredit.add(c);
            BigDecimal net = d.subtract(c);
            sb.append("<gl-cor:entryHeader>");
            money(sb, "gl-bus:totalDebit", net.signum() > 0 ? net : BigDecimal.ZERO, "ledger_context");
            money(sb, "gl-bus:totalCredit", net.signum() < 0 ? net.negate() : BigDecimal.ZERO, "ledger_context");
            for (Posting p : acc.getValue()) {
                lineCount++;
                detail(sb, ctx, p.line(), p.entry().getEntryDate(), entryNumber(p.entry()), ordinal.get(p.entry()), lineNo(p.line()), "ledger_context");
            }
            sb.append("</gl-cor:entryHeader>");
        }
        footer(sb);
        return new XmlPart(1, "GENERAL_LEDGER", sb.toString(), lineCount, totalDebit, totalCredit);
    }

    // ───────────────────────────── ortak yapı ─────────────────────────────

    /** Zorunlu mükellef/mali müşavir bilgileri eksikse üretimi durdurur; eksikleri Türkçe listeler. */
    static void requireEntityProfile(Company c) {
        List<String> missing = new ArrayList<>();
        if (c == null || c.getTaxNumber() == null || !c.getTaxNumber().matches("\\d{10,11}")) {
            missing.add("VKN/TCKN (10 veya 11 hane)");
        }
        need(missing, c == null ? null : c.getName(), "Unvan");
        need(missing, c == null ? null : c.getPhone(), "Telefon");
        need(missing, c == null ? null : c.getEmail(), "E-posta");
        need(missing, c == null ? null : c.getWebsite(), "Web sitesi");
        need(missing, c == null ? null : c.getAddress(), "Adres (cadde/sokak)");
        need(missing, c == null ? null : c.getBuildingNumber(), "Bina / kapı no");
        need(missing, c == null ? null : c.getCity(), "İl");
        need(missing, c == null ? null : c.getPostalCode(), "Posta kodu");
        need(missing, c == null ? null : c.getCountry(), "Ülke");
        need(missing, c == null ? null : c.getNaceCode(), "Faaliyet kodu (NACE)");
        need(missing, c == null ? null : c.getAccountantName(), "Mali müşavir adı");
        need(missing, c == null ? null : c.getAccountantEngagement(), "Mali müşavir sözleşme bilgisi");
        if (!missing.isEmpty()) {
            throw EdefterException.conflict("ENTITY_PROFILE_INCOMPLETE",
                    "e-Defter için Şirket Profili > e-Defter Bilgileri eksik: " + String.join(", ", missing) + ".");
        }
    }

    private static void need(List<String> missing, String v, String label) {
        if (v == null || v.isBlank()) {
            missing.add(label);
        }
    }

    private void header(StringBuilder sb, String entriesType, String uniquePrefix, Ctx ctx, EdefterPeriod period, int part, String title) {
        Company c = ctx.company();
        String ctxId = "journal".equals(entriesType) ? "journal_context" : "ledger_context";
        LocalDate creation = LocalDate.now().isBefore(period.getEndDate()) ? period.getEndDate() : LocalDate.now();
        String uniqueId = uniquePrefix + String.format("%d%02d%06d", period.getPeriodYear(), period.getPeriodMonth(), part);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<edefter:defter xmlns:edefter=\"http://www.edefter.gov.tr\" xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\""
                + " xmlns:xades=\"http://uri.etsi.org/01903/v1.3.2#\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                + " xsi:schemaLocation=\"http://www.edefter.gov.tr ../xsd/edefter.xsd\">");
        sb.append("<xbrli:xbrl xmlns:gl-bus=\"http://www.xbrl.org/int/gl/bus/2006-10-25\" xmlns:gl-cor=\"http://www.xbrl.org/int/gl/cor/2006-10-25\""
                + " xmlns:gl-plt=\"http://www.xbrl.org/int/gl/plt/2006-10-25\" xmlns:iso4217=\"http://www.xbrl.org/2003/iso4217\""
                + " xmlns:iso639=\"http://www.xbrl.org/2005/iso639\" xmlns:link=\"http://www.xbrl.org/2003/linkbase\""
                + " xmlns:xbrli=\"http://www.xbrl.org/2003/instance\" xmlns:xlink=\"http://www.w3.org/1999/xlink\""
                + " xsi:schemaLocation=\"http://www.xbrl.org/int/gl/plt/2006-10-25 ../xsd/2006-10-25/plt/case-c-b/gl-plt-2006-10-25.xsd\">");
        sb.append("<link:schemaRef xlink:href=\"../xsd/2006-10-25/plt/case-c-b/gl-plt-2006-10-25.xsd\" xlink:type=\"simple\"/>");
        sb.append("<xbrli:context id=\"").append(ctxId).append("\"><xbrli:entity><xbrli:identifier scheme=\"http://www.gib.gov.tr\">")
                .append(esc(c.getTaxNumber())).append("</xbrli:identifier></xbrli:entity><xbrli:period><xbrli:instant>")
                .append(creation).append("</xbrli:instant></xbrli:period></xbrli:context>");
        sb.append("<xbrli:unit id=\"try\"><xbrli:measure>iso4217:TRY</xbrli:measure></xbrli:unit>");
        sb.append("<xbrli:unit id=\"countable\"><xbrli:measure>xbrli:pure</xbrli:measure></xbrli:unit>");
        documentAndEntity(sb, ctx, ctxId, entriesType, uniqueId, period.getStartDate() + " - " + period.getEndDate() + " arası " + c.getName() + " " + title + ".",
                period.getStartDate(), period.getEndDate(), creation);
    }

    /** documentInfo + entityInformation (mükellef/mali müşavir): Y, K, DR ve Envanter dosyalarında ortak GİB XBRL-GL bloğu. */
    public void documentAndEntity(StringBuilder sb, Ctx ctx, String ctxId, String entriesType, String uniqueId, String comment,
            LocalDate start, LocalDate end, LocalDate creation) {
        Company c = ctx.company();
        sb.append("<gl-cor:accountingEntries><gl-cor:documentInfo>");
        el(sb, "gl-cor:entriesType", entriesType, ctxId);
        el(sb, "gl-cor:uniqueID", uniqueId, ctxId);
        el(sb, "gl-cor:language", "iso639:tr", ctxId);
        el(sb, "gl-cor:creationDate", creation, ctxId);
        el(sb, "gl-bus:creator", c.getName(), ctxId);
        el(sb, "gl-cor:entriesComment", comment, ctxId);
        el(sb, "gl-cor:periodCoveredStart", start, ctxId);
        el(sb, "gl-cor:periodCoveredEnd", end, ctxId);
        el(sb, "gl-bus:sourceApplication", c.getTaxNumber() + "##Gelir İdaresi Başkanlığı##" + SOFTWARE_NAME + "##" + SOFTWARE_VERSION, ctxId);
        sb.append("</gl-cor:documentInfo><gl-cor:entityInformation>");
        sb.append("<gl-bus:entityPhoneNumber>");
        el(sb, "gl-bus:phoneNumberDescription", "main", ctxId);
        el(sb, "gl-bus:phoneNumber", c.getPhone(), ctxId);
        sb.append("</gl-bus:entityPhoneNumber>");
        if (c.getFax() != null && !c.getFax().isBlank()) {
            sb.append("<gl-bus:entityFaxNumberStructure>");
            el(sb, "gl-bus:entityFaxNumber", c.getFax(), ctxId);
            sb.append("</gl-bus:entityFaxNumberStructure>");
        }
        sb.append("<gl-bus:entityEmailAddressStructure>");
        el(sb, "gl-bus:entityEmailAddress", c.getEmail(), ctxId);
        sb.append("</gl-bus:entityEmailAddressStructure><gl-bus:organizationIdentifiers>");
        el(sb, "gl-bus:organizationIdentifier", c.getName(), ctxId);
        el(sb, "gl-bus:organizationDescription", c.getTaxNumber().length() == 10 ? "Kurum Unvanı" : "Adı Soyadı", ctxId);
        sb.append("</gl-bus:organizationIdentifiers><gl-bus:organizationAddress>");
        el(sb, "gl-bus:organizationBuildingNumber", c.getBuildingNumber(), ctxId);
        el(sb, "gl-bus:organizationAddressStreet", c.getAddress(), ctxId);
        el(sb, "gl-bus:organizationAddressCity", c.getCity(), ctxId);
        el(sb, "gl-bus:organizationAddressZipOrPostalCode", c.getPostalCode(), ctxId);
        el(sb, "gl-bus:organizationAddressCountry", c.getCountry(), ctxId);
        sb.append("</gl-bus:organizationAddress><gl-bus:entityWebSite>");
        el(sb, "gl-bus:webSiteURL", c.getWebsite(), ctxId);
        sb.append("</gl-bus:entityWebSite>");
        el(sb, "gl-bus:businessDescription", c.getNaceCode(), ctxId);
        el(sb, "gl-bus:fiscalYearStart", ctx.fiscalStart(), ctxId);
        el(sb, "gl-bus:fiscalYearEnd", ctx.fiscalEnd(), ctxId);
        sb.append("<gl-bus:accountantInformation>");
        el(sb, "gl-bus:accountantName", c.getAccountantName(), ctxId);
        if (notBlank(c.getAccountantStreet()) && notBlank(c.getAccountantCity())) {
            sb.append("<gl-bus:accountantAddress>");
            if (notBlank(c.getAccountantBuildingNo())) {
                el(sb, "gl-bus:accountantBuildingNumber", c.getAccountantBuildingNo(), ctxId);
            }
            el(sb, "gl-bus:accountantStreet", c.getAccountantStreet(), ctxId);
            el(sb, "gl-bus:accountantCity", c.getAccountantCity(), ctxId);
            if (notBlank(c.getAccountantCountry())) {
                el(sb, "gl-bus:accountantCountry", c.getAccountantCountry(), ctxId);
            }
            if (notBlank(c.getAccountantZip())) {
                el(sb, "gl-bus:accountantZipOrPostalCode", c.getAccountantZip(), ctxId);
            }
            sb.append("</gl-bus:accountantAddress>");
        }
        el(sb, "gl-bus:accountantEngagementTypeDescription", c.getAccountantEngagement(), ctxId);
        if (notBlank(c.getAccountantPhone()) || notBlank(c.getAccountantEmail())) {
            sb.append("<gl-bus:accountantContactInformation>");
            if (notBlank(c.getAccountantPhone())) {
                sb.append("<gl-bus:accountantContactPhone>");
                el(sb, "gl-bus:accountantContactPhoneNumberDescription", "bookkeeper", ctxId);
                el(sb, "gl-bus:accountantContactPhoneNumber", c.getAccountantPhone(), ctxId);
                sb.append("</gl-bus:accountantContactPhone>");
            }
            if (notBlank(c.getAccountantEmail())) {
                sb.append("<gl-bus:accountantContactEmail>");
                el(sb, "gl-bus:accountantContactEmailAddress", c.getAccountantEmail(), ctxId);
                sb.append("</gl-bus:accountantContactEmail>");
            }
            sb.append("</gl-bus:accountantContactInformation>");
        }
        sb.append("</gl-bus:accountantInformation></gl-cor:entityInformation>");
    }

    private void footer(StringBuilder sb) {
        sb.append("</gl-cor:accountingEntries></xbrli:xbrl><HashValue/></edefter:defter>\n");
    }

    private void detail(StringBuilder sb, Ctx ctx, JournalEntryLine l, LocalDate postingDate, String entryNo, long entryCounter,
            long lineNumber, String ctxId) {
        boolean debit = amountOf(l, true).signum() > 0;
        BigDecimal amount = amountOf(l, debit);
        String code = l.getAccountCode();
        int dot = code.indexOf('.');
        String main = dot < 0 ? code : code.substring(0, dot);
        sb.append("<gl-cor:entryDetail>");
        el(sb, "gl-cor:lineNumber", lineNumber, ctxId);
        counter(sb, "gl-cor:lineNumberCounter", entryCounter, ctxId);
        sb.append("<gl-cor:account>");
        el(sb, "gl-cor:accountMainID", main, ctxId);
        el(sb, "gl-cor:accountMainDescription", nameOf(ctx, main, code), ctxId);
        if (dot >= 0) {
            sb.append("<gl-cor:accountSub>");
            el(sb, "gl-cor:accountSubDescription", nameOf(ctx, code, code), ctxId);
            el(sb, "gl-cor:accountSubID", code, ctxId);
            sb.append("</gl-cor:accountSub>");
        }
        sb.append("</gl-cor:account>");
        money(sb, "gl-cor:amount", amount, ctxId);
        el(sb, "gl-cor:debitCreditCode", debit ? "D" : "C", ctxId);
        el(sb, "gl-cor:postingDate", postingDate, ctxId);
        boolean hasDocument = hasDocument(l);
        if (hasDocument) {
            documentTypeAndNumber(sb, l, ctxId);
        }
        el(sb, "gl-cor:documentReference", entryNo, ctxId);
        if (hasDocument) {
            el(sb, "gl-cor:documentDate", l.getDocumentDate(), ctxId);
        }
        if (l.getDescription() != null && !l.getDescription().isBlank()) {
            el(sb, "gl-cor:detailComment", l.getDescription(), ctxId);
        }
        sb.append("</gl-cor:entryDetail>");
    }

    /** Belge bilgisi yalnızca tür + numara + tarih birlikte varsa yazılır (Schematron: bu üçü birbirine bağlı). */
    private static boolean hasDocument(JournalEntryLine l) {
        return l.getDocumentType() != null && notBlank(l.getDocumentNumber()) && l.getDocumentDate() != null;
    }

    private void documentTypeAndNumber(StringBuilder sb, JournalEntryLine l, String ctxId) {
        JournalDocumentType t = l.getDocumentType();
        String type = switch (t) {
            case FATURA -> "invoice";
            case CEK -> "check";
            default -> "other";
        };
        el(sb, "gl-cor:documentType", type, ctxId);
        if ("other".equals(type)) {
            el(sb, "gl-cor:documentTypeDescription", switch (t) {
                case MAKBUZ -> "Makbuz";
                case DEKONT -> "Dekont";
                case Z_RAPORU -> "Z Raporu";
                default -> "Diğer";
            }, ctxId);
        }
        el(sb, "gl-cor:documentNumber", l.getDocumentNumber(), ctxId);
    }

    // ───────────────────────────── yardımcılar ─────────────────────────────

    private static String nameOf(Ctx ctx, String code, String fallback) {
        String n = ctx.accountNames() == null ? null : ctx.accountNames().get(code);
        return n == null || n.isBlank() ? fallback : n;
    }

    private static String enteredBy(Ctx ctx, JournalEntry e) {
        String n = e.getCreatedBy() == null || ctx.userName() == null ? null : ctx.userName().apply(e.getCreatedBy());
        return n == null || n.trim().length() < 2 ? "Sistem Kullanıcısı" : n.trim();
    }

    /** Yevmiye madde numarası (6 hane sıfır dolgulu); numaralandırılmamışsa fiş numarası. */
    private static String entryNumber(JournalEntry e) {
        return e.getEdefterJournalNumber() == null ? String.valueOf(e.getEntryNumber()) : String.format("%06d", e.getEdefterJournalNumber());
    }

    /** Tutarı sıfır olmayan satırlar, dosya sırasında. */
    private List<JournalEntryLine> payableLines(JournalEntry e) {
        return e.getLines().stream()
                .filter(l -> amountOf(l, true).signum() > 0 || amountOf(l, false).signum() > 0)
                .sorted(Comparator.comparing(l -> l.getEdefterLineNumber() == null
                        ? (l.getId() == null ? Long.MAX_VALUE : l.getId()) : l.getEdefterLineNumber()))
                .toList();
    }

    private static long lineNo(JournalEntryLine l) {
        return l.getEdefterLineNumber() == null ? (l.getId() == null ? 0L : l.getId()) : l.getEdefterLineNumber();
    }

    /** Madde sırası: tüm dönemdeki 1..N sıra numarası (parçalar arasında müteselsil). */
    private static Map<JournalEntry, Long> ordinals(List<JournalEntry> entries) {
        Map<JournalEntry, Long> m = new LinkedHashMap<>();
        long i = 1;
        for (JournalEntry e : entries) {
            m.put(e, i++);
        }
        return m;
    }

    private static BigDecimal amountOf(JournalEntryLine l, boolean debit) {
        return (debit ? nz(l.getDebit()) : nz(l.getCredit())).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal sum(List<JournalEntryLine> lines, boolean debit) {
        return lines.stream().map(l -> amountOf(l, debit)).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<List<JournalEntry>> chunk(List<JournalEntry> entries, long maxLines, long maxBytes) {
        if (entries.isEmpty()) {
            return List.of(List.of());
        }
        List<List<JournalEntry>> out = new ArrayList<>();
        List<JournalEntry> current = new ArrayList<>();
        long curLines = 0;
        long curBytes = 4096; // başlık payı
        for (JournalEntry e : entries) {
            long lines = e.getLines().size();
            long bytes = 400L + lines * 900L;
            boolean overLines = maxLines > 0 && !current.isEmpty() && curLines + lines > maxLines;
            boolean overBytes = maxBytes > 0 && !current.isEmpty() && curBytes + bytes > maxBytes;
            if (overLines || overBytes) {
                out.add(current);
                current = new ArrayList<>();
                curLines = 0;
                curBytes = 4096;
            }
            current.add(e);
            curLines += lines;
            curBytes += bytes;
        }
        out.add(current);
        return out;
    }

    private static void el(StringBuilder sb, String tag, Object value) {
        el(sb, tag, value, "journal_context");
    }

    private static void el(StringBuilder sb, String tag, Object value, String ctxId) {
        sb.append('<').append(tag).append(" contextRef=\"").append(ctxId).append("\">").append(esc(String.valueOf(value)))
                .append("</").append(tag).append('>');
    }

    private static void money(StringBuilder sb, String tag, BigDecimal v) {
        money(sb, tag, v, "journal_context");
    }

    private static void money(StringBuilder sb, String tag, BigDecimal v, String ctxId) {
        sb.append('<').append(tag).append(" contextRef=\"").append(ctxId).append("\" decimals=\"INF\" unitRef=\"try\">")
                .append(v.setScale(2, RoundingMode.HALF_UP).toPlainString()).append("</").append(tag).append('>');
    }

    private static void counter(StringBuilder sb, String tag, long n) {
        counter(sb, tag, n, "journal_context");
    }

    private static void counter(StringBuilder sb, String tag, long n, String ctxId) {
        sb.append('<').append(tag).append(" contextRef=\"").append(ctxId).append("\" decimals=\"INF\" unitRef=\"countable\">")
                .append(n).append("</").append(tag).append('>');
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
