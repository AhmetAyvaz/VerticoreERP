package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.sales.Customer;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.DealerApplicationService.ApplicationDto;
import com.serp.service.DealerApplicationService.ApprovalOptions;
import com.serp.service.DealerApplicationService.ApprovalResult;
import com.serp.service.DealerApplicationService.DocumentUpload;
import com.serp.service.DealerApplicationService.SubmitRequest;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S3b - bayi başvurusu: gönderim doğrulamaları, onayda cari açma/bağlama, davet kabulü, ret, şirket izolasyonu. */
@SpringBootTest
@Transactional
class DealerApplicationServiceTest {

    /** Tam örnek veriye (hesap planı, numaratörler) sahip şirket: gerçek cari oluşturma kuralları çalışır. */
    private static final Long COMPANY = 667L;
    private static final Long OTHER = 666L;
    private static final Long APPROVER = 6296L;
    private static final byte[] PDF = "%PDF-1.4 test".getBytes();

    @Autowired DealerApplicationService service;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontAccountService accounts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired CustomerRepository customerRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired StorefrontCatalogService catalog;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    private void asApprover() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(APPROVER, COMPANY, "admin2", UserRole.ADMIN, 0L), "x", List.of()));
    }

    private StorefrontDto b2b(String status) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S3B-" + (seq++));
        d.setName("Bayi Portalı");
        d.setStorefrontType("B2B");
        d.setDefaultRiskLimit(new BigDecimal("25000"));
        StorefrontDto created = storefronts.create(COMPANY, d);
        if ("DRAFT".equals(status)) {
            return created;
        }
        StorefrontDto open = storefronts.setStatusByPlatform(COMPANY, created.getId(), status);
        // KVKK aydınlatma metni yayında olmadan başvuru alınmaz
        for (var p : catalog.listPages(COMPANY, open.getId())) {
            catalog.updatePage(COMPANY, p.id(), new StorefrontCatalogService.PageDto(p.id(), p.storefrontId(), p.pageType(), p.slug(), p.title(), "Metin v1", true, true, p.sortOrder(), p.isRequired()));
        }
        return open;
    }

    /** Sağlama basamağı geçerli rastgele VKN üretir. */
    private String vkn() {
        long base = 100000000L + (seq++ * 7919L) % 800000000L;
        String d9 = String.valueOf(base).substring(0, 9);
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            int tmp = (d9.charAt(i) - '0' + 10 - (i + 1)) % 10;
            int p = (tmp * (1 << (10 - (i + 1)))) % 9;
            sum += tmp != 0 && p == 0 ? 9 : p;
        }
        String vkn = d9 + ((10 - sum % 10) % 10);
        assertThat(TcknValidator.isValidTcknOrVkn(vkn)).isTrue();
        return vkn;
    }

    private static String invalidVkn(String valid) {
        char last = valid.charAt(valid.length() - 1);
        return valid.substring(0, valid.length() - 1) + (char) ('0' + ((last - '0') + 1) % 10);
    }

    private Long taxOfficeId() {
        return jdbc.queryForObject("SELECT id FROM master_data_items WHERE company_id = ? AND category = 'TAX_OFFICE' ORDER BY id LIMIT 1", Long.class, COMPANY);
    }

    private SubmitRequest request(String tax, String email) {
        return new SubmitRequest("Örnek Tic. Ltd. Şti. " + seq, tax, "Kadıköy", "Atatürk Cad. No:5", "İstanbul", "Kadıköy", "02161112233",
                "Veli Bayi", email, "05321112233", "Garanti Bankası ref. 123", "Tedarikçi: ABC A.Ş.", true, "10.0.0.1");
    }

    @Test
    void submit_requiresKvkkNoticeAndStoresProof() {
        StorefrontDto open = b2b("TEST");
        String tax = vkn();
        String email = "kvkk" + seq + "@ornek.com";
        SubmitRequest ok = request(tax, email);
        SubmitRequest noNotice = new SubmitRequest(ok.companyName(), tax, ok.taxOffice(), ok.address(), ok.city(), ok.district(), ok.phone(), ok.contactName(), email, ok.contactPhone(),
                ok.bankReference(), ok.tradeReference(), false, "10.0.0.1");
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), noNotice, null)).hasMessageContaining("KVKK aydınlatma metnini");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dealer_applications WHERE storefront_id = ?", Integer.class, open.getId())).isZero();

        Long id = service.submit(COMPANY, open.getId(), ok, null);
        var row = jdbc.queryForMap("SELECT kvkk_accepted_at, kvkk_text_hash, kvkk_ip FROM dealer_applications WHERE id = ?", id);
        assertThat(row.get("kvkk_accepted_at")).isNotNull();
        assertThat((String) row.get("kvkk_text_hash")).hasSize(64);
        assertThat(row.get("kvkk_ip")).isEqualTo("10.0.0.1");
    }

    @Test
    void submit_validatesStorefrontTaxNumberEmailDocumentsAndDuplicates() {
        StorefrontDto draft = b2b("DRAFT");
        StorefrontDto open = b2b("TEST");
        String tax = vkn();
        String email = "bayi" + seq + "@ornek.com";

        assertThatThrownBy(() -> service.submit(COMPANY, draft.getId(), request(tax, email), null)).hasMessageContaining("başvurusu almıyor");
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request(invalidVkn(tax), email), null)).hasMessageContaining("Vergi numarası");
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request("abc", email), null)).hasMessageContaining("Vergi numarası");
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request(tax, "yanlis"), null)).hasMessageContaining("e-posta");
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), new SubmitRequest(" ", tax, null, null, null, null, null, "Ad", email, null, null, null, true, null), null))
                .hasMessageContaining("Unvan");
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request(tax, email), List.of(new DocumentUpload("a.pdf", "application/pdf", "MZ-exe".getBytes()))))
                .hasMessageContaining("PDF, PNG ve JPEG"); // uzantı/başlık PDF, içerik değil
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request(tax, email), List.of(new DocumentUpload("a.exe", "application/x-msdownload", PDF))))
                .hasMessageContaining("PDF, PNG ve JPEG");
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request(tax, email), List.of(new DocumentUpload("big.pdf", "application/pdf", new byte[2 * 1024 * 1024 + 1]))))
                .hasMessageContaining("2 MB");
        List<DocumentUpload> six = java.util.Collections.nCopies(6, new DocumentUpload("a.pdf", "application/pdf", PDF));
        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request(tax, email), six)).hasMessageContaining("En fazla 5");

        Long id = service.submit(COMPANY, open.getId(), request(tax, email.toUpperCase(java.util.Locale.ROOT)), List.of(new DocumentUpload("vergi levhası/../x.pdf", "application/pdf", PDF)));
        ApplicationDto app = service.get(COMPANY, id);
        assertThat(app.status()).isEqualTo("SUBMITTED");
        assertThat(app.contactEmail()).isEqualTo(email);
        assertThat(app.documents()).hasSize(1);
        assertThat(app.documents().get(0).fileName()).doesNotContain("/");
        assertThat(service.document(COMPANY, id, app.documents().get(0).id()).data()).isEqualTo(PDF);

        assertThatThrownBy(() -> service.submit(COMPANY, open.getId(), request(tax, "baska" + seq + "@ornek.com"), null)).hasMessageContaining("bekleyen bir başvuru");
    }

    @Test
    void approve_createsCustomerFromTemplate_invitesAdmin_andInviteAcceptanceActivatesTheAccount() {
        asApprover();
        StorefrontDto sf = b2b("TEST");
        String tax = vkn();
        String email = "yonetici" + seq + "@ornek.com";
        Long id = service.submit(COMPANY, sf.getId(), request(tax, email), null);

        ApprovalResult result = service.approve(COMPANY, id, new ApprovalOptions(null, null, null, new BigDecimal("50000"), "PLS01", taxOfficeId()), APPROVER);

        assertThat(result.linkedExistingCustomer()).isFalse();
        Customer customer = customerRepository.findById(result.customerId()).orElseThrow();
        assertThat(customer.getCompanyId()).isEqualTo(COMPANY);
        assertThat(customer.getTaxNumber()).isEqualTo(tax);
        assertThat(customer.getSalesChannel()).isEqualTo("B2B");
        assertThat(customer.getRiskLimit()).isEqualByComparingTo("50000"); // onay ayarı şablonu ezer
        assertThat(customer.getSalesmanCode()).isEqualTo("PLS01");
        assertThat(customer.getCustomerCode()).isNotBlank();

        ApplicationDto app = service.get(COMPANY, id);
        assertThat(app.status()).isEqualTo("APPROVED");
        assertThat(app.customerId()).isEqualTo(result.customerId());

        assertThat(jdbc.queryForObject("SELECT status || '|' || account_type || '|' || dealer_role || '|' || customer_id FROM storefront_accounts WHERE id = ?",
                String.class, result.accountId())).isEqualTo("PENDING|B2B_USER|ADMIN|" + result.customerId());
        assertThatThrownBy(() -> accounts.login(sf.getId(), email, "Mavi-Kedi-Yuruyor-91")).hasMessageContaining("hatalı"); // davet kabul edilmeden giriş yok

        assertThatThrownBy(() -> accounts.acceptInvite(sf.getId(), result.inviteToken(), "12345678")).hasMessageContaining("yaygın");
        accounts.acceptInvite(sf.getId(), result.inviteToken(), "Mavi-Kedi-Yuruyor-91");
        assertThatThrownBy(() -> accounts.acceptInvite(sf.getId(), result.inviteToken(), "Mavi-Kedi-Yuruyor-92")).hasMessageContaining("geçersiz");
        var principal = accounts.authenticate(accounts.login(sf.getId(), email, "Mavi-Kedi-Yuruyor-91").rawToken()).orElseThrow();
        assertThat(principal.accountType()).isEqualTo("B2B_USER");
        assertThat(principal.dealerRole()).isEqualTo("ADMIN");
        assertThat(principal.customerId()).isEqualTo(result.customerId());

        assertThatThrownBy(() -> service.approve(COMPANY, id, null, APPROVER)).hasMessageContaining("sonuçlandırılmış");
        assertThatThrownBy(() -> accounts.acceptInvite(sf.getId() + 1, result.inviteToken(), "Mavi-Kedi-Yuruyor-93")).hasMessageContaining("geçersiz");
    }

    @Test
    void approve_withTheSameTaxNumberLinksTheExistingCustomer_withoutChangingIt() {
        asApprover();
        StorefrontDto sf = b2b("LIVE");
        Customer existing = customerRepository.findAll().stream()
                .filter(c -> COMPANY.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()) && c.getTaxNumber() != null && c.getTaxNumber().matches("\\d{10}")
                        && TcknValidator.isValidTcknOrVkn(c.getTaxNumber()))
                .findFirst().orElse(null);
        org.junit.jupiter.api.Assumptions.assumeTrue(existing != null, "Şirkette geçerli VKN'li cari yok");
        BigDecimal riskBefore = existing.getRiskLimit();
        Long before = customerRepository.count();

        Long id = service.submit(COMPANY, sf.getId(), request(existing.getTaxNumber(), "mevcut" + seq + "@ornek.com"), null);
        ApprovalResult r = service.approve(COMPANY, id, new ApprovalOptions(null, null, null, new BigDecimal("999999"), "XX", null), APPROVER);

        assertThat(r.linkedExistingCustomer()).isTrue();
        assertThat(r.customerId()).isEqualTo(existing.getId());
        assertThat(customerRepository.count()).isEqualTo(before);
        assertThat(customerRepository.findById(existing.getId()).orElseThrow().getRiskLimit()).isEqualByComparingTo(riskBefore);
    }

    @Test
    void reject_requiresReason_isFinal_andAllowsANewApplicationLater() {
        StorefrontDto sf = b2b("TEST");
        String tax = vkn();
        Long id = service.submit(COMPANY, sf.getId(), request(tax, "ret" + seq + "@ornek.com"), null);

        assertThatThrownBy(() -> service.reject(COMPANY, id, " ", APPROVER)).hasMessageContaining("zorunludur");
        ApplicationDto rejected = service.reject(COMPANY, id, "Referanslar yetersiz", APPROVER);
        assertThat(rejected.status()).isEqualTo("REJECTED");
        assertThat(rejected.rejectReason()).isEqualTo("Referanslar yetersiz");
        assertThatThrownBy(() -> service.approve(COMPANY, id, null, APPROVER)).hasMessageContaining("sonuçlandırılmış");
        assertThatThrownBy(() -> service.reject(COMPANY, id, "tekrar", APPROVER)).hasMessageContaining("sonuçlandırılmış");

        assertThat(service.submit(COMPANY, sf.getId(), request(tax, "yeniden" + seq + "@ornek.com"), null)).isNotEqualTo(id);
        assertThat(service.list(COMPANY, "REJECTED", sf.getId())).extracting(ApplicationDto::id).containsExactly(id);
    }

    @Test
    void otherCompany_cannotSeeApproveRejectOrDownload() {
        StorefrontDto sf = b2b("TEST");
        Long id = service.submit(COMPANY, sf.getId(), request(vkn(), "izole" + seq + "@ornek.com"), List.of(new DocumentUpload("a.pdf", "application/pdf", PDF)));
        Long docId = service.get(COMPANY, id).documents().get(0).id();

        assertThatThrownBy(() -> service.get(OTHER, id)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.approve(OTHER, id, null, 1L)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.reject(OTHER, id, "x", 1L)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.document(OTHER, id, docId)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.document(COMPANY, id, docId + 999)).hasMessageContaining("Belge bulunamadı");
        assertThat(service.list(OTHER, null, null)).extracting(ApplicationDto::id).doesNotContain(id);
        assertThatThrownBy(() -> service.submit(OTHER, sf.getId(), request(vkn(), "x" + seq + "@ornek.com"), null)).hasMessageContaining("Vitrin bulunamadı");
    }
}
