package com.serp.service.einvoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003] / [TC-VERGI-046] / [TC-VERGI-096] /
 * [TC-VERGI-107]) - UBL-TR 2.1 Satış/Alış Faturası (UBL {@code Invoice}) ve İrsaliye
 * ({@code DespatchAdvice}) serileyicisi.
 *
 * <p>madde 132 ile eklenenler: {@code cac:AllowanceCharge} (kalem/belge iskontosu),
 * {@code cac:WithholdingTaxTotal} + {@code TaxTypeCode} (KDV tevkifatı),
 * {@code cac:TaxCategory/cac:TaxExemptionReasonCode+Reason} (istisna/özel matrah),
 * {@code cac:PaymentMeans} (ödeme şekli), {@code cac:Delivery} (teslimat),
 * {@code cac:AdditionalDocumentReference} (sipariş/irsaliye referansı) ve e-Arşiv
 * {@code InternetSatis} bloğu (opsiyonel).
 *
 * <p><b>Kapsam sınırı:</b> üretilen XML, GİB resmi UBL-TR 2.1 XSD/Schematron kural setine
 * karşı DOĞRULANMAMIŞTIR ve Mali Mühür/e-imza içermez (Faz 2). Yapısal olarak geçerli,
 * entegratöre POST edilebilir gerçek bir XML gövdesidir.
 */
@Component
public class UblXmlBuilder {

    /** bkz. PROGRESS madde 153 - UBL-TR {@code cbc:IssueTime} ZORUNLU (xsd:time). Belge saatini
     * tutan bir alanımız yok; yeniden gönderimde XML'in değişmemesi için deterministik sabit. */
    private static final String ISSUE_TIME = "12:00:00";

    /** Belge tarafı (satıcı/alıcı). {@code postalZone}/{@code phone}/{@code fax}/{@code email}/
     * {@code website} bkz. PROGRESS madde 153 - GİB kabul örneğindeki PostalAddress/PostalZone +
     * cac:Contact + cbc:WebsiteURI için. */
    public record Party(String taxNumber, String name, String taxOffice, String address,
                        String country, String city, String district,
                        String postalZone, String phone, String fax, String email, String website) {
        public Party {
            taxNumber = blankToDash(taxNumber);
            name = blankToDash(name);
            taxOffice = blankToDash(taxOffice);
            address = blankToDash(address);
        }
        /** Geriye uyumlu 4 arg kurucu (adres serbest metin, il/ilçe/iletişim yok). */
        public Party(String taxNumber, String name, String taxOffice, String address) {
            this(taxNumber, name, taxOffice, address, "Türkiye", null, null, null, null, null, null, null);
        }
        /** Geriye uyumlu 7 arg kurucu (il/ilçe var, posta kodu/iletişim yok). */
        public Party(String taxNumber, String name, String taxOffice, String address,
                     String country, String city, String district) {
            this(taxNumber, name, taxOffice, address, country, city, district, null, null, null, null, null);
        }
    }

    /** Fatura kalemi (tevkifat + istisna + iskonto dahil). */
    public record Line(
            String stockCode, String productName, String unit, BigDecimal quantity, BigDecimal unitPrice,
            BigDecimal lineNet, BigDecimal vatRate, BigDecimal vatAmount,
            BigDecimal lineDiscount,
            String withholdingCode, Integer withholdingNumerator, Integer withholdingDenominator,
            BigDecimal withheldVatAmount,
            String taxExemptionReasonCode, String taxExemptionReason,
            String gtipCode, String originCountry) {

        /** Geriye uyumlu 8 arg kurucu (tevkifat/istisna/iskonto yok). */
        public Line(String stockCode, String productName, String unit, BigDecimal quantity,
                    BigDecimal unitPrice, BigDecimal lineNet, BigDecimal vatRate, BigDecimal vatAmount) {
            this(stockCode, productName, unit, quantity, unitPrice, lineNet, vatRate, vatAmount,
                    null, null, null, null, null, null, null, null, null);
        }
    }

    /** e-Arşiv internet satışı bloğu (opsiyonel). */
    public record InternetSales(String webAddress, String paymentMethod, String paymentAgent,
                                LocalDate paymentDate, String carrierName, String carrierTaxNumber,
                                LocalDate shipmentDate) {}

    /** Teslimat bloğu (opsiyonel - Incoterms / taşıyıcı). */
    public record Delivery(String deliveryTerms, String carrierName, String carrierTaxNumber,
                           String vehiclePlate, LocalDate actualDeliveryDate) {}

    /** Tam UBL girdi nesnesi - servisler alanları doldurur. */
    public record InvoiceUbl(
            String documentId, String uuid, LocalDate issueDate,
            String invoiceTypeCode, String profileId, String currency,
            BigDecimal exchangeRate,
            Party supplier, Party customer, List<Line> lines,
            BigDecimal netTotal, BigDecimal vatTotal, BigDecimal grandTotal,
            BigDecimal withholdingTaxTotal, BigDecimal headerDiscount,
            String paymentMeansCode, LocalDate dueDate, String iban,
            Delivery delivery, InternetSales internetSales,
            String orderNumber, LocalDate orderDate, String despatchNumber, LocalDate despatchDate,
            String notes,
            /** bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV/ÖİV + konaklama vergisi. */
            BigDecimal specialTaxTotal, BigDecimal accommodationTaxTotal,
            /** bkz. PROGRESS madde 153 - İADE fatura tiplerinde GİB Şematron ZORUNLU
             * {@code <cac:BillingReference>}: iade edilen orijinal faturanın 16 haneli kanonik
             * GİB seri no'su + düzenlenme tarihi. */
            String returnedInvoiceSerialId, LocalDate returnedInvoiceDate) {

        /** Geriye-uyumlu (madde 135 öncesi) - özel vergisiz + iade referanssız. */
        public InvoiceUbl(
                String documentId, String uuid, LocalDate issueDate,
                String invoiceTypeCode, String profileId, String currency, BigDecimal exchangeRate,
                Party supplier, Party customer, List<Line> lines,
                BigDecimal netTotal, BigDecimal vatTotal, BigDecimal grandTotal,
                BigDecimal withholdingTaxTotal, BigDecimal headerDiscount,
                String paymentMeansCode, LocalDate dueDate, String iban,
                Delivery delivery, InternetSales internetSales,
                String orderNumber, LocalDate orderDate, String despatchNumber, LocalDate despatchDate,
                String notes) {
            this(documentId, uuid, issueDate, invoiceTypeCode, profileId, currency, exchangeRate,
                    supplier, customer, lines, netTotal, vatTotal, grandTotal, withholdingTaxTotal, headerDiscount,
                    paymentMeansCode, dueDate, iban, delivery, internetSales,
                    orderNumber, orderDate, despatchNumber, despatchDate, notes, null, null, null, null);
        }

        /** Geriye-uyumlu (madde 153 iade referansı öncesi). */
        public InvoiceUbl(
                String documentId, String uuid, LocalDate issueDate,
                String invoiceTypeCode, String profileId, String currency, BigDecimal exchangeRate,
                Party supplier, Party customer, List<Line> lines,
                BigDecimal netTotal, BigDecimal vatTotal, BigDecimal grandTotal,
                BigDecimal withholdingTaxTotal, BigDecimal headerDiscount,
                String paymentMeansCode, LocalDate dueDate, String iban,
                Delivery delivery, InternetSales internetSales,
                String orderNumber, LocalDate orderDate, String despatchNumber, LocalDate despatchDate,
                String notes, BigDecimal specialTaxTotal, BigDecimal accommodationTaxTotal) {
            this(documentId, uuid, issueDate, invoiceTypeCode, profileId, currency, exchangeRate,
                    supplier, customer, lines, netTotal, vatTotal, grandTotal, withholdingTaxTotal, headerDiscount,
                    paymentMeansCode, dueDate, iban, delivery, internetSales,
                    orderNumber, orderDate, despatchNumber, despatchDate, notes, specialTaxTotal, accommodationTaxTotal,
                    null, null);
        }
    }

    private static String blankToDash(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    /** Geriye uyumlu (madde 131 öncesi) imza - iç olarak {@link InvoiceUbl}'e çevirir. */
    public String buildInvoiceXml(
            String documentId, String uuid, LocalDate issueDate, String invoiceTypeCode, String profileId,
            String currency, Party supplier, Party customer, List<Line> lines,
            BigDecimal netTotal, BigDecimal vatTotal, BigDecimal grandTotal) {
        return buildInvoiceXml(new InvoiceUbl(documentId, uuid, issueDate, invoiceTypeCode, profileId, currency,
                null, supplier, customer, lines, netTotal, vatTotal, grandTotal,
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null,
                null, null, null, null, null));
    }

    public String buildInvoiceXml(InvoiceUbl d) {
        BigDecimal wh = nz(d.withholdingTaxTotal());
        String currency = d.currency() == null ? "TRY" : d.currency();
        StringBuilder xml = new StringBuilder(8192);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<Invoice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\"\n")
                .append("         xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\"\n")
                .append("         xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\"\n")
                .append("         xmlns:ext=\"urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2\"\n")
                .append("         xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n")
                .append("         xsi:schemaLocation=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2 UBL-Invoice-2.1.xsd\">\n");
        // bkz. PROGRESS madde 153 + GİB'in kabul ettiği örnek e-Fatura - UBL-TR XSD: root'tan hemen
        // sonra <ext:UBLExtensions> ZORUNLU (Mali Mühür / e-imza entegratör tarafından buraya yazılır).
        xml.append("  <ext:UBLExtensions>\n")
           .append("    <ext:UBLExtension>\n")
           .append("      <ext:ExtensionContent></ext:ExtensionContent>\n")
           .append("    </ext:UBLExtension>\n")
           .append("  </ext:UBLExtensions>\n");
        xml.append("  <cbc:UBLVersionID>2.1</cbc:UBLVersionID>\n");
        xml.append("  <cbc:CustomizationID>TR1.2</cbc:CustomizationID>\n");
        xml.append("  <cbc:ProfileID>").append(esc(gibProfileId(d.profileId()))).append("</cbc:ProfileID>\n");
        String docId = gibInvoiceSerialId(d.documentId(), d.issueDate());
        xml.append("  <cbc:ID>").append(esc(docId)).append("</cbc:ID>\n");
        xml.append("  <cbc:CopyIndicator>false</cbc:CopyIndicator>\n");
        xml.append("  <cbc:UUID>").append(esc(d.uuid())).append("</cbc:UUID>\n");
        xml.append("  <cbc:IssueDate>").append(d.issueDate()).append("</cbc:IssueDate>\n");
        xml.append("  <cbc:IssueTime>").append(ISSUE_TIME).append("</cbc:IssueTime>\n");
        xml.append("  <cbc:InvoiceTypeCode>").append(esc(gibInvoiceTypeCode(d.invoiceTypeCode()))).append("</cbc:InvoiceTypeCode>\n");
        if (d.notes() != null && !d.notes().isBlank()) {
            xml.append("  <cbc:Note>").append(esc(d.notes())).append("</cbc:Note>\n");
        }
        xml.append("  <cbc:DocumentCurrencyCode>").append(esc(currency)).append("</cbc:DocumentCurrencyCode>\n");
        xml.append("  <cbc:LineCountNumeric>").append(d.lines().size()).append("</cbc:LineCountNumeric>\n");
        // Sipariş / İrsaliye referansı
        if (d.orderNumber() != null && !d.orderNumber().isBlank()) {
            xml.append("  <cac:OrderReference><cbc:ID>").append(esc(d.orderNumber())).append("</cbc:ID>")
               .append(d.orderDate() != null ? "<cbc:IssueDate>" + d.orderDate() + "</cbc:IssueDate>" : "")
               .append("</cac:OrderReference>\n");
        }
        // bkz. PROGRESS madde 153 - GİB Şematron: İADE / TEVKIFATIADE / YTBTEVKIFATIADE / YTBIADE
        // fatura tiplerinde iade edilen orijinal faturaya <cac:BillingReference> ZORUNLU
        // (cbc:ID = orijinalin 16 haneli kanonik seri no'su, cbc:DocumentTypeCode = IADE).
        if (isReturnType(d.invoiceTypeCode())
                && d.returnedInvoiceSerialId() != null && !d.returnedInvoiceSerialId().isBlank()) {
            xml.append("  <cac:BillingReference>\n")
               .append("    <cac:InvoiceDocumentReference>\n")
               .append("      <cbc:ID>").append(esc(d.returnedInvoiceSerialId())).append("</cbc:ID>\n")
               .append("      <cbc:IssueDate>")
               .append(d.returnedInvoiceDate() != null ? d.returnedInvoiceDate() : d.issueDate())
               .append("</cbc:IssueDate>\n")
               .append("      <cbc:DocumentTypeCode>IADE</cbc:DocumentTypeCode>\n")
               .append("    </cac:InvoiceDocumentReference>\n")
               .append("  </cac:BillingReference>\n");
        }
        if (d.despatchNumber() != null && !d.despatchNumber().isBlank()) {
            xml.append("  <cac:DespatchDocumentReference><cbc:ID>").append(esc(d.despatchNumber())).append("</cbc:ID>")
               .append(d.despatchDate() != null ? "<cbc:IssueDate>" + d.despatchDate() + "</cbc:IssueDate>" : "")
               .append("</cac:DespatchDocumentReference>\n");
        }

        // e-Arşiv internet satışı bloğu - UBL sırası: AdditionalDocumentReference, cac:Signature'dan
        // ve taraf bloklarından ÖNCE gelir (eskiden yanlışlıkla InvoiceLine'lardan sonra yazılıyordu).
        if (d.internetSales() != null) {
            InternetSales is = d.internetSales();
            xml.append("  <cac:AdditionalDocumentReference>\n")
               .append("    <cbc:ID>ELEKTRONIK_TICARET</cbc:ID>\n")
               .append("    <cbc:DocumentType>InternetSatis</cbc:DocumentType>\n")
               .append("    <cbc:DocumentDescription>WebAdresi=").append(esc(is.webAddress()))
               .append(";OdemeSekli=").append(esc(is.paymentMethod()))
               .append(";OdemeAraci=").append(esc(is.paymentAgent()))
               .append(";OdemeTarihi=").append(is.paymentDate())
               .append(";KargoUnvan=").append(esc(is.carrierName()))
               .append(";KargoVKN=").append(esc(is.carrierTaxNumber()))
               .append(";GonderiTarihi=").append(is.shipmentDate())
               .append("</cbc:DocumentDescription>\n")
               .append("  </cac:AdditionalDocumentReference>\n");
        }

        // bkz. PROGRESS madde 153 + GİB kabul örneği - <cac:Signature>: faturayı düzenleyen /
        // finansal mührü uygulayan taraf = SATICI ({@code d.supplier()}). AccountingSupplierParty'den ÖNCE.
        xml.append(signatureBlock(d.supplier(), docId));

        xml.append(partyBlock("cac:AccountingSupplierParty", d.supplier()));
        xml.append(partyBlock("cac:AccountingCustomerParty", d.customer()));

        // Teslimat
        if (d.delivery() != null) {
            Delivery dv = d.delivery();
            xml.append("  <cac:Delivery>\n");
            if (dv.actualDeliveryDate() != null) {
                xml.append("    <cbc:ActualDeliveryDate>").append(dv.actualDeliveryDate()).append("</cbc:ActualDeliveryDate>\n");
            }
            if (dv.carrierName() != null || dv.vehiclePlate() != null) {
                xml.append("    <cac:CarrierParty><cac:PartyName><cbc:Name>").append(esc(blankToDash(dv.carrierName())))
                   .append("</cbc:Name></cac:PartyName>");
                if (dv.carrierTaxNumber() != null) {
                    xml.append("<cac:PartyIdentification><cbc:ID schemeID=\"VKN\">").append(esc(dv.carrierTaxNumber()))
                       .append("</cbc:ID></cac:PartyIdentification>");
                }
                xml.append("</cac:CarrierParty>\n");
                if (dv.vehiclePlate() != null) {
                    xml.append("    <cac:TransportHandlingUnit><cac:TransportEquipment><cbc:ID>")
                       .append(esc(dv.vehiclePlate())).append("</cbc:ID></cac:TransportEquipment></cac:TransportHandlingUnit>\n");
                }
            }
            if (dv.deliveryTerms() != null) {
                xml.append("    <cac:DeliveryTerms><cbc:ID>").append(esc(dv.deliveryTerms())).append("</cbc:ID></cac:DeliveryTerms>\n");
            }
            xml.append("  </cac:Delivery>\n");
        }

        // Ödeme şekli / vade
        if (d.paymentMeansCode() != null && !d.paymentMeansCode().isBlank()) {
            xml.append("  <cac:PaymentMeans>\n")
               .append("    <cbc:PaymentMeansCode>").append(esc(d.paymentMeansCode())).append("</cbc:PaymentMeansCode>\n");
            if (d.dueDate() != null) {
                xml.append("    <cbc:PaymentDueDate>").append(d.dueDate()).append("</cbc:PaymentDueDate>\n");
            }
            if (d.iban() != null && !d.iban().isBlank()) {
                xml.append("    <cac:PayeeFinancialAccount><cbc:ID>").append(esc(d.iban())).append("</cbc:ID></cac:PayeeFinancialAccount>\n");
            }
            xml.append("  </cac:PaymentMeans>\n");
        }

        // Belge (dip) iskontosu
        if (nz(d.headerDiscount()).signum() > 0) {
            xml.append("  <cac:AllowanceCharge>\n")
               .append("    <cbc:ChargeIndicator>false</cbc:ChargeIndicator>\n")
               .append("    <cbc:AllowanceChargeReason>Belge Geneli Iskonto</cbc:AllowanceChargeReason>\n")
               .append("    <cbc:Amount currencyID=\"").append(esc(currency)).append("\">").append(money(d.headerDiscount())).append("</cbc:Amount>\n")
               .append("  </cac:AllowanceCharge>\n");
        }

        // bkz. PROGRESS madde 153 - döviz faturada PricingExchangeRate UBL sırasında AllowanceCharge'dan
        // SONRA, ilk cac:TaxTotal'dan ÖNCE gelir (eskiden LineCountNumeric'ten hemen sonraydı = XSD ihlali).
        if (d.exchangeRate() != null && d.exchangeRate().signum() > 0 && !"TRY".equals(currency)) {
            xml.append("  <cac:PricingExchangeRate>\n")
               .append("    <cbc:SourceCurrencyCode>").append(esc(currency)).append("</cbc:SourceCurrencyCode>\n")
               .append("    <cbc:TargetCurrencyCode>TRY</cbc:TargetCurrencyCode>\n")
               .append("    <cbc:CalculationRate>").append(rate(d.exchangeRate())).append("</cbc:CalculationRate>\n")
               .append("  </cac:PricingExchangeRate>\n");
        }

        // KDV toplamı - bkz. PROGRESS madde 153: UBL-TR'de KDV oranı BAŞINA ayrı <cac:TaxSubtotal> +
        // <cbc:Percent> gerekir (satır ↔ başlık KDV mutabakatı; çok oranlı faturada tek toplu subtotal RED).
        xml.append("  <cac:TaxTotal>\n");
        xml.append("    <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.vatTotal())).append("</cbc:TaxAmount>\n");
        Map<String, BigDecimal[]> vatGroups = groupByVatRate(d.lines());
        if (vatGroups.isEmpty()) {
            appendVatSubtotal(xml, currency, d.netTotal(), d.vatTotal(), null, null);
        } else {
            for (Map.Entry<String, BigDecimal[]> g : vatGroups.entrySet()) {
                String pct = g.getKey();
                String exemptionCode = "0".equals(pct) ? firstExemptionCode(d.lines()) : null;
                appendVatSubtotal(xml, currency, g.getValue()[0], g.getValue()[1], pct, exemptionCode);
            }
        }
        xml.append("  </cac:TaxTotal>\n");

        // bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV/ÖİV (4171) + Konaklama Vergisi (0059).
        BigDecimal otv = nz(d.specialTaxTotal());
        if (otv.signum() > 0) {
            xml.append("  <cac:TaxTotal>\n");
            xml.append("    <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(otv)).append("</cbc:TaxAmount>\n");
            xml.append("    <cac:TaxSubtotal>\n");
            xml.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(otv)).append("</cbc:TaxAmount>\n");
            xml.append("      <cac:TaxCategory><cac:TaxScheme><cbc:Name>OTV</cbc:Name><cbc:TaxTypeCode>4171</cbc:TaxTypeCode></cac:TaxScheme></cac:TaxCategory>\n");
            xml.append("    </cac:TaxSubtotal>\n");
            xml.append("  </cac:TaxTotal>\n");
        }
        BigDecimal acc = nz(d.accommodationTaxTotal());
        if (acc.signum() > 0) {
            xml.append("  <cac:TaxTotal>\n");
            xml.append("    <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(acc)).append("</cbc:TaxAmount>\n");
            xml.append("    <cac:TaxSubtotal>\n");
            xml.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(acc)).append("</cbc:TaxAmount>\n");
            xml.append("      <cac:TaxCategory><cac:TaxScheme><cbc:Name>KONAKLAMA VERGISI</cbc:Name><cbc:TaxTypeCode>0059</cbc:TaxTypeCode></cac:TaxScheme></cac:TaxCategory>\n");
            xml.append("    </cac:TaxSubtotal>\n");
            xml.append("  </cac:TaxTotal>\n");
        }

        // Tevkif edilen KDV toplamı
        if (wh.signum() > 0) {
            String whCode = d.lines().stream()
                    .map(Line::withholdingCode).filter(c -> c != null && !c.isBlank())
                    .findFirst().orElse("601");
            xml.append("  <cac:WithholdingTaxTotal>\n");
            xml.append("    <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(wh)).append("</cbc:TaxAmount>\n");
            xml.append("    <cac:TaxSubtotal>\n");
            xml.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(wh)).append("</cbc:TaxAmount>\n");
            xml.append("      <cac:TaxCategory><cbc:TaxExemptionReasonCode>").append(esc(whCode)).append("</cbc:TaxExemptionReasonCode>")
               .append("<cac:TaxScheme><cbc:TaxTypeCode>0015</cbc:TaxTypeCode></cac:TaxScheme></cac:TaxCategory>\n");
            xml.append("    </cac:TaxSubtotal>\n");
            xml.append("  </cac:WithholdingTaxTotal>\n");
        }

        // Yasal parasal toplamlar
        BigDecimal payable = nz(d.grandTotal()).subtract(wh);
        xml.append("  <cac:LegalMonetaryTotal>\n");
        xml.append("    <cbc:LineExtensionAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.netTotal())).append("</cbc:LineExtensionAmount>\n");
        xml.append("    <cbc:TaxExclusiveAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.netTotal())).append("</cbc:TaxExclusiveAmount>\n");
        xml.append("    <cbc:TaxInclusiveAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.grandTotal())).append("</cbc:TaxInclusiveAmount>\n");
        if (nz(d.headerDiscount()).signum() > 0) {
            xml.append("    <cbc:AllowanceTotalAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.headerDiscount())).append("</cbc:AllowanceTotalAmount>\n");
        }
        xml.append("    <cbc:PayableAmount currencyID=\"").append(esc(currency)).append("\">").append(money(payable)).append("</cbc:PayableAmount>\n");
        xml.append("  </cac:LegalMonetaryTotal>\n");

        for (int i = 0; i < d.lines().size(); i++) {
            xml.append(invoiceLineBlock(i + 1, d.lines().get(i), currency));
        }

        xml.append("</Invoice>\n");
        return xml.toString();
    }

    // ── bkz. PROGRESS madde 153 - GİB kabul örneğine göre yapı yardımcıları ──

    /** KDV oranına göre gruplar: {@code oran(plain) -> [Σ matrah, Σ KDV]}. Oran alanı
     * {@code stripTrailingZeros} ile normalize (20.00 → "20"), sıra korunur (LinkedHashMap). */
    private static Map<String, BigDecimal[]> groupByVatRate(List<Line> lines) {
        Map<String, BigDecimal[]> m = new LinkedHashMap<>();
        for (Line l : lines) {
            String pct = l.vatRate() == null ? "0" : l.vatRate().stripTrailingZeros().toPlainString();
            BigDecimal[] acc = m.computeIfAbsent(pct, k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            acc[0] = acc[0].add(nz(l.lineNet()));
            acc[1] = acc[1].add(nz(l.vatAmount()));
        }
        return m;
    }

    private static String firstExemptionCode(List<Line> lines) {
        return lines.stream()
                .map(Line::taxExemptionReasonCode)
                .filter(c -> c != null && !c.isBlank())
                .findFirst().orElse(null);
    }

    private static void appendVatSubtotal(StringBuilder xml, String currency, BigDecimal taxable,
            BigDecimal tax, String percent, String exemptionCode) {
        xml.append("    <cac:TaxSubtotal>\n");
        xml.append("      <cbc:TaxableAmount currencyID=\"").append(esc(currency)).append("\">").append(money(taxable)).append("</cbc:TaxableAmount>\n");
        xml.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(tax)).append("</cbc:TaxAmount>\n");
        if (percent != null) {
            xml.append("      <cbc:Percent>").append(percent).append("</cbc:Percent>\n");
        }
        xml.append("      <cac:TaxCategory>\n");
        if (exemptionCode != null && !exemptionCode.isBlank()) {
            xml.append("        <cbc:TaxExemptionReasonCode>").append(esc(exemptionCode)).append("</cbc:TaxExemptionReasonCode>\n");
        }
        xml.append("        <cac:TaxScheme><cbc:Name>KDV</cbc:Name><cbc:TaxTypeCode>0015</cbc:TaxTypeCode></cac:TaxScheme>\n");
        xml.append("      </cac:TaxCategory>\n");
        xml.append("    </cac:TaxSubtotal>\n");
    }

    /** bkz. PROGRESS madde 153 - <cac:Signature>: faturayı düzenleyen/imzalayan taraf (satıcı);
     * {@code schemeID="VKN_TCKN"} + SignatoryParty (satıcı bilgileri) + belge referansı {@code #{id}}. */
    private String signatureBlock(Party issuer, String documentId) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("  <cac:Signature>\n");
        sb.append("    <cbc:ID schemeID=\"VKN_TCKN\">").append(esc(issuer.taxNumber())).append("</cbc:ID>\n");
        sb.append("    <cac:SignatoryParty>\n");
        sb.append(partyInner(issuer));
        sb.append("    </cac:SignatoryParty>\n");
        sb.append("    <cac:DigitalSignatureAttachment>\n");
        sb.append("      <cac:ExternalReference>\n");
        sb.append("        <cbc:URI>#").append(esc(documentId)).append("</cbc:URI>\n");
        sb.append("      </cac:ExternalReference>\n");
        sb.append("    </cac:DigitalSignatureAttachment>\n");
        sb.append("  </cac:Signature>\n");
        return sb.toString();
    }

    /** Ürün birimini ({@code product.unit}) GİB'in beklediği UN/ECE Rec 20 koduna çevirir (bkz.
     * kabul edilen e-Fatura XSLT'sindeki birim çeviri tablosu). Bilinmeyen/boş → {@code C62} (adet). */
    static String unitCode(String unit) {
        if (unit == null || unit.isBlank()) {
            return "C62";
        }
        return switch (unit.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "adet", "ad", "ad.", "piece", "pcs", "c62", "niu" -> "C62";
            case "kg", "kilo", "kilogram", "kgm" -> "KGM";
            case "gr", "gram", "grm" -> "GRM";
            case "mg", "mgm" -> "MGM";
            case "ton", "tonne", "tne" -> "TNE";
            case "lt", "l", "litre", "liter", "ltr" -> "LTR";
            case "ml", "mlt" -> "MLT";
            case "mt", "m", "metre", "meter", "mtr" -> "MTR";
            case "cm", "cmt" -> "CMT";
            case "mm", "mmt" -> "MMT";
            case "km", "ktm" -> "KTM";
            case "m2", "metrekare", "mtk" -> "MTK";
            case "m3", "metreküp", "metrekup", "mtq" -> "MTQ";
            case "paket", "pa" -> "PA";
            case "pk", "pk." -> "PK";
            case "kutu", "box", "bx" -> "BX";
            case "koli", "karton", "ct", "ctn" -> "CT";
            case "çift", "cift", "pair", "pr" -> "PR";
            case "düzine", "duzine", "dzn" -> "DZN";
            case "saat", "hur", "hr" -> "HUR";
            case "gün", "gun", "day" -> "DAY";
            case "ay", "mon" -> "MON";
            case "yıl", "yil", "ann" -> "ANN";
            case "rulo", "ro" -> "RO";
            case "top", "aa" -> "AA";
            // Birim Tanımlama'dan gelen GİB Birim Kodu (C62/KGM/...) doğrudan geçerlidir.
            default -> com.serp.domain.inventory.GibUnitCodes.contains(unit) ? unit.trim().toUpperCase() : "C62";
        };
    }

    /** Geriye uyumlu — fiili sevk tarihi verilmezse {@code issueDate} kullanılır. */
    public String buildDespatchAdviceXml(
            String documentId, String uuid, LocalDate issueDate, String currency,
            Party sender, Party receiver, List<Line> lines) {
        return buildDespatchAdviceXml(documentId, uuid, issueDate, currency, sender, receiver, lines, null);
    }

    /** UBL-TR {@code DespatchAdvice} XML'i (e-İrsaliye). bkz. PROGRESS madde 153 — GİB hatası
     * "İrsaliye sevk tarihi bulunamadı": fiili sevk tarihi {@code <cac:Shipment>/<cac:Delivery>/
     * <cac:Despatch>/<cbc:ActualDespatchDate>} olarak ZORUNLU (kabul edilen örnek e-İrsaliye ile
     * doğrulandı). */
    public String buildDespatchAdviceXml(
            String documentId, String uuid, LocalDate issueDate, String currency,
            Party sender, Party receiver, List<Line> lines, LocalDate actualDespatchDate) {
        LocalDate despatchDate = actualDespatchDate != null ? actualDespatchDate : issueDate;
        StringBuilder xml = new StringBuilder(4096);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<DespatchAdvice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:DespatchAdvice-2\"\n")
                .append("         xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\"\n")
                .append("         xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\"\n")
                .append("         xmlns:ext=\"urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2\">\n");
        // bkz. PROGRESS madde 153 - UBL-TR e-İrsaliye XSD: root'tan hemen sonra <ext:UBLExtensions> ZORUNLU.
        xml.append("  <ext:UBLExtensions><ext:UBLExtension><ext:ExtensionContent></ext:ExtensionContent>")
           .append("</ext:UBLExtension></ext:UBLExtensions>\n");
        xml.append("  <cbc:UBLVersionID>2.1</cbc:UBLVersionID>\n");
        xml.append("  <cbc:CustomizationID>TR1.2.1</cbc:CustomizationID>\n");
        xml.append("  <cbc:ProfileID>TEMELIRSALIYE</cbc:ProfileID>\n");
        xml.append("  <cbc:ID>").append(esc(gibInvoiceSerialId(documentId, issueDate))).append("</cbc:ID>\n");
        xml.append("  <cbc:CopyIndicator>false</cbc:CopyIndicator>\n");
        xml.append("  <cbc:UUID>").append(esc(uuid)).append("</cbc:UUID>\n");
        xml.append("  <cbc:IssueDate>").append(issueDate).append("</cbc:IssueDate>\n");
        xml.append("  <cbc:IssueTime>").append(ISSUE_TIME).append("</cbc:IssueTime>\n");
        xml.append("  <cbc:DespatchAdviceTypeCode>SEVK</cbc:DespatchAdviceTypeCode>\n");
        xml.append("  <cbc:LineCountNumeric>").append(lines.size()).append("</cbc:LineCountNumeric>\n");
        // <cac:Signature> - irsaliyeyi düzenleyen taraf = gönderici (sender).
        xml.append(signatureBlock(sender, gibInvoiceSerialId(documentId, issueDate)));
        xml.append(partyBlock("cac:DespatchSupplierParty", sender));
        xml.append(partyBlock("cac:DeliveryCustomerParty", receiver));
        // <cac:Shipment> - e-İrsaliye'de ZORUNLU. bkz. kabul edilen örnek e-İrsaliye:
        // ID, GoodsItem, Delivery(DeliveryAddress + Despatch/ActualDespatchDate+Time). GİB hatası
        // "İrsaliye sevk tarihi bulunamadı" → <cac:Despatch>/<cbc:ActualDespatchDate> ZORUNLU.
        String cur = currency == null ? "TRY" : currency;
        xml.append("  <cac:Shipment>\n");
        xml.append("    <cbc:ID>").append(esc(uuid)).append("</cbc:ID>\n");
        xml.append("    <cac:GoodsItem><cbc:ValueAmount currencyID=\"").append(esc(cur)).append("\">0</cbc:ValueAmount></cac:GoodsItem>\n");
        xml.append("    <cac:Delivery>\n");
        xml.append("      <cac:DeliveryAddress>\n");
        xml.append("        <cbc:StreetName>").append(esc(receiver.address())).append("</cbc:StreetName>\n");
        xml.append("        <cbc:CitySubdivisionName>").append(esc(blankToDash(receiver.district()))).append("</cbc:CitySubdivisionName>\n");
        xml.append("        <cbc:CityName>").append(esc(blankToDash(receiver.city()))).append("</cbc:CityName>\n");
        xml.append("        <cac:Country><cbc:Name>").append(esc(receiver.country() == null ? "Türkiye" : receiver.country())).append("</cbc:Name></cac:Country>\n");
        xml.append("      </cac:DeliveryAddress>\n");
        xml.append("      <cac:Despatch>\n");
        xml.append("        <cbc:ActualDespatchDate>").append(despatchDate).append("</cbc:ActualDespatchDate>\n");
        xml.append("        <cbc:ActualDespatchTime>").append(ISSUE_TIME).append("</cbc:ActualDespatchTime>\n");
        xml.append("      </cac:Despatch>\n");
        xml.append("    </cac:Delivery>\n");
        xml.append("  </cac:Shipment>\n");
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            xml.append("  <cac:DespatchLine>\n");
            xml.append("    <cbc:ID>").append(i + 1).append("</cbc:ID>\n");
            xml.append("    <cbc:DeliveredQuantity unitCode=\"").append(unitCode(l.unit())).append("\">").append(qty(l.quantity())).append("</cbc:DeliveredQuantity>\n");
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
        StringBuilder sb = new StringBuilder(768);
        sb.append("  <cac:InvoiceLine>\n");
        String uc = unitCode(l.unit());
        sb.append("    <cbc:ID>").append(lineNo).append("</cbc:ID>\n");
        sb.append("    <cbc:InvoicedQuantity unitCode=\"").append(uc).append("\">").append(qty(l.quantity())).append("</cbc:InvoicedQuantity>\n");
        sb.append("    <cbc:LineExtensionAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.lineNet())).append("</cbc:LineExtensionAmount>\n");
        if (nz(l.lineDiscount()).signum() > 0) {
            sb.append("    <cac:AllowanceCharge>\n")
              .append("      <cbc:ChargeIndicator>false</cbc:ChargeIndicator>\n")
              .append("      <cbc:AllowanceChargeReason>Kalem Iskontosu</cbc:AllowanceChargeReason>\n")
              .append("      <cbc:Amount currencyID=\"").append(esc(currency)).append("\">").append(money(l.lineDiscount())).append("</cbc:Amount>\n")
              .append("    </cac:AllowanceCharge>\n");
        }
        sb.append("    <cac:TaxTotal>\n");
        sb.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.vatAmount())).append("</cbc:TaxAmount>\n");
        sb.append("      <cac:TaxSubtotal>\n");
        sb.append("        <cbc:TaxableAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.lineNet())).append("</cbc:TaxableAmount>\n");
        sb.append("        <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.vatAmount())).append("</cbc:TaxAmount>\n");
        sb.append("        <cbc:Percent>").append(l.vatRate() == null ? "0" : l.vatRate().stripTrailingZeros().toPlainString()).append("</cbc:Percent>\n");
        sb.append("        <cac:TaxCategory>\n");
        if (l.taxExemptionReasonCode() != null && !l.taxExemptionReasonCode().isBlank()) {
            sb.append("          <cbc:TaxExemptionReasonCode>").append(esc(l.taxExemptionReasonCode())).append("</cbc:TaxExemptionReasonCode>\n");
            if (l.taxExemptionReason() != null) {
                sb.append("          <cbc:TaxExemptionReason>").append(esc(l.taxExemptionReason())).append("</cbc:TaxExemptionReason>\n");
            }
        }
        sb.append("          <cac:TaxScheme><cbc:Name>KDV</cbc:Name><cbc:TaxTypeCode>0015</cbc:TaxTypeCode></cac:TaxScheme>\n");
        sb.append("        </cac:TaxCategory>\n");
        sb.append("      </cac:TaxSubtotal>\n");
        sb.append("    </cac:TaxTotal>\n");
        // Kalem bazında tevkifat
        if (l.withholdingCode() != null && !l.withholdingCode().isBlank() && nz(l.withheldVatAmount()).signum() > 0) {
            sb.append("    <cac:WithholdingTaxTotal>\n");
            sb.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.withheldVatAmount())).append("</cbc:TaxAmount>\n");
            sb.append("      <cac:TaxSubtotal>\n");
            sb.append("        <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.withheldVatAmount())).append("</cbc:TaxAmount>\n");
            sb.append("        <cbc:Percent>").append(l.withholdingNumerator()).append("/").append(l.withholdingDenominator()).append("</cbc:Percent>\n");
            sb.append("        <cac:TaxCategory><cbc:TaxExemptionReasonCode>").append(esc(l.withholdingCode())).append("</cbc:TaxExemptionReasonCode>")
              .append("<cac:TaxScheme><cbc:TaxTypeCode>0015</cbc:TaxTypeCode></cac:TaxScheme></cac:TaxCategory>\n");
            sb.append("      </cac:TaxSubtotal>\n");
            sb.append("    </cac:WithholdingTaxTotal>\n");
        }
        sb.append("    <cac:Item>\n");
        sb.append("      <cbc:Name>").append(esc(l.productName())).append("</cbc:Name>\n");
        // bkz. PROGRESS madde 153 - boş <cbc:ID> Şematron RED sebebi; stok kodu yoksa eleman YAZMA.
        if (l.stockCode() != null && !l.stockCode().isBlank()) {
            sb.append("      <cac:SellersItemIdentification><cbc:ID>").append(esc(l.stockCode())).append("</cbc:ID></cac:SellersItemIdentification>\n");
        }
        if (l.gtipCode() != null && !l.gtipCode().isBlank()) {
            sb.append("      <cac:CommodityClassification><cbc:ItemClassificationCode listID=\"GTIP\">")
              .append(esc(l.gtipCode())).append("</cbc:ItemClassificationCode></cac:CommodityClassification>\n");
        }
        if (l.originCountry() != null && !l.originCountry().isBlank()) {
            sb.append("      <cac:OriginCountry><cbc:IdentificationCode>").append(esc(l.originCountry())).append("</cbc:IdentificationCode></cac:OriginCountry>\n");
        }
        sb.append("    </cac:Item>\n");
        sb.append("    <cac:Price>\n");
        sb.append("      <cbc:PriceAmount currencyID=\"").append(esc(currency)).append("\">").append(money(l.unitPrice())).append("</cbc:PriceAmount>\n");
        sb.append("      <cbc:BaseQuantity unitCode=\"").append(uc).append("\">1</cbc:BaseQuantity>\n");
        sb.append("    </cac:Price>\n");
        sb.append("  </cac:InvoiceLine>\n");
        return sb.toString();
    }

    private String partyBlock(String tag, Party party) {
        return "  <" + tag + ">\n    <cac:Party>\n" + partyInner(party) + "    </cac:Party>\n  </" + tag + ">\n";
    }

    /** cac:Party iç gövdesi - AccountingSupplierParty / AccountingCustomerParty ve cac:Signature /
     * SignatoryParty ortak kullanır. bkz. PROGRESS madde 153: UBL-TR PostalAddress'te CityName /
     * CitySubdivisionName ZORUNLU (boşsa "-"); WebsiteURI + cac:Contact GİB kabul örneğinde var. */
    private String partyInner(Party party) {
        StringBuilder sb = new StringBuilder(512);
        String schemeId = party.taxNumber() != null && party.taxNumber().length() == 11 ? "TCKN" : "VKN";
        if (party.website() != null && !party.website().isBlank()) {
            sb.append("      <cbc:WebsiteURI>").append(esc(party.website())).append("</cbc:WebsiteURI>\n");
        }
        sb.append("      <cac:PartyIdentification><cbc:ID schemeID=\"").append(schemeId).append("\">")
                .append(esc(party.taxNumber())).append("</cbc:ID></cac:PartyIdentification>\n");
        sb.append("      <cac:PartyName><cbc:Name>").append(esc(party.name())).append("</cbc:Name></cac:PartyName>\n");
        sb.append("      <cac:PostalAddress>\n");
        sb.append("        <cbc:StreetName>").append(esc(party.address())).append("</cbc:StreetName>\n");
        sb.append("        <cbc:CitySubdivisionName>").append(esc(blankToDash(party.district()))).append("</cbc:CitySubdivisionName>\n");
        sb.append("        <cbc:CityName>").append(esc(blankToDash(party.city()))).append("</cbc:CityName>\n");
        if (party.postalZone() != null && !party.postalZone().isBlank()) {
            sb.append("        <cbc:PostalZone>").append(esc(party.postalZone())).append("</cbc:PostalZone>\n");
        }
        sb.append("        <cac:Country><cbc:Name>").append(esc(party.country() == null ? "Türkiye" : party.country())).append("</cbc:Name></cac:Country>\n");
        sb.append("      </cac:PostalAddress>\n");
        sb.append("      <cac:PartyTaxScheme><cac:TaxScheme><cbc:Name>").append(esc(party.taxOffice())).append("</cbc:Name></cac:TaxScheme></cac:PartyTaxScheme>\n");
        boolean anyContact = notBlank(party.phone()) || notBlank(party.fax()) || notBlank(party.email());
        if (anyContact) {
            sb.append("      <cac:Contact>\n");
            if (notBlank(party.phone())) {
                sb.append("        <cbc:Telephone>").append(esc(party.phone())).append("</cbc:Telephone>\n");
            }
            if (notBlank(party.fax())) {
                sb.append("        <cbc:Telefax>").append(esc(party.fax())).append("</cbc:Telefax>\n");
            }
            if (notBlank(party.email())) {
                sb.append("        <cbc:ElectronicMail>").append(esc(party.email())).append("</cbc:ElectronicMail>\n");
            }
            sb.append("      </cac:Contact>\n");
        }
        // bkz. kullanıcının "e-Arşiv neden onaylanmıyor" sorusu (madde 160 devam) - GERÇEK KÖK
        // NEDEN, kullanıcının Uyumsoft'un KENDİ portalinde AYNI alıcıyla (TCKN 10000000146)
        // manuel deneme yapıp BAŞARILI olmasıyla kesinleşti: Uyumsoft portalı gerçek kişi
        // (TCKN) alıcılarda "Adı"/"Soyadı"nı AYRI iki alan olarak istiyor - UBL-TR karşılığı
        // cac:Person/cbc:FirstName + cbc:FamilyName. Bu blok e-Müstahsil makbuzunda (bkz.
        // buildProducerReceiptXml, aşağıda) ZATEN vardı ama normal Fatura'ya (bu metod) hiç
        // uygulanmamıştı - yalnızca cac:PartyName/cbc:Name (birleşik tek alan) gönderiliyordu,
        // ki bu TCKN şemasında Uyumsoft için YETERSİZ ("Lütfen fatura alıcısını en az iki
        // karakter olarak belirtiniz" - aslında boş kalan Person/FirstName-FamilyName'i işaret
        // ediyordu, "alıcı" kelimesi yanıltıcıydı).
        if ("TCKN".equals(schemeId) && notBlank(party.name()) && !"-".equals(party.name())) {
            String[] parts = party.name().trim().split("\\s+", 2);
            sb.append("      <cac:Person><cbc:FirstName>").append(esc(parts[0]))
                    .append("</cbc:FirstName><cbc:FamilyName>").append(esc(parts.length > 1 ? parts[1] : "-"))
                    .append("</cbc:FamilyName></cac:Person>\n");
        }
        return sb.toString();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String money(BigDecimal v) {
        return nz(v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String rate(BigDecimal v) {
        return nz(v).setScale(6, RoundingMode.HALF_UP).toPlainString();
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

    /**
     * bkz. PROGRESS madde 153 (Faz 2) - e-SMM / e-Müstahsil Makbuzu GİB belge şeması. e-SMM ve
     * e-Müstahsil FARKLI şemalar kullanır:
     * <ul>
     *   <li><b>e-SMM</b> → GİB tescilli XML {@code <vch:VoucherSource>/<gib:eArsivVeriSerbestMeslekMakbuz>}
     *       (Uyumsoft {@code IVoucherIntegration.SendVoucher}).</li>
     *   <li><b>e-Müstahsil</b> → UBL 2.1 {@code <CreditNote>} · {@code CreditNoteTypeCode=MUSTAHSILMAKBUZ}
     *       · {@code ProfileID=EARSIVBELGE} · {@code TaxTypeCode=0003} (GELİR VERGİSİ STOPAJI)
     *       (Uyumsoft {@code IProducerReceiptIntegration.SendProducerReceipt}).</li>
     * </ul>
     * Kabul edilmiş örnek belgelere (Ahmet paylaştı) göre modellendi; GİB Şematron ince ayarları
     * canlı test döngüsünde (fatura/irsaliye'de olduğu gibi) yapılır.
     */
    public String buildProfessionalReceiptXml(String documentId, String uuid, LocalDate issueDate, boolean smm,
            Party sellerIsCompany, Party party, String description,
            BigDecimal gross, BigDecimal vatRate, BigDecimal vatAmount,
            BigDecimal withholdingAmount, BigDecimal netPayable) {
        return smm
                ? buildESmmVoucherXml(documentId, uuid, issueDate, sellerIsCompany, party, description,
                        gross, vatRate, vatAmount, withholdingAmount, netPayable)
                : buildEMustahsilCreditNoteXml(documentId, uuid, issueDate, sellerIsCompany, party, description,
                        gross, withholdingAmount, netPayable);
    }

    /** Ondalık oranı yalın (sondaki sıfırsız, ama "20" → "20", "2E+1" değil) yazar. */
    private static String plainRate(BigDecimal v) {
        BigDecimal n = nz(v).stripTrailingZeros();
        return (n.scale() < 0 ? n.setScale(0) : n).toPlainString();
    }

    /**
     * e-SMM → {@code <vch:VoucherSource>} sarmalı içinde GİB {@code <gib:eArsivVeriSerbestMeslekMakbuz>}.
     * KDV (vergiKodu 0015) + GVK 94 stopajı ({@code <gib:tevkifat>}). {@code makbuzNo} 16 haneli GİB
     * kanonik seri no. {@code <vch:LocalDocumentId>} entegratör eşleştirmesi için.
     */
    public String buildESmmVoucherXml(String documentId, String uuid, LocalDate issueDate,
            Party issuer, Party party, String description,
            BigDecimal gross, BigDecimal vatRate, BigDecimal vatAmount,
            BigDecimal withholdingAmount, BigDecimal netPayable) {
        String makbuzNo = gibInvoiceSerialId(documentId, issueDate);
        BigDecimal g = nz(gross);
        BigDecimal vr = nz(vatRate);
        BigDecimal va = nz(vatAmount);
        BigDecimal wh = nz(withholdingAmount);
        BigDecimal total = g.add(va);
        BigDecimal payable = netPayable != null ? netPayable : total.subtract(wh);
        BigDecimal whRate = g.signum() > 0
                ? wh.multiply(BigDecimal.valueOf(100)).divide(g, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        String tckn = party.taxNumber() == null ? "" : party.taxNumber().replaceAll("\\D", "");
        boolean gercekKisi = tckn.length() == 11;
        String desc = blankToDash(description == null ? "Serbest meslek hizmeti" : description);

        StringBuilder x = new StringBuilder(2560);
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<vch:VoucherSource xmlns:gib=\"http://earsiv.efatura.gov.tr\"")
                .append(" xmlns:dom=\"urn:names:myinvoice:domain\"")
                .append(" xmlns:vch=\"urn:names:myinvoice:voucher\">\n");
        x.append("  <gib:eArsivVeriSerbestMeslekMakbuz>\n");
        x.append("    <gib:makbuzNo>").append(esc(makbuzNo)).append("</gib:makbuzNo>\n");
        x.append("    <gib:ETTN>").append(esc(uuid)).append("</gib:ETTN>\n");
        x.append("    <gib:gonderimSekli>ELEKTRONIK</gib:gonderimSekli>\n");
        x.append("    <gib:belgeTarihi>").append(issueDate).append("</gib:belgeTarihi>\n");
        x.append("    <gib:belgeZamani>").append(ISSUE_TIME).append("</gib:belgeZamani>\n");
        x.append("    <gib:toplamTutar>").append(money(total)).append("</gib:toplamTutar>\n");
        x.append("    <gib:odenecekTutar>").append(money(payable)).append("</gib:odenecekTutar>\n");
        x.append("    <gib:paraBirimi>TRY</gib:paraBirimi>\n");
        x.append("    <gib:vergiBilgisi>\n");
        x.append("      <gib:vergilerToplami>").append(money(va)).append("</gib:vergilerToplami>\n");
        x.append("      <gib:vergi>\n");
        x.append("        <gib:matrah>").append(money(g)).append("</gib:matrah>\n");
        x.append("        <gib:vergiKodu>0015</gib:vergiKodu>\n");
        x.append("        <gib:vergiTutari>").append(money(va)).append("</gib:vergiTutari>\n");
        x.append("        <gib:vergiOrani>").append(plainRate(vr)).append("</gib:vergiOrani>\n");
        x.append("      </gib:vergi>\n");
        if (wh.signum() > 0) {
            x.append("      <gib:tevkifat>\n");
            x.append("        <gib:tevkifatTutari>").append(money(wh)).append("</gib:tevkifatTutari>\n");
            x.append("        <gib:tevkifatOrani>").append(plainRate(whRate)).append("</gib:tevkifatOrani>\n");
            x.append("      </gib:tevkifat>\n");
        }
        x.append("    </gib:vergiBilgisi>\n");
        x.append("    <gib:aliciBilgileri>\n");
        if (gercekKisi) {
            x.append("      <gib:gercekKisi>\n");
            x.append("        <gib:tckn>").append(esc(tckn)).append("</gib:tckn>\n");
            x.append("        <gib:adiSoyadi>").append(esc(party.name())).append("</gib:adiSoyadi>\n");
            x.append("      </gib:gercekKisi>\n");
        } else {
            x.append("      <gib:tuzelKisi>\n");
            x.append("        <gib:vkn>").append(esc(tckn.isEmpty() ? "1111111111" : tckn)).append("</gib:vkn>\n");
            x.append("        <gib:unvan>").append(esc(party.name())).append("</gib:unvan>\n");
            x.append("      </gib:tuzelKisi>\n");
        }
        x.append("      <gib:adres>\n");
        x.append("        <gib:caddeSokak>").append(esc(blankToDash(party.address()))).append("</gib:caddeSokak>\n");
        if (notBlank(party.district())) {
            x.append("        <gib:semt>").append(esc(party.district())).append("</gib:semt>\n");
        }
        x.append("        <gib:sehir>").append(esc(blankToDash(party.city()))).append("</gib:sehir>\n");
        x.append("        <gib:ulke>TR</gib:ulke>\n");
        x.append("      </gib:adres>\n");
        x.append("    </gib:aliciBilgileri>\n");
        x.append("    <gib:malHizmetBilgisi>\n");
        x.append("      <gib:malHizmet>\n");
        x.append("        <gib:ad>").append(esc(desc)).append("</gib:ad>\n");
        x.append("        <gib:vergiBilgisi>\n");
        x.append("          <gib:vergilerToplami>").append(money(va)).append("</gib:vergilerToplami>\n");
        x.append("          <gib:vergi>\n");
        x.append("            <gib:matrah>").append(money(g)).append("</gib:matrah>\n");
        x.append("            <gib:vergiKodu>0015</gib:vergiKodu>\n");
        x.append("            <gib:vergiTutari>").append(money(va)).append("</gib:vergiTutari>\n");
        x.append("            <gib:vergiOrani>").append(plainRate(vr)).append("</gib:vergiOrani>\n");
        x.append("          </gib:vergi>\n");
        x.append("        </gib:vergiBilgisi>\n");
        x.append("        <gib:burutUcret>").append(money(g)).append("</gib:burutUcret>\n");
        x.append("        <gib:netUcret>").append(money(g.subtract(wh))).append("</gib:netUcret>\n");
        x.append("        <gib:tahsilEdilenTutar>").append(money(payable)).append("</gib:tahsilEdilenTutar>\n");
        x.append("        <gib:MappedObjectId>0</gib:MappedObjectId>\n");
        x.append("        <gib:MappedObjectId2>0</gib:MappedObjectId2>\n");
        x.append("      </gib:malHizmet>\n");
        x.append("    </gib:malHizmetBilgisi>\n");
        x.append("  </gib:eArsivVeriSerbestMeslekMakbuz>\n");
        x.append("  <vch:LocalDocumentId>").append(esc(documentId)).append("</vch:LocalDocumentId>\n");
        x.append("</vch:VoucherSource>\n");
        return x.toString();
    }

    /**
     * e-Müstahsil → UBL 2.1 {@code <CreditNote>} ({@code MUSTAHSILMAKBUZ} / {@code EARSIVBELGE}).
     * Stopaj {@code <cac:TaxTotal>} · {@code TaxTypeCode 0003} (GELİR VERGİSİ STOPAJI). KDV YOK
     * (defter tutmayan çiftçiden alım). Tek kalem, {@code unitCode="KGM"}.
     */
    public String buildEMustahsilCreditNoteXml(String documentId, String uuid, LocalDate issueDate,
            Party issuer, Party party, String description,
            BigDecimal gross, BigDecimal withholdingAmount, BigDecimal netPayable) {
        String id = gibInvoiceSerialId(documentId, issueDate);
        BigDecimal g = nz(gross);
        BigDecimal wh = nz(withholdingAmount);
        BigDecimal payable = netPayable != null ? netPayable : g.subtract(wh);
        BigDecimal whRate = g.signum() > 0
                ? wh.multiply(BigDecimal.valueOf(100)).divide(g, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        boolean tckn = party.taxNumber() != null && party.taxNumber().replaceAll("\\D", "").length() == 11;
        String item = blankToDash(description == null ? "Zirai ürün" : description);

        StringBuilder x = new StringBuilder(3584);
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<CreditNote xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2\"")
                .append(" xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\"")
                .append(" xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">\n");
        // bkz. PROGRESS madde 153 (Faz 2) — Uyumsoft XSD reddi: "ExtensionContent has incomplete
        // content (##other:* expected)". BOŞ <ext:UBLExtensions> geçersiz; imzayı (ds:Signature)
        // Uyumsoft Mali Mühür ile kendisi ekler → gönderilen belgede UBLExtensions HİÇ verilmez.
        x.append("  <cbc:UBLVersionID>2.1</cbc:UBLVersionID>\n");
        x.append("  <cbc:CustomizationID>TR1.2</cbc:CustomizationID>\n");
        x.append("  <cbc:ProfileID>EARSIVBELGE</cbc:ProfileID>\n");
        x.append("  <cbc:ID>").append(esc(id)).append("</cbc:ID>\n");
        x.append("  <cbc:CopyIndicator>false</cbc:CopyIndicator>\n");
        x.append("  <cbc:UUID>").append(esc(uuid)).append("</cbc:UUID>\n");
        x.append("  <cbc:IssueDate>").append(issueDate).append("</cbc:IssueDate>\n");
        x.append("  <cbc:IssueTime>").append(ISSUE_TIME).append("</cbc:IssueTime>\n");
        x.append("  <cbc:CreditNoteTypeCode>MUSTAHSILMAKBUZ</cbc:CreditNoteTypeCode>\n");
        x.append("  <cbc:DocumentCurrencyCode>TRY</cbc:DocumentCurrencyCode>\n");
        x.append("  <cbc:LineCountNumeric>1</cbc:LineCountNumeric>\n");
        x.append("  <cac:Signature>\n");
        x.append("    <cbc:ID schemeID=\"VKN_TCKN\">").append(esc(issuer.taxNumber())).append("</cbc:ID>\n");
        x.append("    <cac:SignatoryParty>\n").append(partyInner(issuer)).append("    </cac:SignatoryParty>\n");
        x.append("    <cac:DigitalSignatureAttachment><cac:ExternalReference><cbc:URI>#")
                .append(esc(id)).append("</cbc:URI></cac:ExternalReference></cac:DigitalSignatureAttachment>\n");
        x.append("  </cac:Signature>\n");
        x.append("  <cac:AccountingSupplierParty><cac:Party>\n").append(partyInner(issuer))
                .append("  </cac:Party></cac:AccountingSupplierParty>\n");
        x.append("  <cac:AccountingCustomerParty><cac:Party>\n").append(partyInner(party));
        if (tckn) {
            String[] parts = (party.name() == null ? "" : party.name()).trim().split("\\s+", 2);
            x.append("    <cac:Person><cbc:FirstName>").append(esc(parts.length > 0 ? parts[0] : "-"))
                    .append("</cbc:FirstName><cbc:FamilyName>").append(esc(parts.length > 1 ? parts[1] : "-"))
                    .append("</cbc:FamilyName></cac:Person>\n");
        }
        x.append("  </cac:Party></cac:AccountingCustomerParty>\n");
        x.append("  <cac:TaxTotal>\n");
        x.append("    <cbc:TaxAmount currencyID=\"TRY\">").append(money(wh)).append("</cbc:TaxAmount>\n");
        x.append("    <cac:TaxSubtotal>\n");
        x.append("      <cbc:TaxableAmount currencyID=\"TRY\">").append(money(g)).append("</cbc:TaxableAmount>\n");
        x.append("      <cbc:TaxAmount currencyID=\"TRY\">").append(money(wh)).append("</cbc:TaxAmount>\n");
        x.append("      <cbc:Percent>").append(plainRate(whRate)).append("</cbc:Percent>\n");
        x.append("      <cac:TaxCategory><cac:TaxScheme>\n");
        x.append("        <cbc:Name>GELİR VERGİSİ STOPAJI</cbc:Name>\n");
        x.append("        <cbc:TaxTypeCode>0003</cbc:TaxTypeCode>\n");
        x.append("      </cac:TaxScheme></cac:TaxCategory>\n");
        x.append("    </cac:TaxSubtotal>\n");
        x.append("  </cac:TaxTotal>\n");
        x.append("  <cac:LegalMonetaryTotal>\n");
        x.append("    <cbc:LineExtensionAmount currencyID=\"TRY\">").append(money(g)).append("</cbc:LineExtensionAmount>\n");
        x.append("    <cbc:TaxExclusiveAmount currencyID=\"TRY\">").append(money(g)).append("</cbc:TaxExclusiveAmount>\n");
        x.append("    <cbc:TaxInclusiveAmount currencyID=\"TRY\">").append(money(g)).append("</cbc:TaxInclusiveAmount>\n");
        x.append("    <cbc:PayableAmount currencyID=\"TRY\">").append(money(payable)).append("</cbc:PayableAmount>\n");
        x.append("  </cac:LegalMonetaryTotal>\n");
        x.append("  <cac:CreditNoteLine>\n");
        x.append("    <cbc:ID>1</cbc:ID>\n");
        x.append("    <cbc:CreditedQuantity unitCode=\"KGM\">1</cbc:CreditedQuantity>\n");
        x.append("    <cbc:LineExtensionAmount currencyID=\"TRY\">").append(money(g)).append("</cbc:LineExtensionAmount>\n");
        x.append("    <cac:Item><cbc:Name>").append(esc(item)).append("</cbc:Name></cac:Item>\n");
        x.append("    <cac:Price><cbc:PriceAmount currencyID=\"TRY\">").append(money(g)).append("</cbc:PriceAmount></cac:Price>\n");
        x.append("  </cac:CreditNoteLine>\n");
        x.append("</CreditNote>\n");
        return x.toString();
    }

    /** bkz. PROGRESS madde 153 - Uyumsoft hatası "Invalid profile id 'TEMEL_FATURA'". GİB UBL-TR
     * {@code <cbc:ProfileID>} değerleri alt çizgisiz/boşluksuz: TEMELFATURA / TICARIFATURA /
     * EARSIVFATURA / IHRACAT / YOLCUBERABERFATURA / KAMU / HKS / SGK. Sistemin iç değeri
     * ({@code TEMEL_FATURA} vb.) kanonik forma çevrilir. */
    static String gibProfileId(String p) {
        if (p == null || p.isBlank()) {
            return "TEMELFATURA";
        }
        String u = p.trim().toUpperCase(java.util.Locale.ROOT).replaceAll("[ _\\-]", "");
        return switch (u) {
            case "TEMEL", "TEMELFATURA" -> "TEMELFATURA";
            case "TICARI", "TICARIFATURA", "TİCARİ", "TİCARİFATURA" -> "TICARIFATURA";
            case "IHRACAT", "IHRACATFATURA", "İHRACAT" -> "IHRACAT";
            case "EARSIV", "EARSIVFATURA", "EARSIVFATURASI" -> "EARSIVFATURA";
            case "YOLCUBERABER", "YOLCUBERABERFATURA", "TAXFREE" -> "YOLCUBERABERFATURA";
            case "KAMU", "KAMUFATURA", "KAMUFATURASI" -> "KAMU";
            case "HKS", "HALKAYITSISTEMI" -> "HKS";
            case "SGK" -> "SGK";
            default -> u;
        };
    }

    /** bkz. {@link #gibProfileId} - GİB {@code <cbc:InvoiceTypeCode>}: SATIS / IADE / TEVKIFAT /
     * ISTISNA / OZELMATRAH / IHRACKAYITLI / KOMISYONCU / SGK / KAMUOZELMATRAH ... (alt çizgisiz). */
    static String gibInvoiceTypeCode(String t) {
        if (t == null || t.isBlank()) {
            return "SATIS";
        }
        String u = t.trim().toUpperCase(java.util.Locale.ROOT).replaceAll("[ _\\-]", "");
        return switch (u) {
            case "SATIS", "SATİS" -> "SATIS";
            case "IADE", "İADE" -> "IADE";
            case "TEVKIFAT", "TEVKİFAT" -> "TEVKIFAT";
            case "ISTISNA", "İSTISNA", "İSTİSNA" -> "ISTISNA";
            case "OZELMATRAH", "ÖZELMATRAH" -> "OZELMATRAH";
            case "IHRACKAYITLI", "İHRACKAYITLI" -> "IHRACKAYITLI";
            case "KOMISYONCU" -> "KOMISYONCU";
            case "SGK" -> "SGK";
            default -> u;
        };
    }

    /**
     * bkz. PROGRESS madde 153 - GİB reddi: "SCHEMATRON KONTROL SONUCU HATALI ... cbc:ID elemanı
     * 'ABC2009123456789' formatında olmalıdır." UBL-TR Şematron kuralı {@code /Invoice/cbc:ID} için:
     * {@code [A-Z0-9]{3}} (seri) + {@code [0-9]{4}} (yıl) + {@code [0-9]{9}} (sıra no) = 16 karakter,
     * tire/boşluk YOK. Sistemin iç fatura no'su ("FAT-2026-000086") bu kanonik forma çevrilir:
     * harf öneki 3 karaktere tamamlanır, yıl {@code issueDate}'ten alınır (numaradaki yıl bloğu
     * ayıklanır), kalan rakamlar son 9 haneye sıfır-dolgulanır. Zaten kanonik ise dokunulmaz.
     */
    public static String gibInvoiceSerialId(String raw, LocalDate issueDate) {
        String year = String.valueOf(issueDate != null ? issueDate.getYear() : java.time.Year.now().getValue());
        String compact = raw == null ? "" : raw.trim().toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (compact.matches("[A-Z0-9]{3}[0-9]{13}")) {
            return compact;
        }
        String letters = raw == null ? "" : raw.replaceAll("[^A-Za-z]", "").toUpperCase(java.util.Locale.ROOT);
        String prefix = letters.length() >= 3 ? letters.substring(0, 3) : (letters + "SRP").substring(0, 3);
        String digits = raw == null ? "" : raw.replaceAll("\\D", "");
        if (digits.startsWith(year) && digits.length() > year.length()) {
            digits = digits.substring(year.length());
        } else {
            digits = digits.replaceFirst("(19|20)\\d{2}", "");
        }
        long seq;
        try {
            // Rakamsız iç numara aynı GİB numarasına (…000000000) çakışmasın: numaranın deterministik özetinden sıra üretilir.
            seq = digits.isEmpty() ? Math.floorMod(String.valueOf(raw).hashCode(), 1_000_000_000L)
                    : Long.parseLong(digits.length() > 9 ? digits.substring(digits.length() - 9) : digits);
        } catch (NumberFormatException e) {
            seq = Math.floorMod(String.valueOf(raw).hashCode(), 1_000_000_000L);
        }
        return prefix + year + String.format("%09d", seq);
    }

    /** bkz. PROGRESS madde 153 - GİB Şematron'un {@code <cac:BillingReference>} zorunlu kıldığı
     * iade fatura tipleri. Ham ya da kanonik değer verilebilir ({@code IADE}, {@code TEVKIFAT_IADE}
     * vb. içeride normalize edilir). */
    public static boolean isReturnType(String invoiceTypeCode) {
        String c = gibInvoiceTypeCode(invoiceTypeCode);
        return switch (c) {
            case "IADE", "TEVKIFATIADE", "YTBTEVKIFATIADE", "YTBIADE" -> true;
            default -> false;
        };
    }

    public static String newUuid() {
        return java.util.UUID.randomUUID().toString();
    }

    public static LocalDateTime now() {
        return LocalDateTime.now();
    }
}
