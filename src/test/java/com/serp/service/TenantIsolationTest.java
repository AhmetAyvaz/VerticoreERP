package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.user.UserRole;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.security.AuthenticatedPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** Başka şirketin belgesi kimlikle bile olsa işlem görmez (şirketler arası erişim engeli). */
@SpringBootTest
@Transactional
class TenantIsolationTest {

    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void otherCompanyUserCannotApproveOrCancelInvoice() {
        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(1L);
        invoice.setInvoiceNumber("TENANT-" + System.nanoTime());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setEfaturaStatus(EfaturaStatus.NONE);
        invoice.setCurrency("TRY");
        invoice.setNetTotal(BigDecimal.TEN);
        invoice.setVatTotal(BigDecimal.ZERO);
        invoice.setGrandTotal(BigDecimal.TEN);
        Long id = purchaseInvoiceRepository.save(invoice).getId();

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, 2L, "baska.sirket", UserRole.ADMIN, 0L), "x", List.of()));

        assertThatThrownBy(() -> purchaseInvoiceService.approve(id, 1L)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> purchaseInvoiceService.cancelApproved(id, 1L)).hasMessageContaining("bulunamadı");
        assertThat(purchaseInvoiceRepository.findById(id).orElseThrow().getStatus()).isEqualTo(DocumentStatus.DRAFT);
    }
}
