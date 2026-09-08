package com.serp.service.edocument;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * bkz. PROGRESS madde 153 — entegratörün resmi e-Belge XSLT HTML'inde imza/mühür damgası kaldırılır
 * + logo firma/VertiCore logosuyla değiştirilir. Ağ / Spring YOK.
 */
class OfficialHtmlBrandingTest {

    private final OfficialHtmlBranding branding = new OfficialHtmlBranding();

    private static final String SAMPLE = """
            <html><body>
            <img alt="Firma Logo" src="data:image/jpeg;base64,AAAA">
            <img style="width:91px;" align="middle" alt="E-Fatura Logo" src="data:image/jpeg;base64,BBBB">
            <img style="max-width:150px; max-height:150px;" align="center" alt="Firma İmzası" src="data:image/jpeg;base64,CCCC">
            </body></html>""";

    @Test
    void removesSignatureStampImg() {
        String out = branding.rebrand(SAMPLE, null);
        assertThat(out).doesNotContain("Firma İmzası");
        assertThat(out).doesNotContain("base64,CCCC");
    }

    @Test
    void keepsGibEmblem() {
        String out = branding.rebrand(SAMPLE, null);
        assertThat(out).contains("alt=\"E-Fatura Logo\"");
        assertThat(out).contains("base64,BBBB");
    }

    @Test
    void swapsCompanyLogoSrcWhenProvided() {
        String out = branding.rebrand(SAMPLE, "data:image/png;base64,ZZZ");
        assertThat(out).contains("<img alt=\"Firma Logo\" src=\"data:image/png;base64,ZZZ\">");
        assertThat(out).doesNotContain("base64,AAAA");
    }

    @Test
    void fallsBackToVerticoreLogoWhenCompanyLogoBlank() {
        // branding/verticore-logo.png test classpath'inde → "Firma Logo" src'si VertiCore'a döner
        String out = branding.rebrand(SAMPLE, null);
        assertThat(out).contains("alt=\"Firma Logo\"");
        assertThat(out).contains("data:image/png;base64,");
        assertThat(out).doesNotContain("base64,AAAA");
    }

    @Test
    void despatchHtmlSwapsRightAlignedLogoAndRemovesSignature() {
        // e-İrsaliye resmi HTML: firma logosu align='right' + data:image (anlamlı alt yok),
        // GİB amblemi align="middle" (dokunulmaz), imza alt="Firma İmzası".
        String despatch = "<html><body>"
                + "<img style=\"width:91px;\" align=\"middle\" alt=\"E-Fatura Logo\" src=\"data:image/jpeg;base64,SEAL\">"
                + "<img style='max-width:300px;float:right' align='right' alt='' src='data:image/png;base64,KARAGOZ'/>"
                + "<img align='center' alt='Firma İmzası' src='data:image/jpeg;base64,SIGN'/>"
                + "</body></html>";
        String out = branding.rebrand(despatch, "data:image/png;base64,MYLOGO");
        assertThat(out).contains("src='data:image/png;base64,MYLOGO'");
        assertThat(out).doesNotContain("KARAGOZ");
        assertThat(out).contains("base64,SEAL"); // GİB amblemi korundu
        assertThat(out).doesNotContain("Firma İmzası");
        assertThat(out).doesNotContain("base64,SIGN");
    }

    @Test
    void nullOrBlankHtmlPassthrough() {
        assertThat(branding.rebrand(null, null)).isNull();
        assertThat(branding.rebrand("  ", null)).isEqualTo("  ");
    }
}
