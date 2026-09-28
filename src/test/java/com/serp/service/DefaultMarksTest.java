package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.sales.Customer;
import com.serp.domain.common.DocumentSource;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.support.CashDefaults;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

/** Q6: kimlik parametreleri yerine kartlardaki "varsayılan" işaretleri. */
@SpringBootTest
@Transactional
class DefaultMarksTest {

    private static final Long COMPANY = 1L;

    @Autowired CashBankAccountResolverService resolver;
    @Autowired CashBankAccountRepository cashBankAccountRepository;
    @Autowired CustomerRepository customerRepository;

    @Test
    void varsayilan_kasa_kartta_isaretlenir_ve_kullanima_gore_cozulur() {
        CashBankAccount pos = CashDefaults.mark(cashBankAccountRepository, COMPANY, "POS", "VAN_SALES");
        assertThat(resolver.resolveSalesCashAccount(COMPANY, DocumentSource.POS).getId()).isEqualTo(pos.getId());
        assertThat(resolver.resolveSalesCashAccount(COMPANY, DocumentSource.VAN_SALES).getId()).isEqualTo(pos.getId());
        assertThat(CashBankAccountResolverService.usagesOf(pos)).containsExactlyInAnyOrder("POS", "VAN_SALES");
    }

    @Test
    void isaretli_kart_yoksa_anlasilir_hata_verir() {
        cashBankAccountRepository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(COMPANY).forEach(a -> {
            a.setDefaultUsages("");
            cashBankAccountRepository.save(a);
        });
        assertThatThrownBy(() -> resolver.resolvePurchasePaymentAccount(COMPANY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Peşin Alış Ödemesi");
    }

    @Test
    void nihai_tuketici_carisi_sirkette_tek_olabilir() {
        customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(COMPANY).ifPresent(c -> {
            c.setRetailDefault(false);
            customerRepository.saveAndFlush(c);
        });
        customerRepository.saveAndFlush(retail("DM-1"));
        assertThat(customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(COMPANY)).isPresent();
        assertThatThrownBy(() -> customerRepository.saveAndFlush(retail("DM-2")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void fatura_senaryosu_carinin_e_fatura_mukellefiyetinden_turetilir() {
        assertThat(InvoiceProfiles.forParty(false)).isEqualTo("EARSIV");
        assertThat(InvoiceProfiles.forParty(null)).isEqualTo("EARSIV");
        assertThat(InvoiceProfiles.forParty(true)).isEqualTo("TICARI_FATURA");
    }

    private Customer retail(String code) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode(code + System.nanoTime());
        c.setCompanyName("Nihai Tüketici " + code);
        c.setRetailDefault(true);
        return c;
    }
}
