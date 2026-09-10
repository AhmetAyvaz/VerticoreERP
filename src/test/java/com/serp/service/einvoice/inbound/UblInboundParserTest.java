package com.serp.service.einvoice.inbound;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.service.einvoice.UblXmlBuilder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * bkz. PROGRESS madde 156 - gelen UBL ayrıştırıcısı. {@link UblXmlBuilder} (giden yön) ile
 * round-trip: üret → ayrıştır → alanlar eşleşiyor mu. Ağ / Spring YOK.
 */
class UblInboundParserTest {

    private final UblXmlBuilder builder = new UblXmlBuilder();
    private final UblInboundParser parser = new UblInboundParser();

    private static UblXmlBuilder.Party seller() {
        return new UblXmlBuilder.Party("9000068418", "Tedarikçi A.Ş.", "Esenler V.D.",
                "Cadde No:1", "Türkiye", "İstanbul", "Esenler");
    }

    private static UblXmlBuilder.Party buyer() {
        return new UblXmlBuilder.Party("1234567801", "Biz A.Ş.", "Merkez V.D.", "Sokak No:2", "Türkiye", "Ankara", "Çankaya");
    }

    @Test
    void roundTripsInvoiceHeaderAndLines() {
        var l1 = new UblXmlBuilder.Line("STK-001", "Demo Ürün", "Adet",
                new BigDecimal("10"), new BigDecimal("15500.00"),
                new BigDecimal("155000.00"), new BigDecimal("20"), new BigDecimal("31000.00"));
        UblXmlBuilder.InvoiceUbl doc = new UblXmlBuilder.InvoiceUbl(
                "GIB2026000000042", "48bbdab3-6715-4f58-a569-1325348e89da", LocalDate.of(2026, 7, 17),
                "SATIS", "TICARIFATURA", "TRY", null,
                seller(), buyer(), List.of(l1),
                new BigDecimal("155000.00"), new BigDecimal("31000.00"), new BigDecimal("186000.00"),
                BigDecimal.ZERO, BigDecimal.ZERO,
                null, null, null, null, null,
                null, null, null, null, null);
        String xml = builder.buildInvoiceXml(doc);

        ParsedEDocument.Invoice parsed = parser.parseInvoice(xml);

        assertThat(parsed.uuid()).isEqualTo("48bbdab3-6715-4f58-a569-1325348e89da");
        assertThat(parsed.issueDate()).isEqualTo(LocalDate.of(2026, 7, 17));
        assertThat(parsed.profileId()).isEqualTo("TICARIFATURA");
        assertThat(parsed.currency()).isEqualTo("TRY");
        assertThat(parsed.supplier().vknTckn()).isEqualTo("9000068418");
        assertThat(parsed.supplier().title()).isEqualTo("Tedarikçi A.Ş.");
        assertThat(parsed.supplier().taxOffice()).isEqualTo("Esenler V.D.");
        assertThat(parsed.customer().vknTckn()).isEqualTo("1234567801");
        assertThat(parsed.payableAmount()).isEqualByComparingTo("186000.00");
        assertThat(parsed.lines()).hasSize(1);

        ParsedEDocument.Line line = parsed.lines().get(0);
        assertThat(line.name()).isEqualTo("Demo Ürün");
        assertThat(line.sellerItemCode()).isEqualTo("STK-001");
        assertThat(line.quantity()).isEqualByComparingTo("10");
        assertThat(line.unitPrice()).isEqualByComparingTo("15500.00");
        assertThat(line.vatRate()).isEqualByComparingTo("20");
        assertThat(line.vatAmount()).isEqualByComparingTo("31000.00");
    }

    @Test
    void roundTripsDespatchAdvice() {
        var l1 = new UblXmlBuilder.Line("STK-9", "Sevk Ürünü", "Adet",
                new BigDecimal("7"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        String xml = builder.buildDespatchAdviceXml(
                "IRS2026000000009", "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", LocalDate.of(2026, 6, 1),
                "TRY", seller(), buyer(), List.of(l1), LocalDate.of(2026, 6, 2));

        ParsedEDocument.Despatch parsed = parser.parseDespatch(xml);

        assertThat(parsed.uuid()).isEqualTo("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        assertThat(parsed.despatchSupplier().vknTckn()).isEqualTo("9000068418");
        assertThat(parsed.deliveryCustomer().vknTckn()).isEqualTo("1234567801");
        assertThat(parsed.actualDespatchDate()).isEqualTo(LocalDate.of(2026, 6, 2));
        assertThat(parsed.lines()).hasSize(1);
        assertThat(parsed.lines().get(0).name()).isEqualTo("Sevk Ürünü");
        assertThat(parsed.lines().get(0).quantity()).isEqualByComparingTo("7");
        assertThat(parsed.lines().get(0).sellerItemCode()).isEqualTo("STK-9");
    }

    @Test
    void rejectsNonUblXml() {
        assertThat(catchThrowableMessage(() -> parser.parseInvoice("<html><body>nope</body></html>")))
                .contains("Invoice");
    }

    private static String catchThrowableMessage(Runnable r) {
        try {
            r.run();
            return "";
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage());
        }
    }
}
