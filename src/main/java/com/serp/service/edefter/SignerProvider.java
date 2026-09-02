package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import java.time.LocalDateTime;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - spec §25. e-Defter berat imzalama soyutlaması.
 *
 * <p>Bu sürümde impl'ler: {@link NotConfiguredSignerProvider} (varsayılan - imzalama devre dışı)
 * ve {@link IntegratorSignerProvider} (imzalamayı entegratöre HTTP ile devreder). Yerel USB
 * Mali Mühür / Cloud HSM ADAPTER'LARI için arayüz hazırdır ancak bu sürümde kütüphane
 * eklenmedi (kullanıcı kararı - bkz. PROGRESS madde 127).
 */
public interface SignerProvider {

    SignerProviderType type();

    boolean isConfigured(Long companyId);

    SignResult sign(SignRequest request);

    record SignRequest(Long companyId, Long artifactId, String artifactType, byte[] content, String sha256Hex) {}

    /** spec §24 - HASH ≠ SIGNATURE ≠ CERTIFICATE ≠ TIMESTAMP: hepsi ayrı alanlar. */
    record SignResult(
            String signatureValue,
            String signatureFormat,
            String signatureAlgorithm,
            String certificateSerial,
            String certificateSubject,
            LocalDateTime certificateValidFrom,
            LocalDateTime certificateValidTo,
            LocalDateTime signedAt,
            String timestampToken,
            LocalDateTime timestampedAt) {}
}
