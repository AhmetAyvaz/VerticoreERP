package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.company.Company;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.repository.CompanyRepository;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorQueryResult;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorSendResult;
import com.serp.service.einvoice.UblXmlBuilder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** DENETIM C4: alıştan iade IADE tipli e-fatura olarak, orijinal faturaya BillingReference ile gönderilir. */
class ReturnEInvoiceServiceTest {

    CreditNoteRepository creditNotes = mock(CreditNoteRepository.class);
    PurchaseInvoiceRepository purchaseInvoices = mock(PurchaseInvoiceRepository.class);
    SupplierRepository suppliers = mock(SupplierRepository.class);
    CompanyRepository companies = mock(CompanyRepository.class);
    ProductRepository products = mock(ProductRepository.class);
    UnitService units = mock(UnitService.class);
    EInvoiceIntegratorClient client = mock(EInvoiceIntegratorClient.class);
    ReturnService returnService = mock(ReturnService.class);
    ReturnEInvoiceService service;
    CreditNote cn;

    @BeforeEach
    void setUp() {
        service = new ReturnEInvoiceService(creditNotes, purchaseInvoices, suppliers, companies, products, units,
                new UblXmlBuilder(), client, returnService);
        cn = new CreditNote();
        cn.setId(7L);
        cn.setCompanyId(1L);
        cn.setDirection(Direction.PURCHASE);
        cn.setStatus(DocumentStatus.APPROVED);
        cn.setOriginalInvoiceId(5L);
        cn.setPartyType(PartyType.SUPPLIER);
        cn.setPartyId(3L);
        cn.setCreditNoteNumber("IAD2026000000001");
        cn.setCreditNoteDate(LocalDate.of(2026, 9, 20));
        cn.setNetTotal(new BigDecimal("100.00"));
        cn.setVatTotal(new BigDecimal("20.00"));
        cn.setGrandTotal(new BigDecimal("120.00"));
        CreditNoteItem item = new CreditNoteItem();
        item.setCreditNote(cn);
        item.setProductId(9L);
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        cn.getItems().add(item);
        when(creditNotes.findById(7L)).thenReturn(Optional.of(cn));
        when(creditNotes.save(any(CreditNote.class))).thenAnswer(i -> i.getArgument(0));
        PurchaseInvoice original = new PurchaseInvoice();
        original.setCompanyId(1L);
        original.setInvoiceNumber("ABC2026000000042");
        original.setInvoiceDate(LocalDate.of(2026, 9, 1));
        when(purchaseInvoices.findById(5L)).thenReturn(Optional.of(original));
        Supplier supplier = new Supplier();
        supplier.setCompanyId(1L);
        supplier.setCompanyName("Tedarikçi A.Ş.");
        supplier.setTaxNumber("1234567890");
        when(suppliers.findById(3L)).thenReturn(Optional.of(supplier));
        Company company = new Company();
        company.setName("Biz Ltd.");
        company.setTaxNumber("9876543210");
        when(companies.findById(1L)).thenReturn(Optional.of(company));
        when(products.findById(9L)).thenReturn(Optional.empty());
        when(client.activeProviderCode(1L)).thenReturn("UYUMSOFT");
    }

    @Test
    void sendsIadeInvoiceWithBillingReferenceToOriginalSupplierInvoice() {
        when(client.send(eq(1L), eq(EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE), any(), any()))
                .thenReturn(new IntegratorSendResult(true, 200, "{}", null));

        CreditNote sent = service.sendToGib(7L);

        assertThat(sent.getEfaturaStatus()).isEqualTo(EfaturaStatus.PENDING);
        assertThat(sent.getEfaturaUuid()).isNotBlank();
        ArgumentCaptor<String> xml = ArgumentCaptor.forClass(String.class);
        verify(client).send(eq(1L), eq(EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE), any(), xml.capture());
        assertThat(xml.getValue()).contains(">IADE<").contains("BillingReference").contains("ABC2026000000042");
    }

    @Test
    void rejectedQueryMarksRejectedWithError_andSalesDirectionIsNotSendable() {
        cn.setEfaturaStatus(EfaturaStatus.PENDING);
        cn.setEfaturaUuid("uuid-1");
        when(client.query(eq(1L), eq(EInvoiceIntegratorClient.DocumentKind.SALES_INVOICE), eq("uuid-1")))
                .thenReturn(new IntegratorQueryResult(true, "REJECTED", "VKN uyumsuz", 1163, null, null, null));
        when(returnService.cancelApproved(eq(7L), any(), any())).thenAnswer(i -> {
            cn.setStatus(DocumentStatus.CANCELLED);
            return cn;
        });
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        new com.serp.security.AuthenticatedPrincipal(1L, 1L, "t", com.serp.domain.user.UserRole.ADMIN, null), null, java.util.List.of()));
        CreditNote out = service.sorgula(7L);
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        assertThat(out.getEfaturaStatus()).isEqualTo(EfaturaStatus.REJECTED);
        assertThat(out.getEfaturaSendError()).contains("VKN uyumsuz");
        assertThat(out.getStatus()).isEqualTo(DocumentStatus.CANCELLED); // red → iade otomatik iptal
        cn.setStatus(DocumentStatus.APPROVED);

        cn.setDirection(Direction.SALES);
        assertThatThrownBy(() -> service.sendToGib(7L)).isInstanceOf(BusinessRuleViolationException.class);
    }
}
