package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingSide;
import com.serp.domain.user.UserRole;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.BusinessRuleViolationException;
import com.serp.web.dto.CashBankAccountDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Banka/Kasa Hesap Bağlantısı - Sahte Test Verisi, Hesap Kodu Doğrulaması, İsim Gösterimi" -
 * canlı incelemede 34/40 Kasa/Banka kartının "CB-0001" gibi hesap planında hiç karşılığı OLMAYAN
 * bir kod taşıdığı bulundu ({@link CashBankAccountController}'ın `create`/`update`'i hesap kodunu
 * hiç doğrulamıyordu). Bu test, `AccountMappingRuleService`/`VatRateAccountMappingService`'teki
 * AYNI `requireValidAccountCode` desenini `CashBankAccountController`'a eklenen
 * `requireValidAccountCodeIfPresent`'in gerçekten çalıştığını doğrular - Kasa/Banka için alan hâlâ
 * OPSİYONEL (boş geçilebilir), yalnızca DOLU girilirse gerçek olmalı.
 */
@SpringBootTest
@Transactional
class CashBankAccountControllerAccountCodeValidationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired
    private CashBankAccountController cashBankAccountController;

    @Autowired
    private ChartOfAccountRepository chartOfAccountRepository;

    @Test
    void createWithInvalidAccountCodeIsRejected() {
        authenticateAsCompany1();
        CashBankAccountDto request = kasaRequest("CBAV-1", "CB-9999");

        assertThatThrownBy(() -> cashBankAccountController.create(request))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("CB-9999");
    }

    @Test
    void createWithValidAccountCodeSucceeds() {
        authenticateAsCompany1();
        String code = persistChartOfAccount("100.77", "TL Kasası (Test - Hesap Kodu Doğrulaması)");
        CashBankAccountDto request = kasaRequest("CBAV-2", code);

        CashBankAccountDto saved = cashBankAccountController.create(request);

        assertThat(saved.getAccountCode()).isEqualTo(code);
    }

    @Test
    void createWithoutAccountCodeStillSucceeds() {
        authenticateAsCompany1();
        CashBankAccountDto request = kasaRequest("CBAV-3", null);

        CashBankAccountDto saved = cashBankAccountController.create(request);

        assertThat(saved.getAccountCode()).isNull();
    }

    // ---------------------------------------------------------------------------------------

    private CashBankAccountDto kasaRequest(String name, String accountCode) {
        CashBankAccountDto dto = new CashBankAccountDto();
        dto.setAccountName(name);
        dto.setAccountType("KASA");
        dto.setCurrency("TRY");
        dto.setAccountCode(accountCode);
        return dto;
    }

    private String persistChartOfAccount(String code, String name) {
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY_ID, code).isPresent()) {
            return code;
        }
        ChartOfAccount acc = new ChartOfAccount();
        acc.setCompanyId(COMPANY_ID);
        acc.setAccountCode(code);
        acc.setAccountName(name);
        acc.setParentCode("100");
        acc.setAccountLevel(AccountLevel.ALT_HESAP);
        acc.setAccountType("AKTIF");
        acc.setNormalBalance(PostingSide.DEBIT);
        acc.setIsActive(true);
        acc.setIsSelectable(true);
        chartOfAccountRepository.save(acc);
        return code;
    }

    private void authenticateAsCompany1() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY_ID, "cbav.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }
}
