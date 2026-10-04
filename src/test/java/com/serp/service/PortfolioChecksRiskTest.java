package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.CheckDirection;
import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import com.serp.domain.finance.InstrumentType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CustomerRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1g - SALES_RISK_INCLUDE_PORTFOLIO_CHECKS: tahsil edilmemiş alınan çek/senetler cari riskine dahil. */
@SpringBootTest
@Transactional
class PortfolioChecksRiskTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesRuleValidationService validation;
    @Autowired CustomerRepository customerRepository;
    @Autowired CheckNoteRepository checkNoteRepository;
    @Autowired EntityManager entityManager;

    private long seq = System.nanoTime() % 100000;

    @Test
    void openReceivedChecks_areSummedInTry_ignoringOtherStatusesDirectionsAndCustomers() {
        Customer c = customer("0", "1000");
        Customer other = customer("0", "1000");
        check(c, CheckDirection.ALINAN, CheckStatus.PORTFOYDE, "300", "TRY", null);
        check(c, CheckDirection.ALINAN, CheckStatus.TAHSILDE, "100", "TRY", null);
        check(c, CheckDirection.ALINAN, CheckStatus.TEMINATA_VERILDI, "50", "TRY", null);
        check(c, CheckDirection.ALINAN, CheckStatus.TAHSIL_EDILDI, "9999", "TRY", null);
        check(c, CheckDirection.ALINAN, CheckStatus.KARSILIKSIZ, "9999", "TRY", null);
        check(c, CheckDirection.VERILEN, CheckStatus.PORTFOYDE, "9999", "TRY", null);
        check(other, CheckDirection.ALINAN, CheckStatus.PORTFOYDE, "9999", "TRY", null);
        check(c, CheckDirection.ALINAN, CheckStatus.PORTFOYDE, "10", "USD", "30");   // 300 TL
        check(c, CheckDirection.ALINAN, CheckStatus.PORTFOYDE, "10", "EUR", null);   // kuru yok -> 0

        assertThat(checkNoteRepository.sumOpenReceivedByCustomer(COMPANY, c.getId())).isEqualByComparingTo("750");
        assertThat(checkNoteRepository.sumOpenReceivedByCustomer(COMPANY, customer("0", "0").getId())).isEqualByComparingTo("0");
    }

    @Test
    void riskLimit_countsPortfolioChecksOnlyWhenParameterIsOn() {
        String action = param("SALES_CUST_RISK_EXCEEDED_ACTION");
        String include = param("SALES_RISK_INCLUDE_PORTFOLIO_CHECKS");
        setParam("SALES_CUST_RISK_EXCEEDED_ACTION", "BLOCK");
        try {
            Customer c = customer("600", "1000");
            check(c, CheckDirection.ALINAN, CheckStatus.PORTFOYDE, "300", "TRY", null);
            check(c, CheckDirection.ALINAN, CheckStatus.TAHSILDE, "100", "TRY", null);

            setParam("SALES_RISK_INCLUDE_PORTFOLIO_CHECKS", "false");
            assertThatCode(() -> validation.validateRiskLimit(COMPANY, c.getId(), new BigDecimal("50"))).doesNotThrowAnyException();

            setParam("SALES_RISK_INCLUDE_PORTFOLIO_CHECKS", "true");
            assertThatThrownBy(() -> validation.validateRiskLimit(COMPANY, c.getId(), new BigDecimal("50")))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("portföydeki çek/senet 400");
            assertThatCode(() -> validation.validateRiskLimit(COMPANY, c.getId(), BigDecimal.ZERO)).doesNotThrowAnyException(); // 600 + 400 = limit (aşmıyor)
        } finally {
            setParam("SALES_CUST_RISK_EXCEEDED_ACTION", action);
            setParam("SALES_RISK_INCLUDE_PORTFOLIO_CHECKS", include);
        }
    }

    private Customer customer(String balance, String riskLimit) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("S1G-" + (seq++));
        c.setCompanyName("S1G Müşteri");
        c.setBalance(new BigDecimal(balance));
        c.setRiskLimit(new BigDecimal(riskLimit));
        return customerRepository.saveAndFlush(c);
    }

    private void check(Customer c, CheckDirection direction, CheckStatus status, String amount, String currency, String rate) {
        CheckNote n = new CheckNote();
        n.setCompanyId(COMPANY);
        n.setInstrumentType(InstrumentType.CEK);
        n.setDirection(direction);
        n.setPartyType(PartyType.CUSTOMER);
        n.setPartyId(c.getId());
        n.setInstrumentNumber("S1G-" + (seq++));
        n.setDueDate(LocalDate.now().plusDays(30));
        n.setAmount(new BigDecimal(amount));
        n.setCurrency(currency);
        n.setExchangeRate(rate == null ? null : new BigDecimal(rate));
        n.setStatus(status);
        checkNoteRepository.saveAndFlush(n);
    }

    private String param(String key) {
        return (String) entityManager.createNativeQuery(
                "SELECT param_value FROM system_parameters WHERE company_id = :c AND param_key = :k")
                .setParameter("c", COMPANY).setParameter("k", key).getSingleResult();
    }

    private void setParam(String key, String value) {
        entityManager.createNativeQuery("UPDATE system_parameters SET param_value = :v WHERE company_id = :c AND param_key = :k")
                .setParameter("v", value).setParameter("c", COMPANY).setParameter("k", key).executeUpdate();
        entityManager.flush();
        entityManager.clear(); // native UPDATE sonrası birinci seviye önbellek eski parametre değerini tutmasın
    }
}
