package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.user.UserRole;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.ParameterCatalogService;
import com.serp.web.dto.CreateSystemParameterRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. test.md FP-01 - katalog güdümlü validasyon + "materialize" akışı + katalog uç noktası. */
@SpringBootTest
@Transactional
class SystemParameterControllerCatalogTest {

    private static final Long COMPANY = 1L;

    @Autowired SystemParameterController controller;
    @Autowired ParameterCatalogController catalogController;
    @Autowired ParameterCatalogService catalogService;
    @Autowired SystemParameterRepository repo;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @Test
    void putEnforcesCatalogMinMax() {
        authenticate();
        // SEC_MIN_PASSWORD_LENGTH katalog min=6
        assertThatThrownBy(() -> controller.update("SEC_MIN_PASSWORD_LENGTH", Map.of("value", "2")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(controller.update("SEC_MIN_PASSWORD_LENGTH", Map.of("value", "10")).getBody().getParamValue())
                .isEqualTo("10");
    }

    @Test
    void putEnforcesCatalogRegex_forAccountCode() {
        authenticate();
        assertThatThrownBy(() -> controller.update("FX_REVAL_AR_ACCOUNT", Map.of("value", "not-an-account")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(controller.update("FX_REVAL_AR_ACCOUNT", Map.of("value", "120.99")).getBody().getParamValue())
                .isEqualTo("120.99");
    }

    @Test
    void createMaterializesFromCatalog_ignoringBodyMetadata() {
        authenticate();
        // Önce bu şirket için satırı sil ki "materialize" yolu tetiklensin.
        repo.findByCompanyIdAndParamKey(COMPANY, "SEC_INVITE_EXPIRY_DAYS").ifPresent(repo::delete);
        repo.flush();

        CreateSystemParameterRequest req = new CreateSystemParameterRequest();
        req.setParamKey("sec_invite_expiry_days"); // küçük harf → normalize
        req.setDataType("BOOLEAN"); // yanlış metadata - yok sayılmalı

        var body = controller.create(null, req).getBody();
        assertThat(body.getDataType()).isEqualTo("INTEGER");         // katalogtan
        assertThat(body.getModule()).isEqualTo("SYSTEM");
        assertThat(body.getParamValue()).isEqualTo("7");      // katalog varsayılanı
        assertThat(body.isKnown()).isTrue();
        assertThat(body.isBound()).isTrue();
    }

    @Test
    void createRejectsDuplicate() {
        authenticate();
        CreateSystemParameterRequest req = new CreateSystemParameterRequest();
        req.setParamKey("POS_ENABLED"); // company 1'de zaten var
        assertThatThrownBy(() -> controller.create(null, req)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void catalogEndpoint_listsEntriesWithConsumedByAndMaskedSecrets() {
        authenticate();
        var sys = catalogController.list("SYSTEM");
        assertThat(sys).isNotEmpty();
        var smtpPass = sys.stream().filter(e -> e.getParamKey().equals("SMTP_PASSWORD")).findFirst().orElseThrow();
        assertThat(smtpPass.isSecret()).isTrue();
        assertThat(smtpPass.getDefaultValue()).isNull();
        // boş (henüz girilmemiş) gizli değer maskelenmez: "" döner, dolu değer ise her zaman maskelenir
        if (smtpPass.getCurrentCompanyValue() != null && !smtpPass.getCurrentCompanyValue().isEmpty()) {
            assertThat(smtpPass.getCurrentCompanyValue()).isEqualTo("********");
        }
        var posEnabled = sys.stream().filter(e -> e.getParamKey().equals("POS_ENABLED")).findFirst();
        // POS_ENABLED SALES modülünde - SYSTEM listesinde OLMAMALI
        assertThat(posEnabled).isEmpty();

        var sales = catalogController.list("SALES");
        var pe = sales.stream().filter(e -> e.getParamKey().equals("POS_ENABLED")).findFirst().orElseThrow();
        assertThat(pe.getConsumedBy()).isNotEmpty();
        assertThat(pe.isBound()).isTrue();
    }

    @Test
    void everyCatalogParameterIsBoundToCode() {
        // İşlevsiz (kodda hiç okunmayan) parametre kataloğa girmez; yeni bir tane eklenirse bu test kırılır.
        assertThat(com.serp.domain.parameter.catalog.ParameterCatalog.ALL)
                .filteredOn(d -> d.consumedBy().isEmpty()).extracting(d -> d.key()).isEmpty();
    }
}
