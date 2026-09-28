package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.catalog.LegalRates;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.repository.IncomeTaxWithholdingCodeRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Q2: yasal oranlar tarihli çözülür ve Kontrol Paneli'nden kalkmıştır; stopaj oranı şirket tablosundadır. */
@SpringBootTest
@Transactional
class LegalRateServiceTest {

    private static final Long COMPANY = 1L;
    private static final String KEY = "VERGI_TEVKIFAT_ALT_SINIR";

    @Autowired LegalRateService legalRateService;
    @Autowired ParameterCatalogService parameterCatalogService;
    @Autowired IncomeTaxWithholdingCodeRepository incomeTaxRepo;

    @Test
    void deger_belge_tarihine_gore_cozulur_ve_yeni_kayit_oncekini_kapatir() {
        legalRateService.add(COMPANY, 1L, KEY, "15000", LocalDate.of(2030, 1, 1), "test");
        legalRateService.add(COMPANY, 1L, KEY, "18000", LocalDate.of(2031, 1, 1), "test");

        assertThat(legalRateService.decimal(COMPANY, KEY, LocalDate.of(2030, 12, 31))).isEqualByComparingTo("15000");
        assertThat(legalRateService.decimal(COMPANY, KEY, LocalDate.of(2031, 6, 1))).isEqualByComparingTo("18000");
    }

    @Test
    void tarihli_kayit_yoksa_katalog_varsayilani_gecerlidir() {
        assertThat(legalRateService.decimal(COMPANY, "TAX_BABS_THRESHOLD", LocalDate.of(1999, 1, 1)))
                .isEqualByComparingTo(new BigDecimal(ParameterCatalog.byKey("TAX_BABS_THRESHOLD").orElseThrow().defaultValue()));
    }

    @Test
    void yasal_olmayan_anahtar_reddedilir_ve_yasal_oranlar_kontrol_panelinde_gorunmez() {
        assertThatThrownBy(() -> legalRateService.add(COMPANY, 1L, "SEC_MIN_PASSWORD_LENGTH", "6", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(parameterCatalogService.list(COMPANY, null)).noneMatch(e -> LegalRates.is(e.getParamKey()));
        assertThat(legalRateService.list(COMPANY)).hasSize(LegalRates.KEYS.size());
    }

    @Test
    void stopaj_oranlari_parametreden_tabloya_tasindi() {
        assertThat(ParameterCatalog.byKey("TAX_SMM_WITHHOLDING_RATE")).isEmpty();
        assertThat(ParameterCatalog.byKey("TAX_MUSTAHSIL_WITHHOLDING_RATE")).isEmpty();
        assertThat(incomeTaxRepo.findFirstByCompanyIdAndReceiptTypeAndIsActiveTrue(COMPANY, "SMM"))
                .hasValueSatisfying(c -> assertThat(c.getRatePercent().signum()).isPositive());
        assertThat(incomeTaxRepo.findFirstByCompanyIdAndReceiptTypeAndIsActiveTrue(COMPANY, "MUSTAHSIL")).isPresent();
    }
}
