package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.MasterDataItem;
import com.serp.domain.user.UserRole;
import com.serp.repository.MasterDataItemRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.BusinessRuleViolationException;
import com.serp.web.dto.MasterDataItemDto;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Muhasebe Hesap Tanımları" araştırması (docs/muhasebe-hesap-tanimlari-tasarim.md) - Fatura Tipi
 * (SATIS/IADE/TEVKIFAT/ISTISNA) ve Ödeme Tipi (NAKIT/KREDI_KARTI/HAVALE_EFT/CEK_SENET) kodları
 * ~19 dosyada TAM string değeriyle karşılaştırılıyor (PaymentController, SalesInvoiceService,
 * PostingBlueprintRegistry...). V228 bu satırları `is_system=true` yapar; bu test jenerik Kurulum
 * ekranının artık bunların KODUNU değiştirmesine/silmesine izin vermediğini, adının ve aktif/pasif
 * durumunun hâlâ düzenlenebilir kaldığını, ve TRY'nin (isSystemCurrency) pasife alınamadığını
 * doğrular.
 */
@SpringBootTest
@Transactional
class MasterDataSystemProtectionTest {

    private static final Long COMPANY = 1L;

    @Autowired MasterDataController controller;
    @Autowired MasterDataItemRepository repository;

    @BeforeEach
    void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "mdi.guard.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private MasterDataItem findSystemRow(String category, String code) {
        return repository.findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, category, code).orElseThrow();
    }

    @Test
    void systemPaymentType_codeCannotBeChanged_butNameAndStatusCan() {
        MasterDataItem nakit = findSystemRow("PAYMENT_TYPE", "NAKIT");
        assertThat(nakit.getIsSystem()).isTrue();

        MasterDataItemDto changeCode = new MasterDataItemDto();
        changeCode.setCode("NAKIT_2");
        changeCode.setName(nakit.getName());
        changeCode.setIsActive(true);
        assertThatThrownBy(() -> controller.update(nakit.getId(), changeCode))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("çekirdek");

        MasterDataItemDto renameOnly = new MasterDataItemDto();
        renameOnly.setCode("NAKIT");
        renameOnly.setName("Nakit (Kasa)");
        renameOnly.setIsActive(false);
        var resp = controller.update(nakit.getId(), renameOnly);
        assertThat(resp.getBody().getName()).isEqualTo("Nakit (Kasa)");
        assertThat(resp.getBody().getCode()).isEqualTo("NAKIT");
        assertThat(resp.getBody().getIsActive()).isFalse();
    }

    @Test
    void systemInvoiceType_codeCannotBeChanged() {
        MasterDataItem satis = findSystemRow("INVOICE_TYPE", "SATIS");
        assertThat(satis.getIsSystem()).isTrue();

        MasterDataItemDto req = new MasterDataItemDto();
        req.setCode("SATIS_YENI");
        req.setName(satis.getName());
        assertThatThrownBy(() -> controller.update(satis.getId(), req))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void systemCurrency_TRY_cannotBeDeactivated_orCodeChanged() {
        MasterDataItem tryItem = findSystemRow("CURRENCY", "TRY");
        assertThat(tryItem.getIsSystemCurrency()).isTrue();

        MasterDataItemDto deactivate = new MasterDataItemDto();
        deactivate.setCode("TRY");
        deactivate.setName(tryItem.getName());
        deactivate.setIsActive(false);
        assertThatThrownBy(() -> controller.update(tryItem.getId(), deactivate))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("TRY");

        MasterDataItemDto changeCode = new MasterDataItemDto();
        changeCode.setCode("XTR");
        changeCode.setName(tryItem.getName());
        changeCode.setIsActive(true);
        assertThatThrownBy(() -> controller.update(tryItem.getId(), changeCode))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void nonSystemRow_codeStillFreelyEditable() {
        MasterDataItemDto create = new MasterDataItemDto();
        create.setCategory("PAYMENT_TYPE");
        create.setCode("KISMEN_TAKSIT");
        create.setName("Kismen Taksitli");
        var created = controller.create(create).getBody();
        assertThat(created.getIsSystem()).isFalse();

        MasterDataItemDto update = new MasterDataItemDto();
        update.setCode("TAKSIT");
        update.setName("Taksitli");
        var updated = controller.update(created.getId(), update).getBody();
        assertThat(updated.getCode()).isEqualTo("TAKSIT");
    }

    @Test
    void currencyCodesEndpoint_returnsIsoCatalog() {
        var codes = controller.currencyCodes();
        assertThat(codes).isNotEmpty();
        assertThat(codes).anyMatch(c -> "USD".equals(c.code()) && "$".equals(c.symbol()));
        assertThat(codes).anyMatch(c -> "TRY".equals(c.code()));
    }
}
