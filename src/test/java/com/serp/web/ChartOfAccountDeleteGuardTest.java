package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.AccountMappingDimensionType;
import com.serp.domain.accounting.AccountMappingRule;
import com.serp.domain.accounting.AccountRoleAssignment;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingSide;
import com.serp.domain.accounting.ProductAccountMapping;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.domain.common.PartyType;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.UserRole;
import com.serp.repository.AccountMappingRuleRepository;
import com.serp.repository.AccountRoleAssignmentRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductAccountMappingRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Muhasebe Hesap Tanımları (bkz. docs/muhasebe-hesap-tanimlari-tasarim.md) - yevmiye motoru artık bir hesap
 * rolü/cari bağlantısı/ürün hesap bağlantısı bozuksa SESSİZCE varsayılana düşmeyip belge onayını engelliyor;
 * bu yüzden Tek Düzen Hesap Planı'ndan bu üç eşleştirmede kullanılan bir hesabın SİLİNMESİ de (KDV Hesap
 * Bağlantısı'ndaki AYNI ilkeyle) baştan engellenir - geç ve şaşırtıcı bir "belge onaylanamadı" hatası yerine.
 */
@SpringBootTest
@Transactional
class ChartOfAccountDeleteGuardTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired ChartOfAccountController chartOfAccountController;
    @Autowired ChartOfAccountRepository chartOfAccountRepository;
    @Autowired AccountRoleAssignmentRepository accountRoleAssignmentRepository;
    @Autowired AccountMappingRuleRepository accountMappingRuleRepository;
    @Autowired ProductAccountMappingRepository productAccountMappingRepository;
    @Autowired CustomerRepository customerRepository;

    private long seq = System.nanoTime() % 100000;

    private void authenticateAsCompany1() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY_ID, "coa.guard.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }

    private String persistLeafAccount(String code) {
        ChartOfAccount acc = new ChartOfAccount();
        acc.setCompanyId(COMPANY_ID);
        acc.setAccountCode(code);
        acc.setAccountName("Silme Guard Testi " + code);
        acc.setParentCode("100");
        acc.setAccountLevel(AccountLevel.ALT_HESAP);
        acc.setAccountType("AKTIF");
        acc.setNormalBalance(PostingSide.DEBIT);
        acc.setIsActive(true);
        acc.setIsSelectable(true);
        return chartOfAccountRepository.save(acc).getAccountCode();
    }

    @Test
    void accountAssignedToARole_cannotBeDeleted() {
        authenticateAsCompany1();
        String code = persistLeafAccount("100." + (90 + seq % 9));
        // V227 mevcut şirket (1) için FX_GAIN'i zaten atamıştır - test var olan atamayı bu hesaba günceller
        // (yeni bir satır eklemeye kalkmak unique index (company_id, role_key) ihlali verir).
        AccountRoleAssignment a = accountRoleAssignmentRepository
                .findByCompanyIdAndRoleKey(COMPANY_ID, "FX_GAIN").orElseGet(AccountRoleAssignment::new);
        String originalCode = a.getAccountCode();
        a.setCompanyId(COMPANY_ID);
        a.setRoleKey("FX_GAIN");
        a.setAccountCode(code);
        accountRoleAssignmentRepository.save(a);
        Long accountId = chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY_ID, code).orElseThrow().getId();

        assertThatThrownBy(() -> chartOfAccountController.delete(accountId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Muhasebe Hesap Tanımı");

        a.setAccountCode(originalCode);
        accountRoleAssignmentRepository.save(a);
    }

    @Test
    void accountUsedInAnActivePartyMapping_cannotBeDeleted() {
        authenticateAsCompany1();
        String code = persistLeafAccount("120." + (90 + seq % 9));
        Customer c = new Customer();
        c.setCompanyId(COMPANY_ID);
        c.setCustomerCode("COA-GUARD-" + (seq++));
        c.setCompanyName("Silme Guard Musterisi");
        c.setBalance(BigDecimal.ZERO);
        c = customerRepository.saveAndFlush(c);
        AccountMappingRule r = new AccountMappingRule();
        r.setCompanyId(COMPANY_ID);
        r.setPartyType(PartyType.CUSTOMER);
        r.setDimensionType(AccountMappingDimensionType.CARI);
        r.setDimensionValueId(c.getId());
        r.setTargetAccountCode(code);
        r.setIsActive(true);
        accountMappingRuleRepository.save(r);
        Long accountId = chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY_ID, code).orElseThrow().getId();

        assertThatThrownBy(() -> chartOfAccountController.delete(accountId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Cari Hesap Bağlantısında");
    }

    @Test
    void accountUsedInAnActiveProductMapping_cannotBeDeleted() {
        authenticateAsCompany1();
        String code = persistLeafAccount("153." + (10 + seq % 9));
        ProductAccountMapping m = new ProductAccountMapping();
        m.setCompanyId(COMPANY_ID);
        m.setDimensionType(ProductAccountMappingDimensionType.URUN);
        m.setDimensionValueId(99999L);
        m.setBaseCode("153");
        m.setTargetAccountCode(code);
        m.setIsActive(true);
        productAccountMappingRepository.save(m);
        Long accountId = chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY_ID, code).orElseThrow().getId();

        assertThatThrownBy(() -> chartOfAccountController.delete(accountId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Stok Hesap Bağlantısında");
    }

    @Test
    void unusedLeafAccount_canStillBeDeleted() {
        authenticateAsCompany1();
        String code = persistLeafAccount("100." + (20 + seq % 9));
        Long accountId = chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY_ID, code).orElseThrow().getId();

        chartOfAccountController.delete(accountId);

        assertThat(chartOfAccountRepository.findById(accountId).orElseThrow().getIsDeleted()).isTrue();
    }
}
