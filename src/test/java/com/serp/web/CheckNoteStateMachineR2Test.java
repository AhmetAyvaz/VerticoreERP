package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.finance.CheckNote;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.UserRole;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.dto.CheckNoteDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md 2. tur Alan 4 (Çek/Senet) BUG-R2-007 - updateStatus hiçbir geçiş doğrulaması
 * yapmıyordu → TAHSIL_EDILDI'yi tekrar çağırınca çift banka bakiyesi/çift fiş, KARSILIKSIZ
 * sonrası IADE_EDILDI ile cari bakiye 2× şişme.
 */
@SpringBootTest
@Transactional
class CheckNoteStateMachineR2Test {

    private static final Long COMPANY = 1L;

    @Autowired CheckNoteController controller;
    @Autowired CheckNoteRepository checkNoteRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired CashBankAccountRepository cashBankAccountRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    @BeforeEach
    void auth() {
        var principal = new AuthenticatedPrincipal(1L, COMPANY, "qa", UserRole.ADMIN, 1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private CheckNote portfolioCheck() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("R2CHK-" + System.nanoTime());
        c.setCompanyName("R2 Çek Müşteri");
        c.setBalance(BigDecimal.ZERO);
        c = customerRepository.save(c);

        CheckNoteDto dto = new CheckNoteDto();
        dto.setInstrumentType("CEK");
        dto.setDirection("ALINAN");
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(c.getId());
        dto.setInstrumentNumber("R2-" + System.nanoTime());
        dto.setDueDate(LocalDate.now().plusMonths(2));
        dto.setAmount(new BigDecimal("5000.00"));
        CheckNoteDto created = controller.create(dto, null);
        return checkNoteRepository.findById(created.getId()).orElseThrow();
    }

    @Test
    void repeatSameStatus_isRejected() {
        CheckNote cn = portfolioCheck();
        Long bank = cashBankAccountRepository.findAll().stream()
                .filter(a -> COMPANY.equals(a.getCompanyId())).findFirst().orElseThrow().getId();

        controller.updateStatus(cn.getId(), "TAHSIL_EDILDI", bank, null);
        assertThatThrownBy(() -> controller.updateStatus(cn.getId(), "TAHSIL_EDILDI", bank, null))
                .hasMessageContaining("aynı duruma geçiş");
    }

    @Test
    void terminalStatus_blocksFurtherTransition() {
        CheckNote cn = portfolioCheck();
        controller.updateStatus(cn.getId(), "KARSILIKSIZ", null, null);
        assertThatThrownBy(() -> controller.updateStatus(cn.getId(), "IADE_EDILDI", null, null))
                .hasMessageContaining("Geçersiz çek/senet durum geçişi");
        // cari bakiye tam olarak bir kez geri yüklenmiş olmalı (kabul -5000, karşılıksız +5000 = 0)
        CheckNote reloaded = checkNoteRepository.findById(cn.getId()).orElseThrow();
        assertThat(customerRepository.findById(reloaded.getPartyId()).orElseThrow().getBalance())
                .isEqualByComparingTo("0.00");
    }

    @Autowired com.serp.repository.SupplierRepository supplierRepository;

    @Test
    void endorsement_movesCheckToSupplier_reducesSupplierDebt_andRequiresSupplier() {
        CheckNote cn = portfolioCheck();
        assertThatThrownBy(() -> controller.updateStatus(cn.getId(), "CIRO_EDILDI", null, null))
                .hasMessageContaining("tedarikçi");

        com.serp.domain.purchase.Supplier s = new com.serp.domain.purchase.Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("R2CIRO-" + System.nanoTime());
        s.setCompanyName("Ciro Tedarikçi");
        s.setBalance(new BigDecimal("8000.00"));
        Long supplierId = supplierRepository.save(s).getId();

        controller.updateStatus(cn.getId(), "CIRO_EDILDI", null, supplierId);

        CheckNote reloaded = checkNoteRepository.findById(cn.getId()).orElseThrow();
        assertThat(reloaded.getEndorsedSupplierId()).isEqualTo(supplierId);
        assertThat(reloaded.getEndorsementJournalEntryId()).isNotNull();
        assertThat(supplierRepository.findById(supplierId).orElseThrow().getBalance()).isEqualByComparingTo("3000.00");
    }
}
