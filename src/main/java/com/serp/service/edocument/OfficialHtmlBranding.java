package com.serp.service.edocument;

import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 153 + kullanıcı isteği ("işaretlediğim damgayı kaldır, logo olarak bunu
 * koy"). Entegratörün (Uyumsoft {@code GetOutboxInvoiceView}) döndürdüğü RESMİ e-Belge XSLT
 * HTML'i, test hesabının (DIVENT TURIZM) logosunu ve mali mühür/imza damgasını içerir. e-Belge
 * önizleme + PDF çıktısında bu HTML markası düzeltilir:
 * <ol>
 *   <li>{@code alt="Firma İmzası"} {@code <img>} (imza/mühür damgası) TAMAMEN kaldırılır.</li>
 *   <li>{@code alt="Firma Logo"} {@code <img>}'in {@code src}'si firma logosuyla (yoksa VertiCore
 *       ürün logosu) değiştirilir.</li>
 * </ol>
 * GİB amblemi ({@code alt="E-Fatura Logo"}) DOKUNULMAZ.
 */
@Component
public class OfficialHtmlBranding {

    private static final Logger log = LoggerFactory.getLogger(OfficialHtmlBranding.class);

    /** {@code alt="Firma İmzası"} / imza — Türkçe İ/ı varyasyonlarına toleranslı, tırnak tipi ve
     * attribute sırasından bağımsız. */
    private static final Pattern SIGNATURE_IMG =
            Pattern.compile("(?is)<img\\b[^>]*\\balt=['\"][^'\"]*mzas[ıi][^'\"]*['\"][^>]*>");
    /** e-Fatura resmi HTML: {@code alt="Firma Logo"} img'inin src'si. */
    private static final Pattern LOGO_IMG_SRC =
            Pattern.compile("(?is)(<img\\b[^>]*\\balt=\"Firma Logo\"[^>]*\\bsrc=\")[^\"]*(\")");
    /** e-İrsaliye resmi HTML: firma logosu {@code align="right"} + {@code src="data:image..."}
     * (anlamlı alt yok); GİB amblemi {@code align="middle"} olduğundan eşleşmez. */
    private static final Pattern DESPATCH_LOGO_IMG_SRC =
            Pattern.compile("(?is)(<img\\b[^>]*\\balign=['\"]right['\"][^>]*\\bsrc=['\"])data:image[^'\"]*(['\"])");

    private final String verticoreLogoDataUri = loadVerticoreLogo();

    /**
     * @param officialHtml       entegratörden gelen ham resmi XSLT HTML
     * @param companyLogoDataUri firma logosu (tam {@code data:...} URI) ya da {@code null} → VertiCore fallback
     */
    public String rebrand(String officialHtml, String companyLogoDataUri) {
        if (officialHtml == null || officialHtml.isBlank()) {
            return officialHtml;
        }
        String logo = companyLogoDataUri != null && companyLogoDataUri.startsWith("data:")
                ? companyLogoDataUri
                : verticoreLogoDataUri;
        String out = SIGNATURE_IMG.matcher(officialHtml).replaceAll("");
        if (logo != null && !logo.isBlank()) {
            out = LOGO_IMG_SRC.matcher(out).replaceAll(mr -> mr.group(1) + logo + mr.group(2));
            out = DESPATCH_LOGO_IMG_SRC.matcher(out).replaceAll(mr -> mr.group(1) + logo + mr.group(2));
        }
        return out;
    }

    private static String loadVerticoreLogo() {
        try (InputStream in = new ClassPathResource("branding/verticore-logo.png").getInputStream()) {
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
        } catch (IOException | RuntimeException e) {
            log.warn("VertiCore logo (branding/verticore-logo.png) yüklenemedi: {}", e.toString());
            return null;
        }
    }
}
