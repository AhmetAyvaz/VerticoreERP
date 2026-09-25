package com.serp.service.integration.handler;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.LocalPkcs12SignerProvider;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationFormField;
import com.serp.service.integration.IntegrationProviderDefinition;
import com.serp.service.integration.IntegrationProviderHandler;
import com.serp.service.integration.IntegrationResult;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * e-Defter Yerel İmza (PKCS#12): defter ve beratları sunucudaki .p12/.pfx sertifikasıyla, GİB'in istediği zarflı XAdES imzasıyla
 * imzalar. Gönderim otomatik değildir; imzalı dosyalar dönem ekranından zip olarak indirilip e-Defter Uygulaması'na (edefter.gov.tr)
 * yüklenir. Parola şifreli saklanır. (Aynı kategoride tek aktif tanım vardır: entegratör imzası ile birlikte kullanılmaz.)
 */
@Component
public class EdefterLocalSignerProviderHandler implements IntegrationProviderHandler {

    public static final String CODE = "EDEFTER_LOCAL_PKCS12";

    private static final IntegrationProviderDefinition DEF = new IntegrationProviderDefinition(
            CODE, IntegrationCategory.EDEFTER, "e-Defter Yerel İmza (PKCS#12)",
            "Defter ve beratları sunucudaki PKCS#12 (.p12/.pfx) mali mühür/e-imza dosyanızla imzalar; imzalı dosyaları dönem ekranından zip "
                    + "olarak indirip GİB e-Defter Uygulaması'na yüklersiniz. Sertifika dosyası yalnızca sunucuda durur, parola şifreli saklanır.",
            List.of(
                    IntegrationFormField.text("pkcs12Path", "Sertifika Dosya Yolu (.p12/.pfx, sunucuda)", true),
                    IntegrationFormField.secret("pkcs12Password", "Sertifika Parolası", true),
                    IntegrationFormField.text("pkcs12Alias", "Kayıt Adı (boşsa özel anahtarlı ilk kayıt)", false)),
            true,   // supportsHealthCheck
            true);  // wired

    @Override
    public IntegrationProviderDefinition definition() {
        return DEF;
    }

    /** Sağlık testi: dosyayı açar, anahtarı ve sertifika geçerliliğini doğrular; parolayı/anahtarı asla döndürmez. */
    @Override
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        try {
            var km = LocalPkcs12SignerProvider.read(ctx.get("pkcs12Path", ""), ctx.get("pkcs12Password", ""), ctx.get("pkcs12Alias", ""));
            return new IntegrationResult("HEALTHY", 200, "Sertifika: " + km.certificate().getSubjectX500Principal().getName()
                    + " - geçerlilik sonu: " + km.certificate().getNotAfter(), null);
        } catch (EdefterException e) {
            return IntegrationResult.notConfigured(e.getMessage());
        }
    }
}
