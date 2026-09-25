package com.serp.service.edefter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * GİB Envanter Defteri (E) ve Envanter Beratı (EB): belirli bir tarihteki bilanço hesaplarının (1-5. sınıf) net bakiyeleri.
 * Her ana hesap için bir {@code entryHeader}; alt hesaplar ayrı {@code entryDetail}. Tutar = |net bakiye| (&gt; 0); yönü hesabın
 * doğası belirler (aktif/pasif), bu yüzden {@code debitCreditCode} yazılmaz. İmzasızdır ("nosign"); imza {@link EdefterXadesSigner}.
 */
@Component
public class EdefterEnvanterGenerator {

    private static final String CTX = "assets_context";
    private final EdefterXmlGenerator base;

    public EdefterEnvanterGenerator(EdefterXmlGenerator base) {
        this.base = base;
    }

    /** @param balances hesap kodu → net bakiye (borç−alacak), tarih itibarıyla */
    public String generateDefter(EdefterXmlGenerator.Ctx ctx, LocalDate asOf, Map<String, BigDecimal> balances) {
        EdefterXmlGenerator.requireEntityProfile(ctx.company());
        Map<String, Map<String, BigDecimal>> byMain = new TreeMap<>();
        balances.forEach((code, net) -> {
            BigDecimal amount = net == null ? BigDecimal.ZERO : net.abs().setScale(2, RoundingMode.HALF_UP);
            if (code == null || code.length() < 3 || "12345".indexOf(code.charAt(0)) < 0 || amount.signum() == 0) {
                return;
            }
            int dot = code.indexOf('.');
            byMain.computeIfAbsent(dot < 0 ? code : code.substring(0, dot), k -> new TreeMap<>()).put(code, amount);
        });
        String uniqueId = String.format("ENV%d%02d%06d", asOf.getYear(), asOf.getMonthValue(), 1);
        LocalDate creation = LocalDate.now().isBefore(asOf) ? asOf : LocalDate.now();
        String by = "SERP";
        StringBuilder sb = new StringBuilder(8192);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<envanter:defter xmlns:envanter=\"http://www.edefter.gov.tr\" xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\""
                + " xmlns:xades=\"http://uri.etsi.org/01903/v1.3.2#\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                + " xsi:schemaLocation=\"http://www.edefter.gov.tr ../xsd/edefter.xsd\">");
        header(sb, ctx.company().getTaxNumber(), asOf, null, 0, null);
        base.documentAndEntity(sb, ctx, CTX, "assets", uniqueId,
                asOf + " tarihi itibarıyla " + ctx.company().getName() + " Envanter Defteri.", asOf, asOf, creation);
        int header = 0;
        int line = 1;
        for (Map.Entry<String, Map<String, BigDecimal>> main : byMain.entrySet()) {
            header++;
            sb.append("<gl-cor:entryHeader>");
            el(sb, "gl-cor:enteredBy", by);
            el(sb, "gl-cor:enteredDate", asOf);
            el(sb, "gl-cor:entryNumber", String.format("%04d", header));
            el(sb, "gl-cor:entryComment", "Envanter kaydı " + main.getKey());
            counter(sb, "gl-cor:entryNumberCounter", header);
            for (Map.Entry<String, BigDecimal> d : main.getValue().entrySet()) {
                sb.append("<gl-cor:entryDetail>");
                el(sb, "gl-cor:lineNumber", line++);
                counter(sb, "gl-cor:lineNumberCounter", header);
                sb.append("<gl-cor:account>");
                el(sb, "gl-cor:accountMainID", main.getKey());
                el(sb, "gl-cor:accountMainDescription", name(ctx, main.getKey()));
                if (!d.getKey().equals(main.getKey())) {
                    sb.append("<gl-cor:accountSub>");
                    el(sb, "gl-cor:accountSubDescription", name(ctx, d.getKey()));
                    el(sb, "gl-cor:accountSubID", d.getKey());
                    sb.append("</gl-cor:accountSub>");
                }
                sb.append("</gl-cor:account><gl-cor:amount contextRef=\"" + CTX + "\" decimals=\"INF\" unitRef=\"try\">")
                        .append(d.getValue().toPlainString()).append("</gl-cor:amount></gl-cor:entryDetail>");
            }
            sb.append("</gl-cor:entryHeader>");
        }
        sb.append("</gl-cor:accountingEntries></xbrli:xbrl><HashValue/></envanter:defter>\n");
        return sb.toString();
    }

    /** Envanter beratı (nosign): defterin belge/mükellef bilgisi aynen alınır; kayıt satırı içermez. */
    public String generateBerat(String defterXml, long sizeBytes) {
        int infoStart = defterXml.indexOf("<gl-cor:documentInfo>");
        int infoEnd = defterXml.indexOf("</gl-cor:entityInformation>") + "</gl-cor:entityInformation>".length();
        String info = defterXml.substring(infoStart, infoEnd).replace("Envanter Defteri.</gl-cor:entriesComment>", "Envanter Defteri Beratı.</gl-cor:entriesComment>");
        String vkn = between(defterXml, "<xbrli:identifier scheme=\"http://www.gib.gov.tr\">", "</xbrli:identifier>");
        String instant = between(defterXml, "<xbrli:instant>", "</xbrli:instant>");
        int entries = defterXml.split("<gl-cor:entryHeader>", -1).length - 1;
        String uuid = UUID.nameUUIDFromBytes((vkn + instant + defterXml.hashCode() + sizeBytes).getBytes(StandardCharsets.UTF_8)).toString();
        BigDecimal mb = BigDecimal.valueOf(sizeBytes).divide(BigDecimal.valueOf(1024L * 1024L), 2, RoundingMode.HALF_UP);
        StringBuilder sb = new StringBuilder(4096);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<envanter:berat xmlns:envanter=\"http://www.edefter.gov.tr\" xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\""
                + " xmlns:xades=\"http://uri.etsi.org/01903/v1.3.2#\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                + " xsi:schemaLocation=\"http://www.edefter.gov.tr ../xsd/edefter.xsd\">");
        header(sb, vkn, LocalDate.parse(instant), uuid, entries, mb);
        sb.append("<gl-cor:accountingEntries>").append(info).append("</gl-cor:accountingEntries></xbrli:xbrl></envanter:berat>\n");
        return sb.toString();
    }

    /** xbrl açılışı, context (berat için segment: kayıt sayısı, UUID, boyut) ve birimler. */
    private static void header(StringBuilder sb, String vkn, LocalDate instant, String uuid, int entries, BigDecimal mb) {
        sb.append("<xbrli:xbrl xmlns:gl-bus=\"http://www.xbrl.org/int/gl/bus/2006-10-25\" xmlns:gl-cor=\"http://www.xbrl.org/int/gl/cor/2006-10-25\""
                + " xmlns:gl-muc=\"http://www.xbrl.org/int/gl/muc/2006-10-25\" xmlns:gl-plt=\"http://www.xbrl.org/int/gl/plt/2006-10-25\""
                + " xmlns:iso4217=\"http://www.xbrl.org/2003/iso4217\" xmlns:iso639=\"http://www.xbrl.org/2005/iso639\""
                + " xmlns:link=\"http://www.xbrl.org/2003/linkbase\" xmlns:xbrli=\"http://www.xbrl.org/2003/instance\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">");
        sb.append("<link:schemaRef xlink:href=\"../xsd/2006-10-25/plt/case-c-b/gl-plt-2006-10-25.xsd\" xlink:type=\"simple\"/>");
        sb.append("<xbrli:context id=\"" + CTX + "\"><xbrli:entity><xbrli:identifier scheme=\"http://www.gib.gov.tr\">").append(vkn).append("</xbrli:identifier>");
        if (uuid != null) {
            sb.append("<xbrli:segment><gl-bus:numberOfEntries contextRef=\"" + CTX + "\" unitRef=\"countable\">").append(entries).append("</gl-bus:numberOfEntries>");
            sb.append("<gl-cor:uniqueID contextRef=\"" + CTX + "\">").append(uuid).append("</gl-cor:uniqueID>");
            sb.append("<gl-bus:measurableQuantity contextRef=\"" + CTX + "\" unitRef=\"countable\">").append(mb.toPlainString()).append("</gl-bus:measurableQuantity></xbrli:segment>");
        }
        sb.append("</xbrli:entity><xbrli:period><xbrli:instant>").append(instant).append("</xbrli:instant></xbrli:period></xbrli:context>");
        sb.append("<xbrli:unit id=\"try\"><xbrli:measure>iso4217:TRY</xbrli:measure></xbrli:unit>");
        sb.append("<xbrli:unit id=\"countable\"><xbrli:measure>xbrli:pure</xbrli:measure></xbrli:unit>");
    }

    private static String name(EdefterXmlGenerator.Ctx ctx, String code) {
        String n = ctx.accountNames() == null ? null : ctx.accountNames().get(code);
        return n == null || n.isBlank() ? code : n;
    }

    private static void el(StringBuilder sb, String tag, Object v) {
        sb.append('<').append(tag).append(" contextRef=\"" + CTX + "\">").append(esc(String.valueOf(v))).append("</").append(tag).append('>');
    }

    private static void counter(StringBuilder sb, String tag, int v) {
        sb.append('<').append(tag).append(" contextRef=\"" + CTX + "\" decimals=\"INF\" unitRef=\"countable\">").append(v).append("</").append(tag).append('>');
    }

    private static String between(String s, String start, String end) {
        int i = s.indexOf(start) + start.length();
        return s.substring(i, s.indexOf(end, i));
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
