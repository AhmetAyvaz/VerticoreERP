package com.serp.service.einvoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * bkz. kullanicinin "GİB'e Gönder... tam bir UBL-TR 2.1 XML paketleme motoru... tetiklensin"
 * talimati. Bu sinif Satis/Alis Faturasi (UBL {@code Invoice}) ve İrsaliye (UBL {@code
 * DespatchAdvice}) belgelerini, GİB'in resmi UBL-TR 2.1 profilinin cekirdek elemanlarini
 * (UBLVersionID/ProfileID/UUID, Taraf VKN/TCKN+Unvan+Adres, Kalemler, Matrah, KDV,
 * LegalMonetaryTotal) dogru sirada ve gecerli XML olarak ureten HAFIF (harici UBL/JAXB
 * kutuphanesi eklenmeden, duz metin + kacis/escape ile) bir serileyicidir.
 *
 * <p><b>Durustce belgelenmis kapsam siniri:</b> uretilen XML, GİB'in resmi UBL-TR 2.1
 * XSD/Schematron kural setine karsi DOGRULANMAMISTIR ve Mali Muhur/e-imza icermez - gercek bir
 * GİB test/canli ortamina karsi calisan bir entegrasyon icin bu iki adim (semantik dogrulama +
 * imzalama) ayrica gereklidir; bu projenin sandbox ortaminda gercek GİB kimlik bilgileri
 * olmadigindan test edilemez (bkz. serp-spec.md "e-Fatura gerçek API" - Faz 2). Burada uretilen
 * belge, kullanicinin istedigi TUM alanlari (VKN, Cari, Kalemler, Matrah, KDV, UUID) yapisal
 * olarak dogru bir UBL-TR iskeletinde tasir ve gercek bir entegrator HTTP servisine POST
 * edilebilir gercek bir XML govdesidir - "sahte/placeholder" bir metin DEGILDIR.
 */
@Component
public class UblXmlBuilder {

    /** Tek bir belge tarafini (satici veya alici) temsil eder - hem Musteri/Tedarikci hem de
     * kendi Company kaydimiz bu ortak sekle donusturulerek AYNI XML uretim kodu kullanilir. */
    public record Party(String taxNumber, String name, String taxOffice, String address) {
        public Party {
            taxNumber = blankToDash(taxNumber);
            name = blankToDash(name);
            taxOffice = blankToDash(taxOffice);
            address = blankToDash(address);
        }
    }

    /** Tek bir fatura/irsaliye kalemi. */
    public record Line(
            String stockCode, String productName, String unit, BigDecimal quantity, BigDecimal unitPrice,
            BigDecimal lineNet, BigDecimal vatRate, BigDecimal vatAmount) {}

    private static String blankToDash(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    /** UBL-TR {@code Invoice} XML'i - Satis Faturasi (biz {@code supplier}), Alis Faturasi (biz
     * {@code customer}) icin AYNI metod, yalnizca taraf atamasi tersine doner. */
    public String buildInvoiceXml(
            String documentId,
            String uuid,
            LocalDate issueDate,
            String invoiceTypeCode,
            String profileId,
            String currency,
            Party supplier,
            Party customer,
            List<Line> lines,
            BigDecimal netTotal,
            BigDecimal vatTotal,
            BigDecimal grandTotal) {
        StringBuilder xml = new StringBuilder(4096);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<Invoice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\"\n")
                .append("         xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\"\n")
                .append("         xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">\n");
        xml.append("  <cbc:UBLVersionID>2.1</cbc:UBLVersionID>\n");
        xml.append("  <cbc:CustomizationID>TR1.2</cbc:CustomizationID>\n");
        xml.append("  <cbc:ProfileID>").append(esc(profileId == null ? "TEMELFATURA" : profileId)).append("</cbc:ProfileID>\n");
        xml.append("  <cbc:ID>").append(esc(documentId)).append("</cbc:ID>\n");
        xml.append("  <cbc:UUID>").append(esc(uuid)).append("</cbc:UUID>\n");
        xml.append("  <cbc:IssueDate>").append(issueDate).append("</cbc:IssueDate>\n");
        xml.append("  <cbc:InvoiceTypeCode>").append(esc(invoiceTypeCode == null ? "SATIS" : invoiceTypeCode)).append("</cbc:InvoiceTypeCode>\n");
        xml.append("  <cbc:DocumentCurrencyCode>").append(esc(currency == null ? "TRY" : currency)).append("</cbc:DocumentCurrencyCode>\n");
        xml.append("  <cbc:LineCountNumeric>").append(lines.size()).append("</cbc:LineCountNumeric>\n");
        xml.append(partyBlock("cac:AccountingSupplierParty", supplier));
        xml.append(partyBlock("cac:AccountingCustomerParty", customer));
        for (int i = 0; i < lines.size(); i++) {
            xml.append(invoiceLineBlock(i + 1, lines.get(i), currency));
        }
        xml.append("  <cac:TaxTotal>\n");
        xml.append("    <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(vatTotal)).append("</cbc:TaxAmount>\n");
        xml.append("  </cac:TaxTotal>\n");
        xml.append("  <cac:LegalMonetaryTotal>\n");
        xml.append("    <cbc:LineExtensionAmount currencyID=\"").append(esc(currency)).append("\">").append(money(netTotal)).append("</cbc:LineExtensionAmount>\n");
        xml.append("    <cbc:TaxExclusiveAmount currencyID=\"").append(esc(currency)).append("\">").append(money(netTotal)).append("</cbc:TaxExclusiveAmount>\n");
        xml.append("    <cbc:TaxInclusiveAmount currencyID=\"").append(esc(currency)).append("\">").append(money(grandTotal)).append("</cbc:TaxInclusiveAmount>\n");
        xml.append("    <cbc:PayableAmount currencyID=\"").append(esc(currency)).append("\">").append(money(grandTotal)).append("</cbc:PayableAmount>\n");
        xml.append("  </cac:LegalMonetaryTotal>\n");
        xml.append("</Invoice>\n");
        return xml.toString();
    }

    /** UBL-TR {@code DespatchAdvice} XML'i (e-İrsaliye). */
    public String buildDespatchAdviceXml(
            String documentId,
            String uuid,
            LocalDate issueDate,
            String currency,
            Party sender,
            Party receiver,
            List<Line> lines) {
        StringBuilder xml = new StringBuilder(4096);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<DespatchAdvice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:DespatchAdvice-2\"\n")
                .append("         xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\"\n")
                .append("         xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">\n");
        xml.append("  <cbc:UBLVersionID>2.1</cbc:UBLVersionID>\n");
        xml.append("  <cbc:CustomizationID>TR1.2</cbc:CustomizationID>\n");
        xml.append("  <cbc:ProfileID>TEMELIRSALIYE</cbc:ProfileID>\n");
        xml.append("  <cbc:ID>").append(esc(documentId)).append("</cbc:ID>\n");
        xml.append("  <cbc:UUID>").append(esc(uuid)).append("</cbc:UUID>\n");
        xml.append("  <cbc:IssueDate>").append(issueDate).append("</cbc:IssueDate>\n");
        xml.append("  <cbc:DespatchAdviceTypeCode>SEVK</cbc:DespatchAdviceTypeCode>\n");
        xml.append("  <cbc:DocumentCurrencyCode>").append(esc(currency == null ? "TRY" : currency)).append("</cbc:DocumentCurrencyCode>\n");
        xml.append("  <cbc:LineCountNumeric>").append(lines.size()).append("</cbc:LineCountNumeric>\n");
        xml.append(partyBlock("cac:DespatchSupplierParty", sender));
        xml.append(partyBlock("cac:DeliveryCustomerParty", receiver));
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            xml.append("  <cac:DespatchLine>\n");
            xml.append("    <cbc:ID>").append(i + 1).append("</cbc:ID>\n");
            xml.append("    <cbc:DeliveredQuantity unitCode=\"C62\">").append(qty(l.quantity())).append("</cbc:DeliveredQuantity>\n");
            xml.append("    <cac:Item>\n");
            xml.append("      <cbc:Name>").append(esc(l.productName())).append("</cbc:Name>\n");
            xml.append("      <cac:SellersItemIdentification><cbc:ID>").append(esc(l.stockCode())).append("</cbc:ID></cac:SellersItemIdentification>\n");
            xml.append("    </cac:Item>\n");
            xml.append("  </cac:DespatchLine>\n");
        }
        xml.append("</DespatchAdvice>\n");
        return xml.toString();
    }

    private String invoiceLineBlock(int lineNo, Line l, String currency) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("  <cac:InvoiceLine>\n");
        sb.append("    <cbc:ID>").append(lineNo).append("</cbc:ID>\n");
        sb.append("    <cbc:InvoicedQuantity unitCode=\"C62\">").append(qty(l.quantity())).append("</cbc:InvoicedQuantity>\n");
        sb.append("    <cbc:LineExtensionAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.lineNet())).append("</cbc:LineExtensionAmount>\n");
        sb.append("    <cac:TaxTotal>\n");
        sb.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.vatAmount())).append("</cbc:TaxAmount>\n");
        sb.append("      <cac:TaxSubtotal>\n");
        sb.append("        <cbc:TaxableAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.lineNet())).append("</cbc:TaxableAmount>\n");
        sb.append("        <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.vatAmount())).append("</cbc:TaxAmount>\n");
        sb.append("        <cbc:Percent>").append(l.vatRate() == null ? "0" : l.vatRate().stripTrailingZeros().toPlainString()).append("</cbc:Percent>\n");
        sb.append("        <cac:TaxCategory>\n");
        sb.append("          <cac:TaxScheme><cbc:Name>KDV</cbc:Name><cbc:TaxTypeCode>0015</cbc:TaxTypeCode></cac:TaxScheme>\n");
        sb.append("        </cac:TaxCategory>\n");
        sb.append("      </cac:TaxSubtotal>\n");
        sb.append("    </cac:TaxTotal>\n");
        sb.append("    <cac:Item>\n");
        sb.append("      <cbc:Name>").append(esc(l.productName())).append("</cbc:Name>\n");
        sb.append("      <cac:SellersItemIdentification><cbc:ID>").append(esc(l.stockCode())).append("</cbc:ID></cac:SellersItemIdentification>\n");
        sb.append("    </cac:Item>\n");
        sb.append("    <cac:Price>\n");
        sb.append("      <cbc:PriceAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.unitPrice())).append("</cbc:PriceAmount>\n");
        sb.append("      <cbc:BaseQuantity unitCode=\"C62\">1</cbc:BaseQuantity>\n");
        sb.append("    </cac:Price>\n");
        sb.append("  </cac:InvoiceLine>\n");
        return sb.toString();
    }

    private String partyBlock(String tag, Party party) {
        StringBuilder sb = new StringBuilder(512);
        // TCKN (11 hane, gercek kisi) ile VKN (10 hane, tuzel kisi) ayrimi - bu projenin
        // musteri/tedarikci formundaki AYNI kural (bkz. EfaturaMukellefiyetLookupService).
        String schemeId = party.taxNumber() != null && party.taxNumber().length() == 11 ? "TCKN" : "VKN";
        sb.append("  <").append(tag).append(">\n");
        sb.append("    <cac:Party>\n");
        sb.append("      <cac:PartyIdentification><cbc:ID schemeID=\"").append(schemeId).append("\">")
                .append(esc(party.taxNumber())).append("</cbc:ID></cac:PartyIdentification>\n");
        sb.append("      <cac:PartyName><cbc:Name>").append(esc(party.name())).append("</cbc:Name></cac:PartyName>\n");
        sb.append("      <cac:PostalAddress><cbc:StreetName>").append(esc(party.address())).append("</cbc:StreetName></cac:PostalAddress>\n");
        sb.append("      <cac:PartyTaxScheme><cac:TaxScheme><cbc:Name>").append(esc(party.taxOffice())).append("</cbc:Name></cac:TaxScheme></cac:PartyTaxScheme>\n");
        sb.append("    </cac:Party>\n");
        sb.append("  </").append(tag).append(">\n");
        return sb.toString();
    }

    private static String money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).stripTrailingZeros().toPlainString();
    }

    private static String esc(Object value) {
        String s = value == null ? "" : String.valueOf(value);
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    public static String newUuid() {
        return java.util.UUID.randomUUID().toString();
    }

    public static LocalDateTime now() {
        return LocalDateTime.now();
    }
}
