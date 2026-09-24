package com.serp.service.einvoice;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * bkz. PROGRESS madde 153 (Faz 2 — Uyumsoft e-Dönüşüm). GİB'in kabul ettiği örnek e-Faturaya
 * (ZZZ2026000000013) göre UBL-TR yapısı: {@code ext:UBLExtensions}, {@code cbc:CopyIndicator},
 * {@code cbc:IssueTime}, {@code cac:Signature}, KDV oranı başına {@code cac:TaxSubtotal} +
 * {@code cbc:Percent}, UN/ECE birim kodu. Ağ / Spring YOK.
 */
class UblXmlBuilderTest {

    private final UblXmlBuilder builder = new UblXmlBuilder();

    private static UblXmlBuilder.Party seller() {
        return new UblXmlBuilder.Party("9000068418", "MusteriPro Sanayi ve Ticaret A.Ş.", "Esenler V.D.",
                "Yıldız Teknik Üniversitesi Davutpaşa Kampüsü Teknopark B Blok", "Türkiye", "İstanbul", "Esenler",
                "34220", "02120000000", null, "info@musteripro.example", "www.musteripro.example");
    }

    private static UblXmlBuilder.Party customer() {
        return new UblXmlBuilder.Party("1234567801", "Demo Müşteri A.Ş.", "Esenler V.D.",
                "Bir cadde No:1", "Türkiye", "İstanbul", "Merkez");
    }

    private UblXmlBuilder.InvoiceUbl invoice(List<UblXmlBuilder.Line> lines,
            BigDecimal net, BigDecimal vat, BigDecimal grand) {
        return new UblXmlBuilder.InvoiceUbl(
                "ZZZ2026000000013", "48bbdab3-6715-4f58-a569-1325348e89da", LocalDate.of(2026, 7, 17),
                "SATIS", "TEMELFATURA", "TRY", null,
                seller(), customer(), lines,
                net, vat, grand, BigDecimal.ZERO, BigDecimal.ZERO,
                null, null, null, null, null,
                null, null, null, null, null);
    }

    @Test
    void producesUblTrMandatoryHeaderInGibAcceptedOrder() {
        var line = new UblXmlBuilder.Line("152004000703", "Demo Ürün", "Adet",
                new BigDecimal("10"), new BigDecimal("15500.00"),
                new BigDecimal("155000.00"), new BigDecimal("20"), new BigDecimal("31000.00"));
        String xml = builder.buildInvoiceXml(invoice(List.of(line),
                new BigDecimal("155000.00"), new BigDecimal("31000.00"), new BigDecimal("186000.00")));

        assertThat(xml).contains("xmlns:ext=\"urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2\"");
        assertThat(xml).contains("<ext:UBLExtensions>");
        assertThat(xml.indexOf("<ext:UBLExtensions>")).isLessThan(xml.indexOf("<cbc:UBLVersionID>"));
        assertThat(xml).contains("<cbc:CustomizationID>TR1.2</cbc:CustomizationID>");
        assertThat(xml).contains("<cbc:ProfileID>TEMELFATURA</cbc:ProfileID>");
        assertThat(xml.indexOf("<cbc:ID>")).isLessThan(xml.indexOf("<cbc:CopyIndicator>false</cbc:CopyIndicator>"));
        assertThat(xml.indexOf("<cbc:CopyIndicator>")).isLessThan(xml.indexOf("<cbc:UUID>"));
        assertThat(xml.indexOf("<cbc:IssueDate>")).isLessThan(xml.indexOf("<cbc:IssueTime>"));
        assertThat(xml).contains("<cbc:IssueTime>12:00:00</cbc:IssueTime>");

        // cac:Signature — schemeID VKN_TCKN + belge referansı; AccountingSupplierParty'den ÖNCE
        assertThat(xml).contains("<cbc:ID schemeID=\"VKN_TCKN\">9000068418</cbc:ID>");
        assertThat(xml).contains("<cbc:URI>#ZZZ2026000000013</cbc:URI>");
        assertThat(xml.indexOf("<cac:Signature>")).isLessThan(xml.indexOf("<cac:AccountingSupplierParty>"));
        assertThat(xml.indexOf("<cac:AccountingSupplierParty>")).isLessThan(xml.indexOf("<cac:AccountingCustomerParty>"));

        // PostalAddress zorunlu alanları + iletişim
        assertThat(xml).contains("<cbc:CityName>İstanbul</cbc:CityName>");
        assertThat(xml).contains("<cbc:CitySubdivisionName>Esenler</cbc:CitySubdivisionName>");
        assertThat(xml).contains("<cbc:ElectronicMail>info@musteripro.example</cbc:ElectronicMail>");

        // header TaxSubtotal Percent içerir + KDV şeması
        assertThat(xml).contains("<cbc:Percent>20</cbc:Percent>");
        assertThat(xml).contains("<cbc:TaxTypeCode>0015</cbc:TaxTypeCode>");
        assertThat(xml).contains("<cbc:PayableAmount currencyID=\"TRY\">186000.00</cbc:PayableAmount>");

        // birim kodu + fiyat
        assertThat(xml).contains("<cbc:InvoicedQuantity unitCode=\"C62\">10</cbc:InvoicedQuantity>");
        assertThat(xml).contains("<cbc:PriceAmount currencyID=\"TRY\">15500.00</cbc:PriceAmount>");
        assertThat(xml).contains("<cac:SellersItemIdentification><cbc:ID>152004000703</cbc:ID></cac:SellersItemIdentification>");
        assertThat(xml).endsWith("</Invoice>\n");
    }

    @Test
    void groupsTaxSubtotalPerVatRateAndMapsUnitCode() {
        var l20 = new UblXmlBuilder.Line("A", "Yüzde 20", "Kg",
                new BigDecimal("1"), new BigDecimal("100"), new BigDecimal("100.00"),
                new BigDecimal("20"), new BigDecimal("20.00"));
        var l10 = new UblXmlBuilder.Line("B", "Yüzde 10", "Adet",
                new BigDecimal("1"), new BigDecimal("100"), new BigDecimal("100.00"),
                new BigDecimal("10"), new BigDecimal("10.00"));
        String xml = builder.buildInvoiceXml(invoice(List.of(l20, l10),
                new BigDecimal("200.00"), new BigDecimal("30.00"), new BigDecimal("230.00")));

        String header = xml.substring(xml.indexOf("<cac:TaxTotal>"), xml.indexOf("<cac:InvoiceLine>"));
        assertThat(header).contains("<cbc:Percent>20</cbc:Percent>");
        assertThat(header).contains("<cbc:Percent>10</cbc:Percent>");
        // 2 ayrı TaxSubtotal (split ile parça sayısı = subtotal + 1)
        assertThat(header.split("<cac:TaxSubtotal>", -1)).hasSize(3);
        assertThat(xml).contains("unitCode=\"KGM\"");
    }

    @Test
    void skipsEmptySellersItemIdentificationWhenStockCodeBlank() {
        var line = new UblXmlBuilder.Line(null, "Kodsuz ürün", "Adet",
                new BigDecimal("1"), new BigDecimal("10"), new BigDecimal("10.00"),
                new BigDecimal("20"), new BigDecimal("2.00"));
        String xml = builder.buildInvoiceXml(invoice(List.of(line),
                new BigDecimal("10.00"), new BigDecimal("2.00"), new BigDecimal("12.00")));
        assertThat(xml).doesNotContain("<cbc:ID></cbc:ID>");
        assertThat(xml).doesNotContain("<cac:SellersItemIdentification>");
    }

    @Test
    void gibProfileIdNormalizesInternalValues() {
        assertThat(UblXmlBuilder.gibProfileId("TEMEL_FATURA")).isEqualTo("TEMELFATURA");
        assertThat(UblXmlBuilder.gibProfileId("TICARI_FATURA")).isEqualTo("TICARIFATURA");
        assertThat(UblXmlBuilder.gibProfileId("EARSIV_FATURA")).isEqualTo("EARSIVFATURA");
        assertThat(UblXmlBuilder.gibProfileId("TEMELFATURA")).isEqualTo("TEMELFATURA");
        assertThat(UblXmlBuilder.gibProfileId(null)).isEqualTo("TEMELFATURA");
        assertThat(UblXmlBuilder.gibInvoiceTypeCode("SATIS")).isEqualTo("SATIS");
        assertThat(UblXmlBuilder.gibInvoiceTypeCode("OZEL_MATRAH")).isEqualTo("OZELMATRAH");
        assertThat(UblXmlBuilder.gibInvoiceTypeCode(null)).isEqualTo("SATIS");
    }

    @Test
    void buildInvoiceXmlEmitsCanonicalProfileId() {
        var line = new UblXmlBuilder.Line("A", "Ürün", "Adet",
                new BigDecimal("1"), new BigDecimal("100"), new BigDecimal("100.00"),
                new BigDecimal("20"), new BigDecimal("20.00"));
        var d = new UblXmlBuilder.InvoiceUbl(
                "FAT-1", "uuid-1", LocalDate.of(2026, 9, 8), "SATIS", "TEMEL_FATURA", "TRY", null,
                seller(), customer(), List.of(line),
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null,
                null, null, null, null, null);
        String xml = builder.buildInvoiceXml(d);
        assertThat(xml).contains("<cbc:ProfileID>TEMELFATURA</cbc:ProfileID>");
        assertThat(xml).doesNotContain("TEMEL_FATURA");
    }

    @Test
    void digitlessInternalNumbersGetDistinctDeterministicGibIds() {
        String a = UblXmlBuilder.gibInvoiceSerialId("SATIS-A", LocalDate.of(2026, 1, 5));
        String b = UblXmlBuilder.gibInvoiceSerialId("SATIS-B", LocalDate.of(2026, 1, 5));
        assertThat(a).matches("[A-Z0-9]{3}[0-9]{13}").isNotEqualTo(b);
        assertThat(a).isEqualTo(UblXmlBuilder.gibInvoiceSerialId("SATIS-A", LocalDate.of(2026, 1, 5)));
    }

    @Test
    void gibInvoiceSerialIdMatchesSchematronFormat() {
        // GİB Şematron: [A-Z0-9]{3} + yıl(4) + sıra(9) = 16 hane, tire yok
        assertThat(UblXmlBuilder.gibInvoiceSerialId("FAT-2026-000086", LocalDate.of(2026, 9, 8)))
                .isEqualTo("FAT2026000000086")
                .matches("[A-Z0-9]{3}[0-9]{13}");
        // zaten kanonik → dokunma (idempotent)
        assertThat(UblXmlBuilder.gibInvoiceSerialId("ZZZ2026000000013", LocalDate.of(2026, 7, 17)))
                .isEqualTo("ZZZ2026000000013");
        // yıl issueDate'ten; numaradaki yıl bloğu ayıklanır
        assertThat(UblXmlBuilder.gibInvoiceSerialId("SMM2025000123", LocalDate.of(2025, 1, 1)))
                .isEqualTo("SMM2025000000123");
        // kısa harf öneki 3 karaktere tamamlanır
        assertThat(UblXmlBuilder.gibInvoiceSerialId("A/17", LocalDate.of(2026, 1, 1)))
                .matches("[A-Z0-9]{3}[0-9]{13}");
    }

    @Test
    void buildInvoiceXmlEmitsSchematronCompliantDocumentId() {
        var line = new UblXmlBuilder.Line("A", "Ürün", "Adet",
                new BigDecimal("1"), new BigDecimal("100"), new BigDecimal("100.00"),
                new BigDecimal("20"), new BigDecimal("20.00"));
        var d = new UblXmlBuilder.InvoiceUbl(
                "FAT-2026-000086", "uuid-x", LocalDate.of(2026, 9, 8), "SATIS", "TEMEL_FATURA", "TRY", null,
                seller(), customer(), List.of(line),
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null,
                null, null, null, null, null);
        String xml = builder.buildInvoiceXml(d);
        assertThat(xml).contains("<cbc:ID>FAT2026000000086</cbc:ID>");
        assertThat(xml).contains("<cbc:URI>#FAT2026000000086</cbc:URI>");
        assertThat(xml).doesNotContain("FAT-2026-000086");
    }

    @Test
    void iadeInvoiceEmitsBillingReferenceToOriginal() {
        var line = new UblXmlBuilder.Line("A", "İade ürün", "Adet",
                new BigDecimal("1"), new BigDecimal("100"), new BigDecimal("100.00"),
                new BigDecimal("20"), new BigDecimal("20.00"));
        var d = new UblXmlBuilder.InvoiceUbl(
                "FAT-2026-000091", "uuid-iade", LocalDate.of(2026, 9, 8), "IADE", "TEMEL_FATURA", "TRY", null,
                seller(), customer(), List.of(line),
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null,
                null, null, null, null, null,
                null, null,
                "FAT2026000000042", LocalDate.of(2026, 8, 1));
        String xml = builder.buildInvoiceXml(d);
        assertThat(xml).contains("<cbc:InvoiceTypeCode>IADE</cbc:InvoiceTypeCode>");
        assertThat(xml).contains("<cac:BillingReference>");
        assertThat(xml).contains("<cbc:ID>FAT2026000000042</cbc:ID>");
        assertThat(xml).contains("<cbc:DocumentTypeCode>IADE</cbc:DocumentTypeCode>");
        assertThat(xml).contains("<cbc:IssueDate>2026-08-01</cbc:IssueDate>");
        // UBL sırası: OrderReference'tan sonra, taraflardan önce
        assertThat(xml.indexOf("<cac:BillingReference>")).isLessThan(xml.indexOf("<cac:AccountingSupplierParty>"));
    }

    @Test
    void nonIadeInvoiceHasNoBillingReference() {
        var line = new UblXmlBuilder.Line("A", "Ürün", "Adet",
                new BigDecimal("1"), new BigDecimal("100"), new BigDecimal("100.00"),
                new BigDecimal("20"), new BigDecimal("20.00"));
        String xml = builder.buildInvoiceXml(invoice(List.of(line),
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00")));
        assertThat(xml).doesNotContain("<cac:BillingReference>");
    }

    @Test
    void isReturnTypeRecognisesIadeFamily() {
        assertThat(UblXmlBuilder.isReturnType("IADE")).isTrue();
        assertThat(UblXmlBuilder.isReturnType("TEVKIFAT_IADE")).isTrue();
        assertThat(UblXmlBuilder.isReturnType("SATIS")).isFalse();
        assertThat(UblXmlBuilder.isReturnType(null)).isFalse();
    }

    @Test
    void despatchAdviceHasMandatoryUblTrElements() {
        var line = new UblXmlBuilder.Line("STK1", "Ürün", "Adet",
                new BigDecimal("3"), null, null, null, null);
        String xml = builder.buildDespatchAdviceXml(
                "IRS-2026-000049", "uuid-irs", LocalDate.of(2026, 9, 8), "TRY",
                seller(), customer(), List.of(line), LocalDate.of(2026, 9, 10));
        assertThat(xml).contains("<ext:UBLExtensions>");
        assertThat(xml).contains("<cbc:CustomizationID>TR1.2.1</cbc:CustomizationID>");
        assertThat(xml).contains("<cbc:ID>IRS2026000000049</cbc:ID>");
        assertThat(xml).contains("<cbc:CopyIndicator>false</cbc:CopyIndicator>");
        assertThat(xml).contains("<cbc:IssueTime>12:00:00</cbc:IssueTime>");
        assertThat(xml).contains("<cac:Signature>");
        assertThat(xml).contains("<cac:Shipment>");
        // bkz. PROGRESS madde 153 — GİB "sevk tarihi bulunamadı": ActualDespatchDate ZORUNLU
        assertThat(xml).contains("<cac:Despatch>");
        assertThat(xml).contains("<cbc:ActualDespatchDate>2026-09-10</cbc:ActualDespatchDate>");
        assertThat(xml).doesNotContain("<cac:ActualDeliveryDate>");
        assertThat(xml.indexOf("<cac:Signature>")).isLessThan(xml.indexOf("<cac:DespatchSupplierParty>"));
        assertThat(xml.indexOf("<cac:Shipment>")).isLessThan(xml.indexOf("<cac:DespatchLine>"));
        assertThat(xml).doesNotContain("<cbc:DocumentCurrencyCode>");
    }

    @Test
    void despatchAdviceFallsBackToIssueDateWhenNoActualDespatch() {
        var line = new UblXmlBuilder.Line("A", "Ürün", "Adet", new BigDecimal("1"), null, null, null, null);
        String xml = builder.buildDespatchAdviceXml(
                "IRS-1", "u", LocalDate.of(2026, 9, 8), "TRY", seller(), customer(), List.of(line));
        assertThat(xml).contains("<cbc:ActualDespatchDate>2026-09-08</cbc:ActualDespatchDate>");
    }

    // ── bkz. PROGRESS madde 153 (Faz 2) — e-SMM / e-Müstahsil GİB belge şemaları ──

    @Test
    void eSmmVoucherHasGibVoucherSchema() {
        String xml = builder.buildESmmVoucherXml("SMM-2026-000007", "8ad825c8-000e-47d4-b243-4bc007aa4b08",
                LocalDate.of(2026, 9, 8), seller(),
                new UblXmlBuilder.Party("11111111110", "Ahmet Yılmaz", null, null),
                "Danışmanlık hizmeti", new BigDecimal("1000"), new BigDecimal("20"),
                new BigDecimal("200"), new BigDecimal("200"), new BigDecimal("1000"));
        assertThat(xml).contains("<vch:VoucherSource");
        assertThat(xml).contains("<gib:eArsivVeriSerbestMeslekMakbuz>");
        assertThat(xml).contains("<gib:makbuzNo>SMM2026000000007</gib:makbuzNo>");
        assertThat(xml).contains("<gib:ETTN>8ad825c8-000e-47d4-b243-4bc007aa4b08</gib:ETTN>");
        assertThat(xml).contains("<gib:gonderimSekli>ELEKTRONIK</gib:gonderimSekli>");
        assertThat(xml).contains("<gib:vergiKodu>0015</gib:vergiKodu>");
        assertThat(xml).contains("<gib:tevkifat>");
        assertThat(xml).contains("<gib:gercekKisi>");
        assertThat(xml).contains("<gib:toplamTutar>1200.00</gib:toplamTutar>");
        assertThat(xml).contains("<vch:LocalDocumentId>SMM-2026-000007</vch:LocalDocumentId>");
    }

    @Test
    void eMustahsilCreditNoteHasMustahsilMakbuzSchema() {
        String xml = builder.buildEMustahsilCreditNoteXml("MUS-2026-000090", "733d8d3c-8f89-400b-b7b6-3073808445ac",
                LocalDate.of(2026, 9, 4), seller(),
                new UblXmlBuilder.Party("14604153088", "Mehmet Çiftçi", null, null),
                "Domates", new BigDecimal("2000"), new BigDecimal("40"), new BigDecimal("1960"));
        assertThat(xml).contains("<CreditNote ");
        assertThat(xml).contains("<cbc:CreditNoteTypeCode>MUSTAHSILMAKBUZ</cbc:CreditNoteTypeCode>");
        assertThat(xml).contains("<cbc:ProfileID>EARSIVBELGE</cbc:ProfileID>");
        assertThat(xml).contains("<cbc:ID>MUS2026000000090</cbc:ID>");
        assertThat(xml).contains("<cbc:TaxTypeCode>0003</cbc:TaxTypeCode>");
        assertThat(xml).contains("<cbc:CreditedQuantity unitCode=\"KGM\">");
        assertThat(xml).contains("<cbc:PayableAmount currencyID=\"TRY\">1960.00</cbc:PayableAmount>");
        assertThat(xml).contains("<cac:Person>");
        assertThat(xml).doesNotContain("<cbc:TaxTypeCode>0015</cbc:TaxTypeCode>");
    }

    @Test
    void professionalReceiptXmlRoutesByType() {
        var party = new UblXmlBuilder.Party("11111111110", "Ali Veli", null, null);
        String smm = builder.buildProfessionalReceiptXml("SMM-1", "u", LocalDate.of(2026, 9, 8), true,
                seller(), party, "hizmet", new BigDecimal("100"), new BigDecimal("20"),
                new BigDecimal("20"), new BigDecimal("20"), new BigDecimal("100"));
        String mus = builder.buildProfessionalReceiptXml("MUS-1", "u", LocalDate.of(2026, 9, 8), false,
                seller(), party, "ürün", new BigDecimal("100"), null, null,
                new BigDecimal("2"), new BigDecimal("98"));
        assertThat(smm).contains("<gib:eArsivVeriSerbestMeslekMakbuz>");
        assertThat(mus).contains("MUSTAHSILMAKBUZ");
    }

    /** bkz. madde 160 devam (kullanıcı direktifi) - "e-Arşiv neden onaylanmıyor" kök nedeni:
     * Uyumsoft portalının KENDİSİ TCKN'li (gerçek kişi) alıcılarda "Adı"/"Soyadı"nı AYRI iki
     * alan olarak istiyor (cac:Person/FirstName+FamilyName) - yalnızca birleşik
     * cac:PartyName/Name YETERSİZ. Bu blok e-Müstahsil makbuzunda zaten vardı, normal
     * Fatura'ya (partyInner - AccountingCustomerParty/Supplier/Signature/DeliveryCustomerParty
     * ORTAK) hiç uygulanmamıştı. */
    @Test
    void tcknCustomerGetsPersonBlock_vknCustomerDoesNot() {
        var line = new UblXmlBuilder.Line("A", "Ürün", "Adet",
                new BigDecimal("1"), new BigDecimal("100"), new BigDecimal("100.00"),
                new BigDecimal("20"), new BigDecimal("20.00"));
        var tcknCustomer = new UblXmlBuilder.Party("10000000146", "Ahmet Yılmaz", "Çankaya V.D.",
                "Bir cadde No:1", "Türkiye", "Ankara", "Çankaya");
        String xmlTckn = builder.buildInvoiceXml(new UblXmlBuilder.InvoiceUbl(
                "FAT-1", "uuid-1", LocalDate.of(2026, 9, 11), "SATIS", "EARSIVFATURA", "TRY", null,
                seller(), tcknCustomer, List.of(line),
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null, null, null, null, null, null));
        assertThat(xmlTckn).contains("<cac:Person><cbc:FirstName>Ahmet</cbc:FirstName><cbc:FamilyName>Yılmaz</cbc:FamilyName></cac:Person>");

        // VKN (tüzel kişi) müşteride cac:Person HİÇ gönderilmemeli.
        String xmlVkn = builder.buildInvoiceXml(invoice(List.of(line),
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00")));
        assertThat(xmlVkn).doesNotContain("<cac:Person>");
    }

    @Test
    void unitCodeMapper() {
        assertThat(UblXmlBuilder.unitCode("Adet")).isEqualTo("C62");
        assertThat(UblXmlBuilder.unitCode("Kg")).isEqualTo("KGM");
        assertThat(UblXmlBuilder.unitCode("Litre")).isEqualTo("LTR");
        assertThat(UblXmlBuilder.unitCode("m2")).isEqualTo("MTK");
        assertThat(UblXmlBuilder.unitCode(null)).isEqualTo("C62");
        assertThat(UblXmlBuilder.unitCode("bilinmeyen-birim")).isEqualTo("C62");
        // Birim Tanımlama: GİB Birim Kodu doğrudan geçerlidir (büyük/küçük harf fark etmez), listede olmayan C62.
        assertThat(UblXmlBuilder.unitCode("KWH")).isEqualTo("KWH");
        assertThat(UblXmlBuilder.unitCode("dmt")).isEqualTo("DMT");
        assertThat(UblXmlBuilder.unitCode("ZZZ")).isEqualTo("C62");
    }
}
