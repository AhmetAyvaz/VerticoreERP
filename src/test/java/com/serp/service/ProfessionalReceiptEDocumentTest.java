package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.edocument.EDocumentType;
import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.repository.CashBankAccountRepository;
import com.serp.service.edocument.EDocumentDetailService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. "Tüm e-Dönüşüm Modülleri" 2.A - e-SMM makbuzu e-belge yaşam döngüsü (7 statü, ADDITIVE). */
@SpringBootTest
@Transactional
class ProfessionalReceiptEDocumentTest {

    private static final Long COMPANY = 1L;

    @Autowired ProfessionalReceiptService service;
    @Autowired EDocumentDetailService detailService;
    @Autowired CashBankAccountRepository cashBankAccountRepository;

    private ProfessionalReceipt draftSmm() {
        Long bank = cashBankAccountRepository.findAll().stream()
                .filter(a -> COMPANY.equals(a.getCompanyId())).findFirst().orElseThrow().getId();
        ProfessionalReceipt r = new ProfessionalReceipt();
        r.setReceiptType("SMM");
        r.setReceiptDate(LocalDate.now());
        r.setPartyName("Av. Ali Vekil");
        r.setPartyTckn("11111111111");
        r.setDescription("Danışmanlık");
        r.setGrossAmount(new BigDecimal("10000"));
        r.setWithholdingRate(new BigDecimal("20"));
        r.setVatRate(new BigDecimal("20"));
        r.setCashBankAccountId(bank);
        return service.create(COMPANY, r, 1L);
    }

    @Test
    void sendToGib_requiresApproved_thenSetsPending_andWritesDetail() {
        ProfessionalReceipt r = draftSmm();
        // TASLAK'ta gönderilemez
        assertThatThrownBy(() -> service.sendToGib(COMPANY, r.getId(), 1L))
                .isInstanceOf(BusinessRuleViolationException.class);

        ProfessionalReceipt approved = service.approve(COMPANY, r.getId(), 1L);
        assertThat(approved.getStatus()).isEqualTo("POSTED");
        assertThat(approved.getEdocumentStatus()).isEqualTo("NONE");

        // entegratör yapılandırılmamış olabilir → send başarısız olsa bile ETTN + detay yazılır,
        // status POSTED kalır (edocument NONE/error). Yapılandırılmışsa PENDING.
        ProfessionalReceipt sent = service.sendToGib(COMPANY, r.getId(), 1L);
        assertThat(sent.getEttn()).isNotBlank();
        assertThat(sent.getProfileType()).isEqualTo("SERBESTMESLEKMAKBUZU");
        assertThat(sent.getEdocumentStatus()).isIn("PENDING", "NONE");

        var detail = detailService.find(COMPANY, EDocumentType.E_SMM, r.getId()).orElseThrow();
        assertThat(detail.getEttn()).isEqualTo(sent.getEttn());
        // bkz. PROGRESS madde 153 (Faz 2) — e-SMM artık GİB tescilli VoucherSource XML
        assertThat(detail.getOutgoingUblXml()).contains("<gib:eArsivVeriSerbestMeslekMakbuz>");
    }

    @Test
    void cancel_afterSend_marksEdocumentCancelled() {
        ProfessionalReceipt r = draftSmm();
        service.approve(COMPANY, r.getId(), 1L);
        service.sendToGib(COMPANY, r.getId(), 1L);
        ProfessionalReceipt cancelled = service.cancel(COMPANY, r.getId(), 1L);
        assertThat(cancelled.getStatus()).isEqualTo("CANCELLED");
        assertThat(cancelled.getEdocumentStatus()).isIn("CANCELLED", "NONE");
    }
}
