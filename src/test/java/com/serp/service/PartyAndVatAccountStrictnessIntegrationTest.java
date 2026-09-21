package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.common.PartyType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.engine.VatRateAccountRouter;
import com.serp.repository.CustomerRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Muhasebe Hesap Tanımları - Aşama 2b/2c: cari hesap bağlantısı ve KDV oranı hesap bağlantısı tanımlı değilse
 * yevmiye hesabı kod içi varsayılana (120.01/320.01, KDV formülü) SESSİZCE düşmez - belge onayı engellenir.
 * GERÇEK (sıkı) politika ile çalışır.
 */
@SpringBootTest(properties = "serp.test.strict-accounting=true")
@Transactional
class PartyAndVatAccountStrictnessIntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired AccountMappingResolverService resolver;
    @Autowired AccountMappingRuleService ruleService;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired VatRateAccountRouter vatRateAccountRouter;

    private long seq = System.nanoTime() % 100000;

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("STRICT-CUS-" + (seq++));
        c.setCompanyName("Sikilastirma Musterisi");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private Supplier supplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("STRICT-SUP-" + (seq++));
        s.setCompanyName("Sikilastirma Tedarikcisi");
        return supplierRepository.saveAndFlush(s);
    }

    @Test
    void customerWithoutAccountMapping_isBlocked_thenWorksAfterDefinition() {
        Customer c = customer();

        assertThatThrownBy(() -> resolver.resolveOverride(COMPANY, PartyType.CUSTOMER, c.getId(), "120.01"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Sikilastirma Musterisi")
                .hasMessageContaining("muhasebe hesap bağlantısı tanımlı değil");

        ruleService.upsertCariMapping(COMPANY, PartyType.CUSTOMER, c.getId(), "120.01");

        assertThat(resolver.resolveOverride(COMPANY, PartyType.CUSTOMER, c.getId(), "120.01")).isEqualTo("120.01");
    }

    @Test
    void supplierWithoutAccountMapping_isBlocked() {
        Supplier s = supplier();

        assertThatThrownBy(() -> resolver.resolveOverride(COMPANY, PartyType.SUPPLIER, s.getId(), "320.01"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Tedarikçi");
    }

    @Test
    void missingParty_isBlocked() {
        assertThatThrownBy(() -> resolver.resolveOverride(COMPANY, PartyType.CUSTOMER, null, "120.01"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Cari seçilmeden");
    }

    @Test
    void vatRateWithoutMapping_isBlocked_seededRateWorks() {
        // %7 için migration kayıt yazmadı (standart oran değil, ürünlerde de yok) -> engel.
        assertThatThrownBy(() -> vatRateAccountRouter.resolveAccountForBaseAndRate(COMPANY, "391", new BigDecimal("7")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Vergi Hesap Bağlantısı")
                .hasMessageContaining("%7");

        // %20 için migration bugünkü fiili hesabı açık kayıt olarak yazdı.
        assertThat(vatRateAccountRouter.resolveAccountForBaseAndRate(COMPANY, "391", new BigDecimal("20")))
                .startsWith("391.");
    }
}
