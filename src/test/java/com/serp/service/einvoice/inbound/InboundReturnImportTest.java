package com.serp.service.einvoice.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.edocument.InboundEDocument;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.einvoice.UblXmlBuilder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** DENETIM C4: gelen IADE tipli fatura alış faturası değil, müşteri adına satıştan iade taslağı üretir. */
class InboundReturnImportTest {

    private String iadeXml() {
        UblXmlBuilder.Party us = new UblXmlBuilder.Party("9876543210", "Biz Ltd.", "Kadikoy", "Adres");
        UblXmlBuilder.Party customer = new UblXmlBuilder.Party("1234567890", "Musteri A.S.", "Kadikoy", "Adres");
        var line = new UblXmlBuilder.Line("STK1", "Urun", "C62", BigDecimal.TWO, new BigDecimal("50"),
                new BigDecimal("100.00"), new BigDecimal("20"), new BigDecimal("20.00"));
        return new UblXmlBuilder().buildInvoiceXml(new UblXmlBuilder.InvoiceUbl(
                "MUS2026000000009", UblXmlBuilder.newUuid(), LocalDate.of(2026, 9, 21), "IADE", "TEMELFATURA", "TRY", null,
                customer, us, List.of(line), new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null, null, null, null, null, null, null, null,
                "BIZ2026000000123", LocalDate.of(2026, 9, 1)));
    }

    @Test
    void parserReadsBillingReference_andImportBuildsSalesReturnDraft() {
        ParsedEDocument.Invoice inv = new UblInboundParser().parseInvoice(iadeXml());
        assertThat(inv.invoiceTypeCode()).isEqualTo("IADE");
        assertThat(inv.returnedInvoiceNumber()).isEqualTo("BIZ2026000000123");

        CreditNoteRepository creditNotes = mock(CreditNoteRepository.class);
        CustomerRepository customers = mock(CustomerRepository.class);
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        DocumentNumberGenerator numbers = mock(DocumentNumberGenerator.class);
        when(creditNotes.save(any(CreditNote.class))).thenAnswer(i -> i.getArgument(0));
        Customer c = new Customer();
        c.setId(4L);
        when(customers.findByCompanyIdAndTaxNumberAndIsDeletedFalse(1L, "1234567890")).thenReturn(List.of(c));
        Invoice orig = new Invoice();
        orig.setId(77L);
        when(invoices.findFirstByCompanyIdAndInvoiceNumberAndIsDeletedFalse(1L, "BIZ2026000000123")).thenReturn(Optional.of(orig));
        when(numbers.generate(any(), any(), any(), any(), any())).thenReturn("IAD-1");
        InboundReturnImportService service = new InboundReturnImportService(creditNotes, customers, invoices, numbers);
        InboundEDocument doc = new InboundEDocument();
        doc.setCompanyId(1L);
        doc.setSenderVkn("1234567890");

        CreditNote cn = service.importAsSalesReturn(doc, inv, 2L, line -> 9L, 1L);

        assertThat(cn.getDirection()).isEqualTo(Direction.SALES);
        assertThat(cn.getStatus()).isEqualTo(DocumentStatus.DRAFT);
        assertThat(cn.getPartyId()).isEqualTo(4L);
        assertThat(cn.getOriginalInvoiceId()).isEqualTo(77L);
        assertThat(cn.getGrandTotal()).isEqualByComparingTo("120.00");
        assertThat(cn.getItems()).hasSize(1);

        assertThatThrownBy(() -> service.importAsSalesReturn(doc, inv, 2L, line -> null, 1L))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("eşleşmedi");
    }
}
