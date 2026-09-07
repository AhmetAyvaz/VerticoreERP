package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.edocument.EDocumentIntegrationDetail;
import com.serp.domain.edocument.EDocumentType;
import com.serp.domain.user.UserRole;
import com.serp.repository.EDocumentIntegrationDetailRepository;
import com.serp.security.AuthenticatedPrincipal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** bkz. "Tüm e-Dönüşüm Modülleri" 2.B - /api/e-documents (detay + XML + resmi HTML). */
@SpringBootTest
@Transactional
class EDocumentControllerTest {

    private static final Long COMPANY = 1L;

    @Autowired EDocumentController controller;
    @Autowired EDocumentIntegrationDetailRepository repo;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void auth() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "admin", UserRole.ADMIN, 0L), "x", List.of()));
    }

    private EDocumentIntegrationDetail seed() {
        EDocumentIntegrationDetail d = new EDocumentIntegrationDetail();
        d.setCompanyId(COMPANY);
        d.setDocumentType(EDocumentType.SALES_INVOICE);
        d.setDocumentId(987654L);
        d.setEttn("11111111-2222-3333-4444-555555555555");
        d.setGibDocumentNumber("FAT2026000000102");
        d.setGibStatusCode(1300);
        d.setProfileType("TEMELFATURA");
        d.setOutgoingUblXml("<Invoice><cbc:ID>INV-1</cbc:ID></Invoice>");
        return repo.saveAndFlush(d);
    }

    @Test
    void detail_and_xml_returnStoredData() {
        auth();
        seed();
        var dto = controller.detail("SALES_INVOICE", 987654L);
        assertThat(dto.gibStatusCode()).isEqualTo(1300);
        assertThat(dto.gibDocumentNumber()).isEqualTo("FAT2026000000102");
        assertThat(dto.hasOutgoingXml()).isTrue();
        assertThat(dto.hasOfficialHtml()).isFalse();

        var xml = controller.xml("SALES_INVOICE", 987654L);
        assertThat(xml.getBody()).contains("<cbc:ID>INV-1</cbc:ID>");
        assertThat(xml.getHeaders().getFirst("Content-Disposition")).contains("FAT2026000000102.xml");
    }

    @Test
    void officialHtml_404_whenNotFetched() {
        auth();
        seed();
        assertThatThrownBy(() -> controller.officialHtml("SALES_INVOICE", 987654L))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void detail_404_forUnknownDocument() {
        auth();
        assertThatThrownBy(() -> controller.detail("SALES_INVOICE", 111222333L))
                .isInstanceOf(ResponseStatusException.class);
    }
}
