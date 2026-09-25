package com.serp.service.edefter;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.edefter.EdefterPeriod;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * GİB Defter Raporu (DR, "berat"in mizan raporu): dönemin ana hesap bazında mizanı. Her ana hesap için tam bir borç (D) ve
 * bir alacak (C) satırı: dönem toplamı ({@code period_change}) ve o tarafa yazılan yevmiye satırı sayısı
 * ({@code documentApplyToNumber}). Ay için TEK rapor üretilir (çok parçalı defterde son parçadan sonra).
 * İmzasızdır ("nosign"); imza {@link EdefterXadesSigner#signRapor} ile eklenir. Üretim deterministiktir (UUID içerikten türer).
 */
@Component
public class EdefterDefterRaporuGenerator {

    private final EdefterXmlGenerator base;

    public EdefterDefterRaporuGenerator(EdefterXmlGenerator base) {
        this.base = base;
    }

    public String generate(EdefterXmlGenerator.Ctx ctx, EdefterPeriod period, List<JournalEntry> entries) {
        EdefterXmlGenerator.requireEntityProfile(ctx.company());
        // ana hesap → {borç toplamı, alacak toplamı, borç satır sayısı, alacak satır sayısı}
        Map<String, BigDecimal[]> byMain = new TreeMap<>();
        for (JournalEntry e : entries) {
            for (JournalEntryLine l : e.getLines()) {
                String code = l.getAccountCode();
                if (code == null || code.length() < 3) {
                    continue;
                }
                BigDecimal d = nz(l.getDebit()).setScale(2, RoundingMode.HALF_UP);
                BigDecimal c = nz(l.getCredit()).setScale(2, RoundingMode.HALF_UP);
                if (d.signum() <= 0 && c.signum() <= 0) {
                    continue;
                }
                BigDecimal[] t = byMain.computeIfAbsent(code.substring(0, 3),
                        k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
                t[0] = t[0].add(d);
                t[1] = t[1].add(c);
                if (d.signum() > 0) {
                    t[2] = t[2].add(BigDecimal.ONE);
                }
                if (c.signum() > 0) {
                    t[3] = t[3].add(BigDecimal.ONE);
                }
            }
        }
        String ctxId = "now";
        LocalDate creation = LocalDate.now().isBefore(period.getEndDate()) ? period.getEndDate() : LocalDate.now();
        String uniqueId = "EDR" + String.format("%d%02d%06d", period.getPeriodYear(), period.getPeriodMonth(), 1);
        StringBuilder detail = new StringBuilder();
        int line = 1;
        for (Map.Entry<String, BigDecimal[]> e : byMain.entrySet()) {
            String name = ctx.accountNames() == null ? null : ctx.accountNames().get(e.getKey());
            for (int side = 0; side < 2; side++) {
                detail.append("<gl-cor:entryDetail><gl-cor:lineNumber contextRef=\"now\">").append(line++).append("</gl-cor:lineNumber>");
                detail.append("<gl-cor:account><gl-cor:accountMainID contextRef=\"now\">").append(e.getKey()).append("</gl-cor:accountMainID>");
                detail.append("<gl-cor:accountMainDescription contextRef=\"now\">").append(esc(name == null || name.isBlank() ? e.getKey() : name))
                        .append("</gl-cor:accountMainDescription></gl-cor:account>");
                detail.append("<gl-cor:amount contextRef=\"now\" decimals=\"INF\" unitRef=\"try\">")
                        .append(e.getValue()[side].setScale(2, RoundingMode.HALF_UP).toPlainString()).append("</gl-cor:amount>");
                detail.append("<gl-cor:debitCreditCode contextRef=\"now\">").append(side == 0 ? "D" : "C").append("</gl-cor:debitCreditCode>");
                detail.append("<gl-cor:documentApplyToNumber contextRef=\"now\">").append(e.getValue()[2 + side].toBigInteger())
                        .append("</gl-cor:documentApplyToNumber>");
                detail.append("<gl-cor:xbrlInfo><gl-cor:xbrlInclude contextRef=\"now\">period_change</gl-cor:xbrlInclude></gl-cor:xbrlInfo>");
                detail.append("</gl-cor:entryDetail>");
            }
        }
        String uuid = UUID.nameUUIDFromBytes((uniqueId + ctx.company().getTaxNumber() + detail.length() + detail.hashCode())
                .getBytes(StandardCharsets.UTF_8)).toString();

        StringBuilder sb = new StringBuilder(8192);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<edefter:defterraporu xmlns:edefter=\"http://www.edefter.gov.tr\" xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\""
                + " xmlns:xades=\"http://uri.etsi.org/01903/v1.3.2#\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                + " xsi:schemaLocation=\"http://www.edefter.gov.tr ../xsd/edefter.xsd\">");
        sb.append("<xbrli:xbrl xmlns:gl-bus=\"http://www.xbrl.org/int/gl/bus/2006-10-25\" xmlns:gl-cor=\"http://www.xbrl.org/int/gl/cor/2006-10-25\""
                + " xmlns:gl-plt=\"http://www.xbrl.org/int/gl/plt/2006-10-25\" xmlns:iso4217=\"http://www.xbrl.org/2003/iso4217\""
                + " xmlns:iso639=\"http://www.xbrl.org/2005/iso639\" xmlns:link=\"http://www.xbrl.org/2003/linkbase\""
                + " xmlns:xbrli=\"http://www.xbrl.org/2003/instance\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">");
        sb.append("<link:schemaRef xlink:href=\"../xsd/2006-10-25/plt/case-c-b/gl-plt-2006-10-25.xsd\" xlink:type=\"simple\"/>");
        sb.append("<xbrli:context id=\"now\"><xbrli:entity><xbrli:identifier scheme=\"http://www.gib.gov.tr\">").append(esc(ctx.company().getTaxNumber()))
                .append("</xbrli:identifier><xbrli:segment><gl-cor:uniqueID contextRef=\"now\">").append(uuid)
                .append("</gl-cor:uniqueID></xbrli:segment></xbrli:entity><xbrli:period><xbrli:instant>").append(creation).append("</xbrli:instant></xbrli:period></xbrli:context>");
        sb.append("<xbrli:unit id=\"try\"><xbrli:measure>iso4217:TRY</xbrli:measure></xbrli:unit>");
        sb.append("<xbrli:unit id=\"countable\"><xbrli:measure>xbrli:pure</xbrli:measure></xbrli:unit>");
        base.documentAndEntity(sb, ctx, ctxId, "trialbalance", uniqueId,
                period.getStartDate() + " - " + period.getEndDate() + " arası " + ctx.company().getName() + " Berat (Defter Raporu).",
                period.getStartDate(), period.getEndDate(), creation);
        sb.append("<gl-cor:entryHeader><gl-cor:qualifierEntry contextRef=\"now\">standard</gl-cor:qualifierEntry>").append(detail).append("</gl-cor:entryHeader>");
        sb.append("</gl-cor:accountingEntries></xbrli:xbrl></edefter:defterraporu>\n");
        return sb.toString();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
