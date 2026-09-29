package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CompanyRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.annotation.Transactional;

/** bkz. ISLETME_KURULUM_BULGULARI.md madde 13 - sistem referans şirketi (provisioning'in klon
 * kaynağı) bir daha asla cari/banka alt hesabı biriktirmemeli (V308 DB tetikleyicisi + {@link
 * PartyAccountProvisioner} Java koruması). */
@SpringBootTest
@Transactional
class SystemReferenceCompanyNoCariLeakTest {

    @Autowired ChartOfAccountRepository chartOfAccountRepository;
    @Autowired CompanyRepository companyRepository;
    @Autowired PartyAccountProvisioner partyAccountProvisioner;

    private Long systemReferenceCompanyId() {
        return companyRepository.findByIsSystemReferenceTrue().orElseThrow().getId();
    }

    @Test
    void systemReferenceCompanyHasNoLeakedCariOrBankAccounts() {
        Long id = systemReferenceCompanyId();
        List<ChartOfAccount> leaked = chartOfAccountRepository.findByCompanyId(id).stream()
                .filter(a -> a.getAccountCode().matches("^(120|320|100|102)\\.[0-9]+$"))
                .filter(a -> !a.getAccountCode().matches("^(120|320|100|102)\\.01$"))
                .toList();
        assertThat(leaked).isEmpty();
    }

    @Test
    void partyAccountProvisioner_refusesOnSystemReferenceCompany() {
        Long id = systemReferenceCompanyId();
        assertThatThrownBy(() -> partyAccountProvisioner.createSubAccount(id, "120", "Sızıntı Test A.Ş."))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void dbTrigger_refusesDirectInsertOnSystemReferenceCompany() {
        Long id = systemReferenceCompanyId();
        ChartOfAccount leak = new ChartOfAccount();
        leak.setCompanyId(id);
        leak.setAccountCode("120.77");
        leak.setAccountName("Sızıntı Test Cari");
        leak.setParentCode("120");
        leak.setAccountType("AKTIF");
        leak.setAccountLevel(AccountLevel.ALT_HESAP);
        leak.setIsActive(true);
        leak.setIsSelectable(true);
        assertThatThrownBy(() -> {
            chartOfAccountRepository.saveAndFlush(leak);
        }).isInstanceOf(JpaSystemException.class)
                .hasMessageContaining("cari/banka alt hesabı açılamaz");
    }
}
