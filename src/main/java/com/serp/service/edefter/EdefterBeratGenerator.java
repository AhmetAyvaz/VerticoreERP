package com.serp.service.edefter;

import com.serp.domain.company.Company;
import com.serp.domain.edefter.EdefterArtifact;
import com.serp.domain.edefter.EdefterPeriod;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 6 - spec §23. Berat üreteci. Berat, e-Defter XML'inin ÖZETİDİR:
 * mükellef kimliği + dönem + defter tipi + parça no + <b>XML'in hash'i</b>. GİB'e (FAZ 8)
 * imzalı berat gönderilir.
 *
 * <p><b>KRİTİK (spec §24):</b> berat'ta taşınan {@code sourceXmlHash} bir SHA-256 hash'tir -
 * elektronik imza / Mali Mühür DEĞİLDİR. İmzalama {@code SignerProvider} işidir (FAZ 7).
 * Deterministik: zaman damgası / UUID YOKTUR.
 */
@Component
public class EdefterBeratGenerator {

    public static final String BERAT_VERSION = "verticore-edefter-berat/1.0.0";
    private static final String NS = "urn:verticore:edefter:berat:1.0";

    /** @return berat XML metni (hash'i çağıran {@code EdefterCryptoService} ile hesaplar). */
    public String generateBerat(Company company, EdefterPeriod period, EdefterArtifact sourceXml) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<berat:berat xmlns:berat=\"").append(NS).append("\" version=\"").append(BERAT_VERSION).append("\">\n");
        sb.append("  <taxpayer identifier=\"").append(esc(company == null ? "" : company.getTaxNumber()))
                .append("\" name=\"").append(esc(company == null ? "" : company.getName())).append("\"/>\n");
        sb.append("  <book type=\"").append(sourceXml.getBookType() == null ? "" : sourceXml.getBookType().name())
                .append("\" part=\"").append(sourceXml.getPartNumber()).append("\"/>\n");
        sb.append("  <period year=\"").append(period.getPeriodYear())
                .append("\" month=\"").append(period.getPeriodMonth())
                .append("\" start=\"").append(period.getStartDate())
                .append("\" end=\"").append(period.getEndDate()).append("\"/>\n");
        sb.append("  <sourceArtifact fileName=\"").append(esc(sourceXml.getFileName()))
                .append("\" size=\"").append(sourceXml.getFileSize())
                .append("\" hashAlgorithm=\"SHA-256\" hash=\"").append(sourceXml.getSha256Hash()).append("\"/>\n");
        sb.append("  <technical generatorVersion=\"").append(esc(sourceXml.getGeneratorVersion()))
                .append("\" technicalRuleVersion=\"").append(esc(sourceXml.getTechnicalVersion())).append("\"/>\n");
        sb.append("  <note>Bu berat kaynak XML'in SHA-256 ÖZETİDİR; elektronik imza/Mali Mühür ayrıca uygulanır (FAZ 7).</note>\n");
        sb.append("</berat:berat>\n");
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
