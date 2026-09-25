package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.handler.EdefterLocalSignerProviderHandler;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Collections;
import org.springframework.stereotype.Component;

/**
 * Yerel PKCS#12 (.p12/.pfx) sertifikasıyla imza: anahtar sunucudaki dosyadan, parola Entegrasyon Merkezi'nde şifreli tutulan
 * ayardan okunur (bellekte kalır, loglanmaz). İmza, dosyanın içine gömülen zarflı XAdES'tir; bu yüzden ayrık imza
 * {@link #sign} kullanılmaz - {@link EdefterSigningService} {@link #load} ile anahtarı alıp {@link EdefterXadesSigner} ile imzalar.
 */
@Component
public class LocalPkcs12SignerProvider implements SignerProvider {

    private final IntegrationConfigService integrationConfigService;

    public LocalPkcs12SignerProvider(IntegrationConfigService integrationConfigService) {
        this.integrationConfigService = integrationConfigService;
    }

    public record KeyMaterial(PrivateKey privateKey, X509Certificate certificate) {}

    @Override
    public SignerProviderType type() {
        return SignerProviderType.LOCAL_PKCS12;
    }

    @Override
    public boolean isConfigured(Long companyId) {
        return integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER)
                .filter(ctx -> EdefterLocalSignerProviderHandler.CODE.equals(ctx.providerCode()))
                .map(ctx -> !ctx.get("pkcs12Path", "").isBlank() && !ctx.get("pkcs12Password", "").isBlank()).orElse(false);
    }

    @Override
    public SignResult sign(SignRequest request) {
        throw EdefterException.conflict("SIGNER_NOT_CONFIGURED",
                "Yerel PKCS#12 imzası dosya içine gömülür; imzalama dönem imzalama adımından yapılır.");
    }

    /** Şirketin etkin yerel imza ayarındaki anahtarı ve sertifikayı yükler; geçersiz/süresi dolmuşsa anlaşılır hata verir. */
    public KeyMaterial load(Long companyId) {
        var ctx = integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER)
                .filter(c -> EdefterLocalSignerProviderHandler.CODE.equals(c.providerCode()))
                .orElseThrow(() -> EdefterException.conflict("SIGNER_NOT_CONFIGURED",
                        "Sistem > Entegrasyonlar'dan aktif bir 'e-Defter Yerel İmza (PKCS#12)' tanımlanmadan imzalama yapılamaz."));
        return read(ctx.get("pkcs12Path", ""), ctx.get("pkcs12Password", ""), ctx.get("pkcs12Alias", ""));
    }

    /** Ortak okuma (sağlık testi de kullanır). */
    public static KeyMaterial read(String path, String password, String alias) {
        Path p = Paths.get(path.trim()).toAbsolutePath().normalize();
        String name = p.getFileName() == null ? "" : p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!name.endsWith(".p12") && !name.endsWith(".pfx")) {
            throw EdefterException.conflict("SIGNER_NOT_CONFIGURED", "Sertifika dosyası .p12 veya .pfx olmalıdır.");
        }
        if (!Files.isRegularFile(p)) {
            throw EdefterException.conflict("SIGNER_NOT_CONFIGURED", "Sertifika dosyası sunucuda bulunamadı: " + p);
        }
        try (InputStream in = Files.newInputStream(p)) {
            KeyStore ks = KeyStore.getInstance("PKCS12");
            ks.load(in, password.toCharArray());
            String use = alias == null || alias.isBlank() ? firstKeyAlias(ks) : alias.trim();
            PrivateKey key = (PrivateKey) ks.getKey(use, password.toCharArray());
            X509Certificate cert = (X509Certificate) ks.getCertificate(use);
            if (key == null || cert == null) {
                throw new IllegalStateException("'" + use + "' kaydında özel anahtar/sertifika yok.");
            }
            cert.checkValidity(); // süresi dolmuş sertifikayla imza atılmaz
            return new KeyMaterial(key, cert);
        } catch (java.security.cert.CertificateExpiredException | java.security.cert.CertificateNotYetValidException e) {
            throw EdefterException.conflict("SIGNER_NOT_CONFIGURED", "İmza sertifikası geçerli değil (süresi dolmuş veya henüz başlamamış).");
        } catch (Exception e) {
            throw EdefterException.conflict("SIGNER_NOT_CONFIGURED", "PKCS#12 dosyası açılamadı (parola/dosya biçimi): " + e.getMessage());
        }
    }

    private static String firstKeyAlias(KeyStore ks) throws java.security.KeyStoreException {
        for (String a : Collections.list(ks.aliases())) {
            if (ks.isKeyEntry(a)) {
                return a;
            }
        }
        throw new IllegalStateException("Dosyada özel anahtar içeren kayıt yok.");
    }
}
