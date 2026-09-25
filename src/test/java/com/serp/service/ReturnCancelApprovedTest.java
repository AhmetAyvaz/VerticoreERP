package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Onaylı alıştan iade iptal edilince stok, tedarikçi bakiyesi ve yevmiye birebir geri alınır (iade e-faturası reddi senaryosu). */
@SpringBootTest
@Transactional
class ReturnCancelApprovedTest {

    private static final Long COMPANY = 1L;

    @Autowired ReturnService returnService;
    @Autowired CreditNoteRepository creditNoteRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void purchaseReturnCancel_restoresStockBalanceAndReversesJournal() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("RC Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("RC-" + (seq++));
        product.setProductName("RC Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(new BigDecimal("10"));
        product = productRepository.save(product);
        Supplier supplier = new Supplier();
        supplier.setCompanyId(COMPANY);
        supplier.setSupplierCode("RC-" + (seq++));
        supplier.setCompanyName("RC Tedarikçi");
        supplier.setBalance(new BigDecimal("500"));
        supplier = supplierRepository.save(supplier);

        CreditNote cn = new CreditNote();
        cn.setCompanyId(COMPANY);
        cn.setDirection(Direction.PURCHASE);
        cn.setCreditNoteNumber("RC-IADE-" + (seq++));
        cn.setPartyType(PartyType.SUPPLIER);
        cn.setPartyId(supplier.getId());
        cn.setWarehouseId(warehouse.getId());
        cn.setCreditNoteDate(LocalDate.now());
        cn.setNetTotal(new BigDecimal("100"));
        cn.setVatTotal(new BigDecimal("20"));
        cn.setGrandTotal(new BigDecimal("120"));
        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("4"));
        item.setUnitPrice(new BigDecimal("25"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("120"));
        item.setCreditNote(cn);
        cn.getItems().add(item);
        CreditNote saved = creditNoteRepository.save(cn);

        returnService.approve(saved.getId(), 1L);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("6");
        assertThat(supplierRepository.findById(supplier.getId()).orElseThrow().getBalance()).isEqualByComparingTo("380");

        CreditNote cancelled = returnService.cancelApproved(saved.getId(), 1L, "e-fatura reddedildi");

        assertThat(cancelled.getStatus()).isEqualTo(DocumentStatus.CANCELLED);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock()).isEqualByComparingTo("10");
        assertThat(supplierRepository.findById(supplier.getId()).orElseThrow().getBalance()).isEqualByComparingTo("500");
        var reversal = journalEntryRepository.findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                COMPANY, PostingEventType.RETURN_CANCELLED, saved.getId());
        assertThat(reversal).isPresent();
        assertThat(reversal.get().getReversalOfEntryId()).isNotNull();
    }
}
