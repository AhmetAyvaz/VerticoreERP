package com.serp.service.einvoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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

    /** Belge tarafı (satıcı/alıcı). */
    public record Party(String taxNumber, String name, String taxOffice, String address,
                        String country, String city, String district) {
        public Party {
            taxNumber = blankToDash(taxNumber);
            name = blankToDash(name);
            taxOffice = blankToDash(taxOffice);
            address = blankToDash(address);
        }
        /** Geriye uyumlu 4 arg kurucu. */
        public Party(String taxNumber, String name, String taxOffice, String address) {
            this(taxNumber, name, taxOffice, address, "Türkiye", null, null);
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
            BigDecimal specialTaxTotal, BigDecimal accommodationTaxTotal) {

        /** Geriye-uyumlu (madde 135 öncesi) - özel vergisiz. */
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
                    orderNumber, orderDate, despatchNumber, despatchDate, notes, null, null);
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
                .append("         xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">\n");
        xml.append("  <cbc:UBLVersionID>2.1</cbc:UBLVersionID>\n");
        xml.append("  <cbc:CustomizationID>TR1.2</cbc:CustomizationID>\n");
        xml.append("  <cbc:ProfileID>").append(esc(d.profileId() == null ? "TEMELFATURA" : d.profileId())).append("</cbc:ProfileID>\n");
        xml.append("  <cbc:ID>").append(esc(d.documentId())).append("</cbc:ID>\n");
        xml.append("  <cbc:UUID>").append(esc(d.uuid())).append("</cbc:UUID>\n");
        xml.append("  <cbc:IssueDate>").append(d.issueDate()).append("</cbc:IssueDate>\n");
        xml.append("  <cbc:InvoiceTypeCode>").append(esc(d.invoiceTypeCode() == null ? "SATIS" : d.invoiceTypeCode())).append("</cbc:InvoiceTypeCode>\n");
        if (d.notes() != null && !d.notes().isBlank()) {
            xml.append("  <cbc:Note>").append(esc(d.notes())).append("</cbc:Note>\n");
        }
        xml.append("  <cbc:DocumentCurrencyCode>").append(esc(currency)).append("</cbc:DocumentCurrencyCode>\n");
        xml.append("  <cbc:LineCountNumeric>").append(d.lines().size()).append("</cbc:LineCountNumeric>\n");
        if (d.exchangeRate() != null && d.exchangeRate().signum() > 0 && !"TRY".equals(currency)) {
            xml.append("  <cac:PricingExchangeRate>\n")
               .append("    <cbc:SourceCurrencyCode>").append(esc(currency)).append("</cbc:SourceCurrencyCode>\n")
               .append("    <cbc:TargetCurrencyCode>TRY</cbc:TargetCurrencyCode>\n")
               .append("    <cbc:CalculationRate>").append(rate(d.exchangeRate())).append("</cbc:CalculationRate>\n")
               .append("  </cac:PricingExchangeRate>\n");
        }
        // Sipariş / İrsaliye referansı
        if (d.orderNumber() != null && !d.orderNumber().isBlank()) {
            xml.append("  <cac:OrderReference><cbc:ID>").append(esc(d.orderNumber())).append("</cbc:ID>")
               .append(d.orderDate() != null ? "<cbc:IssueDate>" + d.orderDate() + "</cbc:IssueDate>" : "")
               .append("</cac:OrderReference>\n");
        }
        if (d.despatchNumber() != null && !d.despatchNumber().isBlank()) {
            xml.append("  <cac:DespatchDocumentReference><cbc:ID>").append(esc(d.despatchNumber())).append("</cbc:ID>")
               .append(d.despatchDate() != null ? "<cbc:IssueDate>" + d.despatchDate() + "</cbc:IssueDate>" : "")
               .append("</cac:DespatchDocumentReference>\n");
        }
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

        // KDV toplamı
        xml.append("  <cac:TaxTotal>\n");
        xml.append("    <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.vatTotal())).append("</cbc:TaxAmount>\n");
        xml.append("    <cac:TaxSubtotal>\n");
        xml.append("      <cbc:TaxableAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.netTotal())).append("</cbc:TaxableAmount>\n");
        xml.append("      <cbc:TaxAmount currencyID=\"").append(esc(currency)).append("\">").append(money(d.vatTotal())).append("</cbc:TaxAmount>\n");
        xml.append("      <cac:TaxCategory><cac:TaxScheme><cbc:Name>KDV</cbc:Name><cbc:TaxTypeCode>0015</cbc:TaxTypeCode></cac:TaxScheme></cac:TaxCategory>\n");
        xml.append("    </cac:TaxSubtotal>\n");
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

        // e-Arşiv internet satışı bloğu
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

        xml.append("</Invoice>\n");
        return xml.toString();
    }

    /** UBL-TR {@code DespatchAdvice} XML'i (e-İrsaliye). */
    public String buildDespatchAdviceXml(
            String documentId, String uuid, LocalDate issueDate, String currency,
            Party sender, Party receiver, List<Line> lines) {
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
        StringBuilder sb = new StringBuilder(768);
        sb.append("  <cac:InvoiceLine>\n");
        sb.append("    <cbc:ID>").append(lineNo).append("</cbc:ID>\n");
        sb.append("    <cbc:InvoicedQuantity unitCode=\"C62\">").append(qty(l.quantity())).append("</cbc:InvoicedQuantity>\n");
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
        sb.append("      <cac:SellersItemIdentification><cbc:ID>").append(esc(l.stockCode())).append("</cbc:ID></cac:SellersItemIdentification>\n");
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
        sb.append("      <cbc:BaseQuantity unitCode=\"C62\">1</cbc:BaseQuantity>\n");
        sb.append("    </cac:Price>\n");
        sb.append("  </cac:InvoiceLine>\n");
        return sb.toString();
    }

    private String partyBlock(String tag, Party party) {
        StringBuilder sb = new StringBuilder(512);
        String schemeId = party.taxNumber() != null && party.taxNumber().length() == 11 ? "TCKN" : "VKN";
        sb.append("  <").append(tag).append(">\n");
        sb.append("    <cac:Party>\n");
        sb.append("      <cac:PartyIdentification><cbc:ID schemeID=\"").append(schemeId).append("\">")
                .append(esc(party.taxNumber())).append("</cbc:ID></cac:PartyIdentification>\n");
        sb.append("      <cac:PartyName><cbc:Name>").append(esc(party.name())).append("</cbc:Name></cac:PartyName>\n");
        sb.append("      <cac:PostalAddress><cbc:StreetName>").append(esc(party.address())).append("</cbc:StreetName>");
        if (party.city() != null) {
            sb.append("<cbc:CitySubdivisionName>").append(esc(blankToDash(party.district()))).append("</cbc:CitySubdivisionName>")
              .append("<cbc:CityName>").append(esc(party.city())).append("</cbc:CityName>");
        }
        sb.append("<cac:Country><cbc:Name>").append(esc(party.country() == null ? "Türkiye" : party.country())).append("</cbc:Name></cac:Country>");
        sb.append("</cac:PostalAddress>\n");
        sb.append("      <cac:PartyTaxScheme><cac:TaxScheme><cbc:Name>").append(esc(party.taxOffice())).append("</cbc:Name></cac:TaxScheme></cac:PartyTaxScheme>\n");
        sb.append("    </cac:Party>\n");
        sb.append("  </").append(tag).append(">\n");
        return sb.toString();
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
     * bkz. "Tüm e-Dönüşüm Modülleri" 2 - e-SMM / e-Müstahsil Makbuzu için UBL-TR belge. GİB'in
     * SelfEmployedInvoice / ProducerReceipt kabusuna tam uyum (XSD/Şematron) sonraki fazdadır;
     * bu, Invoice şablonu üzerinden yapılandırılmış, well-formed, GVK 94 stopajlı bir belgedir.
     *
     * @param smm  {@code true} = e-SMM (KDV var), {@code false} = e-Müstahsil (KDV yok)
     * @param sellerIsCompany  belgeyi düzenleyen firma (SMM'de hizmeti ALAN, makbuzu düzenleyen)
     * @param party  serbest meslek erbabı / çiftçi (TCKN)
     */
    public String buildProfessionalReceiptXml(String documentId, String uuid, LocalDate issueDate, boolean smm,
            Party sellerIsCompany, Party party, String description,
            BigDecimal gross, BigDecimal vatRate, BigDecimal vatAmount,
            BigDecimal withholdingAmount, BigDecimal netPayable) {
        String typeCode = smm ? "SERBESTMESLEKMAKBUZU" : "MUSTAHSILMAKBUZU";
        Line line = new Line(
                smm ? "SMM" : "MSM", blankToDash(description == null ? (smm ? "Serbest meslek hizmeti" : "Zirai ürün alımı") : description),
                "C62", BigDecimal.ONE, gross, gross,
                smm ? nz(vatRate) : BigDecimal.ZERO, smm ? nz(vatAmount) : BigDecimal.ZERO,
                null,
                smm ? "0011" : "0012",   // GVK 94 - serbest meslek / zirai kazanç tevkifat kodları
                null, null, null, null, null, null, null);
        InvoiceUbl d = new InvoiceUbl(documentId, uuid, issueDate, typeCode, "TEMELFATURA", "TRY",
                null, sellerIsCompany, party, List.of(line),
                gross, smm ? nz(vatAmount) : BigDecimal.ZERO, netPayable,
                nz(withholdingAmount), BigDecimal.ZERO,
                null, null, null, null, null, null, null, null, null,
                description);
        return buildInvoiceXml(d);
    }

    public static String newUuid() {
        return java.util.UUID.randomUUID().toString();
    }

    public static LocalDateTime now() {
        return LocalDateTime.now();
    }
}
