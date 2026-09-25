package com.serp.service.einvoice.inbound;

import com.serp.service.BusinessRuleViolationException;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * bkz. PROGRESS madde 156 - gelen UBL-TR 2.1 e-Fatura / e-Arşiv ({@code Invoice}) ve e-İrsaliye
 * ({@code DespatchAdvice}) XML'ini {@link ParsedEDocument}'e çevirir. {@link com.serp.service.einvoice.UblXmlBuilder}'ın
 * TERS yönü.
 *
 * <p>Namespace-agnostik: entegratörler cbc/cac önek adlarını değiştirebildiğinden DOM ağacında
 * {@code getLocalName()} ile eşleşir (XPath namespace binding'ine bağlı kalınmaz). XXE kapalı.
 */
@Component
public class UblInboundParser {

    private static final Logger log = LoggerFactory.getLogger(UblInboundParser.class);

    // ─────────────────────────────── e-Fatura / e-Arşiv ───────────────────────────────

    public ParsedEDocument.Invoice parseInvoice(String ublXml) {
        Element root = rootOf(ublXml);
        if (!"Invoice".equals(root.getLocalName())) {
            throw new BusinessRuleViolationException(
                    "Beklenen kök öğe 'Invoice' değil: <" + root.getLocalName() + ">");
        }

        String uuid = text(child(root, "UUID"));
        String documentNumber = text(child(root, "ID"));
        LocalDate issueDate = date(text(child(root, "IssueDate")));
        String profileId = text(child(root, "ProfileID"));
        String typeCode = text(child(root, "InvoiceTypeCode"));
        String currency = orDefault(text(child(root, "DocumentCurrencyCode")), "TRY");
        String note = joinNotes(children(root, "Note"));

        Element supplierParty = descendant(root, "AccountingSupplierParty");
        Element customerParty = descendant(root, "AccountingCustomerParty");

        String orderNumber = text(descendantIn(child(root, "OrderReference"), "ID"));
        String despatchNumber = text(descendantIn(child(root, "DespatchDocumentReference"), "ID"));

        Element legalTotal = descendant(root, "LegalMonetaryTotal");
        BigDecimal lineExtension = decimal(text(childIn(legalTotal, "LineExtensionAmount")));
        BigDecimal taxExclusive = decimal(text(childIn(legalTotal, "TaxExclusiveAmount")));
        BigDecimal taxInclusive = decimal(text(childIn(legalTotal, "TaxInclusiveAmount")));
        BigDecimal payable = decimal(text(childIn(legalTotal, "PayableAmount")));

        BigDecimal taxTotal = BigDecimal.ZERO;
        BigDecimal withholdingTotal = BigDecimal.ZERO;
        for (Element taxTotalEl : childElements(root, "TaxTotal")) {
            BigDecimal amount = decimal(text(childIn(taxTotalEl, "TaxAmount")));
            if (amount == null) {
                continue;
            }
            // Tevkifat TaxTotal'ı UBL-TR'de WithholdingTaxTotal öğesindedir; klasik KDV TaxTotal ayrı.
            taxTotal = taxTotal.add(amount);
        }
        for (Element wht : childElements(root, "WithholdingTaxTotal")) {
            BigDecimal amount = decimal(text(childIn(wht, "TaxAmount")));
            if (amount != null) {
                withholdingTotal = withholdingTotal.add(amount);
            }
        }

        List<ParsedEDocument.Line> lines = new ArrayList<>();
        for (Element lineEl : childElements(root, "InvoiceLine")) {
            lines.add(parseLine(lineEl, "InvoicedQuantity"));
        }
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("Gelen faturada hiç kalem (cac:InvoiceLine) bulunamadı.");
        }

        return new ParsedEDocument.Invoice(
                uuid, documentNumber, issueDate, upper(profileId), upper(typeCode), currency,
                parseParty(supplierParty), parseParty(customerParty),
                orderNumber, despatchNumber,
                lineExtension, taxExclusive, taxInclusive, payable,
                nz(taxTotal), nz(withholdingTotal), lines, note,
                text(descendantIn(descendant(root, "BillingReference"), "ID")));
    }

    // ─────────────────────────────── e-İrsaliye ───────────────────────────────

    public ParsedEDocument.Despatch parseDespatch(String ublXml) {
        Element root = rootOf(ublXml);
        if (!"DespatchAdvice".equals(root.getLocalName())) {
            throw new BusinessRuleViolationException(
                    "Beklenen kök öğe 'DespatchAdvice' değil: <" + root.getLocalName() + ">");
        }

        String uuid = text(child(root, "UUID"));
        String documentNumber = text(child(root, "ID"));
        LocalDate issueDate = date(text(child(root, "IssueDate")));
        String profileId = text(child(root, "ProfileID"));
        String note = joinNotes(children(root, "Note"));
        String orderNumber = text(descendantIn(child(root, "OrderReference"), "ID"));

        Element despatchSupplier = descendant(root, "DespatchSupplierParty");
        Element deliveryCustomer = descendant(root, "DeliveryCustomerParty");

        Element shipment = descendant(root, "Shipment");
        LocalDate actualDespatch = null;
        String carrierName = null;
        String carrierVkn = null;
        String plate = null;
        if (shipment != null) {
            Element delivery = descendant(shipment, "Delivery");
            if (delivery != null) {
                actualDespatch = date(text(descendantIn(delivery, "ActualDespatchDate")));
                if (actualDespatch == null) {
                    actualDespatch = date(text(descendantIn(delivery, "ActualDeliveryDate")));
                }
            }
            Element transportHandlingUnit = descendant(shipment, "TransportHandlingUnit");
            Element transportEquipment = transportHandlingUnit == null
                    ? descendant(shipment, "TransportEquipment")
                    : descendant(transportHandlingUnit, "TransportEquipment");
            if (transportEquipment != null) {
                plate = text(childIn(transportEquipment, "ID"));
            }
            Element carrierParty = descendant(shipment, "CarrierParty");
            if (carrierParty != null) {
                ParsedEDocument.Party cp = parseParty(carrierParty);
                carrierName = cp.title();
                carrierVkn = cp.vknTckn();
            }
        }

        List<ParsedEDocument.Line> lines = new ArrayList<>();
        for (Element lineEl : childElements(root, "DespatchLine")) {
            lines.add(parseLine(lineEl, "DeliveredQuantity"));
        }
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("Gelen irsaliyede hiç kalem (cac:DespatchLine) bulunamadı.");
        }

        return new ParsedEDocument.Despatch(
                uuid, documentNumber, issueDate, upper(profileId),
                parseParty(despatchSupplier), parseParty(deliveryCustomer),
                orderNumber, actualDespatch, carrierName, carrierVkn, plate, lines, note);
    }

    // ─────────────────────────────── ortak ───────────────────────────────

    private ParsedEDocument.Party parseParty(Element partyWrapper) {
        if (partyWrapper == null) {
            return new ParsedEDocument.Party(null, null, null, null, null);
        }
        Element party = descendant(partyWrapper, "Party");
        if (party == null) {
            party = partyWrapper;
        }

        String vknTckn = null;
        for (Element idEl : descendants(party, "PartyIdentification")) {
            Element id = childIn(idEl, "ID");
            if (id == null) {
                continue;
            }
            String scheme = upper(id.getAttribute("schemeID"));
            if ("VKN".equals(scheme) || "TCKN".equals(scheme) || "VKN_TCKN".equals(scheme)) {
                vknTckn = text(id);
                break;
            }
            if (vknTckn == null) {
                vknTckn = text(id); // schemeID yoksa ilk kimliği al
            }
        }

        String title = text(descendantIn(descendant(party, "PartyName"), "Name"));
        if (title == null) {
            // gerçek kişi: cac:Person/cbc:FirstName + FamilyName
            Element person = descendant(party, "Person");
            if (person != null) {
                title = (orDefault(text(childIn(person, "FirstName")), "")
                        + " " + orDefault(text(childIn(person, "FamilyName")), "")).trim();
                if (title.isBlank()) {
                    title = null;
                }
            }
        }

        String taxOffice = null;
        for (Element taxScheme : descendants(party, "TaxScheme")) {
            String name = text(childIn(taxScheme, "Name"));
            if (name != null && !name.isBlank()) {
                taxOffice = name;
                break;
            }
        }

        Element postal = descendant(party, "PostalAddress");
        String address = null;
        String country = null;
        if (postal != null) {
            address = (orDefault(text(childIn(postal, "StreetName")), "")
                    + " " + orDefault(text(childIn(postal, "CitySubdivisionName")), "")
                    + " " + orDefault(text(childIn(postal, "CityName")), "")).trim();
            if (address.isBlank()) {
                address = null;
            }
            country = text(descendantIn(descendant(postal, "Country"), "Name"));
        }

        return new ParsedEDocument.Party(digitsOnly(vknTckn), trimTo(title, 300), trimTo(taxOffice, 120),
                trimTo(address, 500), country);
    }

    private ParsedEDocument.Line parseLine(Element lineEl, String qtyElementName) {
        BigDecimal quantity = decimal(text(childIn(lineEl, qtyElementName)));
        String unitCode = attr(childIn(lineEl, qtyElementName), "unitCode");
        BigDecimal lineExtension = decimal(text(childIn(lineEl, "LineExtensionAmount")));

        Element price = descendant(lineEl, "Price");
        BigDecimal unitPrice = price == null ? null : decimal(text(childIn(price, "PriceAmount")));

        Element item = descendant(lineEl, "Item");
        String name = item == null ? null : text(descendantIn(item, "Name"));
        String sellerCode = null;
        String buyerCode = null;
        String gtin = null;
        if (item != null) {
            sellerCode = text(descendantIn(descendant(item, "SellersItemIdentification"), "ID"));
            buyerCode = text(descendantIn(descendant(item, "BuyersItemIdentification"), "ID"));
            Element std = descendant(item, "StandardItemIdentification");
            if (std != null) {
                gtin = text(childIn(std, "ID"));
            }
        }

        // KDV: cac:TaxTotal/cac:TaxSubtotal (oran + tutar)
        BigDecimal vatRate = null;
        BigDecimal vatAmount = null;
        Element taxTotal = descendant(lineEl, "TaxTotal");
        if (taxTotal != null) {
            vatAmount = decimal(text(childIn(taxTotal, "TaxAmount")));
            Element subtotal = descendant(taxTotal, "TaxSubtotal");
            if (subtotal != null) {
                vatRate = decimal(text(childIn(subtotal, "Percent")));
                if (vatAmount == null) {
                    vatAmount = decimal(text(childIn(subtotal, "TaxAmount")));
                }
            }
        }

        // İskonto: cac:AllowanceCharge (ChargeIndicator=false)
        BigDecimal discountRate = null;
        BigDecimal discountAmount = null;
        for (Element ac : childElements(lineEl, "AllowanceCharge")) {
            if (!"false".equalsIgnoreCase(text(childIn(ac, "ChargeIndicator")))) {
                continue;
            }
            BigDecimal amt = decimal(text(childIn(ac, "Amount")));
            BigDecimal factor = decimal(text(childIn(ac, "MultiplierFactorNumeric")));
            if (amt != null) {
                discountAmount = discountAmount == null ? amt : discountAmount.add(amt);
            }
            if (factor != null) {
                // UBL'de 0-1 oran; %'ye çevir
                BigDecimal pct = factor.compareTo(BigDecimal.ONE) <= 0
                        ? factor.multiply(BigDecimal.valueOf(100))
                        : factor;
                discountRate = discountRate == null ? pct : discountRate.add(pct);
            }
        }

        String note = joinNotes(children(lineEl, "Note"));

        return new ParsedEDocument.Line(
                trimTo(sellerCode, 60), trimTo(buyerCode, 60), trimTo(gtin, 20),
                trimTo(orDefault(name, "(ürün adı yok)"), 300),
                quantity, orDefault(unitCode, "C62"), unitPrice, lineExtension,
                vatRate, vatAmount, discountRate, discountAmount, note);
    }

    // ─────────────────────────────── DOM yardımcıları ───────────────────────────────

    private Element rootOf(String xml) {
        if (xml == null || xml.isBlank()) {
            throw new BusinessRuleViolationException("Boş UBL XML.");
        }
        try {
            return parse(xml.trim());
        } catch (org.xml.sax.SAXParseException first) {
            // bkz. gerçek Uyumsoft gelen belgeleri - serbest-metin alanlarda kaçırılmamış '&'
            // ("... A & B ..."). Geçerli varlık başvurusu OLMAYAN çıplak '&' → '&amp;' yapıp yeniden dene.
            String repaired = BARE_AMP.matcher(xml.trim()).replaceAll("&amp;");
            if (!repaired.equals(xml.trim())) {
                try {
                    return parse(repaired);
                } catch (Exception ignored) {
                    // ilk hatayı bildir
                }
            }
            log.warn("UBL ayrıştırma hatası: {}", first.toString());
            throw new BusinessRuleViolationException("Gelen belge geçerli bir XML/UBL değil: " + first.getMessage());
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            log.warn("UBL ayrıştırma hatası: {}", e.toString());
            throw new BusinessRuleViolationException("Gelen belge geçerli bir XML/UBL değil: " + e.getMessage());
        }
    }

    private static final java.util.regex.Pattern BARE_AMP =
            java.util.regex.Pattern.compile("&(?!(?:amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)");

    private Element parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        Document doc = builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        doc.getDocumentElement().normalize();
        return doc.getDocumentElement();
    }

    /** Doğrudan çocuk öğe (ilk eşleşen local-name). */
    private static Element child(Element parent, String localName) {
        if (parent == null) {
            return null;
        }
        NodeList kids = parent.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            Node n = kids.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && localName.equals(n.getLocalName())) {
                return (Element) n;
            }
        }
        return null;
    }

    private static Element childIn(Element parent, String localName) {
        return child(parent, localName);
    }

    /** Tüm doğrudan çocuk öğeler (belirtilen local-name). */
    private static List<Element> childElements(Element parent, String localName) {
        List<Element> out = new ArrayList<>();
        if (parent == null) {
            return out;
        }
        NodeList kids = parent.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            Node n = kids.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && localName.equals(n.getLocalName())) {
                out.add((Element) n);
            }
        }
        return out;
    }

    private static List<Element> children(Element parent, String localName) {
        return childElements(parent, localName);
    }

    /** İlk torun öğe (BFS, local-name). */
    private static Element descendant(Element root, String localName) {
        if (root == null) {
            return null;
        }
        NodeList all = root.getElementsByTagNameNS("*", localName);
        return all.getLength() > 0 ? (Element) all.item(0) : null;
    }

    private static Element descendantIn(Element root, String localName) {
        return descendant(root, localName);
    }

    /** Tüm torun öğeler (local-name). */
    private static List<Element> descendants(Element root, String localName) {
        List<Element> out = new ArrayList<>();
        if (root == null) {
            return out;
        }
        NodeList all = root.getElementsByTagNameNS("*", localName);
        for (int i = 0; i < all.getLength(); i++) {
            out.add((Element) all.item(i));
        }
        return out;
    }

    private static String text(Element el) {
        if (el == null) {
            return null;
        }
        String t = el.getTextContent();
        return t == null || t.isBlank() ? null : t.trim();
    }

    private static String attr(Element el, String name) {
        if (el == null) {
            return null;
        }
        String v = el.getAttribute(name);
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String joinNotes(List<Element> notes) {
        if (notes == null || notes.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (Element n : notes) {
            String t = text(n);
            if (t != null) {
                parts.add(t);
            }
        }
        return parts.isEmpty() ? null : String.join(" | ", parts);
    }

    private static BigDecimal decimal(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(s.trim().replace(",", "."));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim().substring(0, Math.min(10, s.trim().length())));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String upper(String s) {
        return s == null ? null : s.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static String digitsOnly(String s) {
        if (s == null) {
            return null;
        }
        String d = s.replaceAll("\\D", "");
        return d.isBlank() ? null : d;
    }

    private static String orDefault(String s, String dflt) {
        return s == null || s.isBlank() ? dflt : s;
    }

    private static String trimTo(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public static Optional<BigDecimal> optional(BigDecimal v) {
        return Optional.ofNullable(v);
    }
}
