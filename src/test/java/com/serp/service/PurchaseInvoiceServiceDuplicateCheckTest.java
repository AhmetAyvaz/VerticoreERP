package com.serp.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.SystemParameterRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 162 FAZ 8 - {@code PURCH_INV_DUPLICATE_DOC_NO_ACTION=WARN} eskiden fiilen
 * hiçbir şey yapmıyordu (sessizce izin veriyordu); artık `docs/ui-patterns.md` SS2'deki
 * needsConfirmation+force deseniyle GERÇEKTEN uyarıyor. BLOCK modu değişmedi (zaten önceden
 * de engelliyordu) - burada yalnızca WARN'ın YENİ davranışı kilitlenir.
 */
@SpringBootTest
@Transactional
class PurchaseInvoiceServiceDuplicateCheckTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private Supplier anySupplier() {
        return supplierRepository.findByCompanyIdAndIsDeletedFalse(COMPANY).stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Test için tedarikçi yok"));
    }

    private void persistDuplicate(Long supplierId, String invoiceNumber) {
        PurchaseInvoice pi = new PurchaseInvoice();
        pi.setCompanyId(COMPANY);
        pi.setSupplierId(supplierId);
        pi.setInvoiceNumber(invoiceNumber);
        pi.setInvoiceDate(LocalDate.now());
        pi.setCreatedAt(LocalDateTime.now());
        pi.setCurrency("TRY");
        pi.setGrandTotal(BigDecimal.TEN);
        purchaseInvoiceRepository.save(pi);
    }

    @Test
    void warnMode_defaultAction_needsConfirmationWithoutForce_thenAllowsWithForce() {
        Supplier supplier = anySupplier();
        String invoiceNumber = "DUP-" + System.nanoTime();
        persistDuplicate(supplier.getId(), invoiceNumber);

        // Varsayılan aksiyon WARN'dır (hiçbir override eklenmedi) - artık gerçekten uyarır.
        assertThatThrownBy(() ->
                purchaseInvoiceService.validateDuplicateDocumentNumber(COMPANY, supplier.getId(), invoiceNumber, false))
                .isInstanceOf(NeedsConfirmationException.class);

        // Kullanıcı onaylarsa (force=true) engellenmez.
        assertThatCode(() ->
                purchaseInvoiceService.validateDuplicateDocumentNumber(COMPANY, supplier.getId(), invoiceNumber, true))
                .doesNotThrowAnyException();
    }

    @Test
    void blockMode_alwaysThrowsBusinessRuleViolation_regardlessOfForce() {
        Supplier supplier = anySupplier();
        String invoiceNumber = "DUP-" + System.nanoTime();
        persistDuplicate(supplier.getId(), invoiceNumber);

        SystemParameter override = systemParameterRepository
                .findByCompanyIdAndParamKey(COMPANY, "PURCH_INV_DUPLICATE_DOC_NO_ACTION")
                .orElseGet(SystemParameter::new);
        override.setCompanyId(COMPANY);
        override.setParamKey("PURCH_INV_DUPLICATE_DOC_NO_ACTION");
        override.setParamValue("BLOCK");
        override.setDataType(ParameterDataType.ENUM);
        override.setModule("PURCHASE");
        systemParameterRepository.save(override);

        assertThatThrownBy(() ->
                purchaseInvoiceService.validateDuplicateDocumentNumber(COMPANY, supplier.getId(), invoiceNumber, true))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void noDuplicate_neverThrows() {
        Supplier supplier = anySupplier();
        assertThatCode(() -> purchaseInvoiceService.validateDuplicateDocumentNumber(
                COMPANY, supplier.getId(), "NEVER-USED-" + System.nanoTime(), false))
                .doesNotThrowAnyException();
    }
}
