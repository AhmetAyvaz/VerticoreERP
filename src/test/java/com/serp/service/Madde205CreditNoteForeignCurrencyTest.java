package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.Direction;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 205 - canlı bulgu (bug-hunting fork'u, 34. tur): madde 203/204'ün kapattığı
 * bug sınıfının üçüncü örneği - {@code CreditNote}'un hiç currency/exchange_rate alanı yoktu.
 * Dövizli bir faturaya karşı kesilen iade onaylandığında, hem Yevmiye Fişi hem cari bakiye
 * düzeltmesi iadenin `grandTotal`'ını (faturanın KENDİ para biriminde) TL sanarak, hiç
 * çevirmeden kullanıyordu - tam iadede bile müşterinin borcu neredeyse hiç düşmüyordu (kur
 * kadar hayalet bir bakiye kalıyordu).
 */
@SpringBootTest
@Transactional
class Madde205CreditNoteForeignCurrencyTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired ReturnService returnService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired CreditNoteRepository creditNoteRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired ExchangeRateService exchangeRateService;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void usdSalesInvoice_fullyReturned_customerBalanceNetsCloseToZero() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));

        Customer customer = persistCustomer();
        Product product = persistProduct();
        Warehouse warehouse = persistWarehouse();
        BigDecimal openingBalance = nz(customer.getBalance());

        LocalDate invoiceDate = LocalDate.now();
        BigDecimal rate = exchangeRateService.sellingRateInTry(COMPANY, "USD", invoiceDate);

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceNumber("M205-INV-" + (seq++));
        invoice.setInvoiceDate(invoiceDate);
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setCurrency("USD");
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setNetTotal(new BigDecimal("1000.00"));
        invoice.setVatTotal(new BigDecimal("200.00"));
        invoice.setGrandTotal(new BigDecimal("1200.00"));

        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("10"));
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("1200.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        Long invoiceId = invoiceRepository.save(invoice).getId();

        salesInvoiceService.approve(invoiceId, 1L);

        BigDecimal expectedTryGrandTotal = new BigDecimal("1200.00").multiply(rate).setScale(2, RoundingMode.HALF_UP);
        Customer afterInvoice = customerRepository.findById(customer.getId()).orElseThrow();
        // BUG fixed (madde 39/AUDIT bulgu 1.1, önceden kapatılmıştı) - sadece referans: fatura
        // onayı doğru TL karşılığını ekler.
        assertThat(afterInvoice.getBalance()).isEqualByComparingTo(openingBalance.add(expectedTryGrandTotal));

        // Tam iade: faturadaki AYNI 10 adet, AYNI USD birim fiyatla.
        CreditNote creditNote = new CreditNote();
        creditNote.setCompanyId(COMPANY);
        creditNote.setDirection(Direction.SALES);
        creditNote.setOriginalInvoiceId(invoiceId);
        creditNote.setCreditNoteNumber("M205-CN-" + (seq++));
        creditNote.setPartyType(PartyType.CUSTOMER);
        creditNote.setPartyId(customer.getId());
        creditNote.setWarehouseId(warehouse.getId());
        creditNote.setCreditNoteDate(invoiceDate);
        creditNote.setCreatedAt(LocalDateTime.now());
        creditNote.setStatus(DocumentStatus.DRAFT);
        // bkz. ReturnController#applyOriginalInvoiceCurrency - bu testte KONTROLLERİ atlayıp
        // servisi doğrudan çağırdığımızdan, o metodun yapacağı ATAMAYI burada BİREBİR tekrar
        // ediyoruz (currency/exchangeRate'in KAYNAĞI zaten orijinal fatura - controller sadece
        // ince bir kopyalama katmanı).
        creditNote.setCurrency("USD");
        creditNote.setExchangeRate(rate);
        creditNote.setNetTotal(new BigDecimal("1000.00"));
        creditNote.setVatTotal(new BigDecimal("200.00"));
        creditNote.setGrandTotal(new BigDecimal("1200.00"));

        CreditNoteItem cnItem = new CreditNoteItem();
        cnItem.setProductId(product.getId());
        cnItem.setQuantity(new BigDecimal("10"));
        cnItem.setUnitPrice(new BigDecimal("100.00"));
        cnItem.setVatRate(new BigDecimal("20"));
        cnItem.setLineTotal(new BigDecimal("1200.00"));
        cnItem.setCreditNote(creditNote);
        creditNote.getItems().add(cnItem);
        Long creditNoteId = creditNoteRepository.save(creditNote).getId();

        returnService.approve(creditNoteId, 1L);

        // BUG fixed: eskiden burada bakiye yalnızca HAM 1200 (TRY sanılan USD tutarı) kadar
        // düşerdi - tam iadede bile ~ (expectedTryGrandTotal - 1200) kadar hayalet bakiye
        // kalırdı. Artık tam iade, bakiyeyi TAM olarak açılış seviyesine geri döndürür.
        Customer afterReturn = customerRepository.findById(customer.getId()).orElseThrow();
        assertThat(afterReturn.getBalance()).isEqualByComparingTo(openingBalance);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M205-CUS-" + (seq++));
        c.setCompanyName("M205 FX Test Musteri");
        c.setBalance(new BigDecimal("500.00"));
        return customerRepository.save(c);
    }

    private Product persistProduct() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M205-" + (seq++));
        p.setProductName("M205 FX Test Urun");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("50"));
        return productRepository.save(p);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M205 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
