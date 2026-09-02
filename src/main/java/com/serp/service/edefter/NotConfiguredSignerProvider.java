package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - spec §25. Varsayılan imza sağlayıcı: imzalama YAPILANDIRILMADI.
 * ({@code EInvoiceIntegratorClient.notConfigured()} ile AYNI ilke - sessiz simülasyona
 * dönülmez, açık bir "yapılandırılmadı" hatası verilir.)
 */
@Component
public class NotConfiguredSignerProvider implements SignerProvider {

    @Override
    public SignerProviderType type() {
        return SignerProviderType.NOT_CONFIGURED;
    }

    @Override
    public boolean isConfigured(Long companyId) {
        return false;
    }

    @Override
    public SignResult sign(SignRequest request) {
        throw EdefterException.conflict("SIGNER_NOT_CONFIGURED",
                "e-Defter imzalama yapılandırılmadı. Sistem > Entegrasyonlar'dan bir imza sağlayıcı "
                        + "(EDEFTER_SIGN_PROVIDER=INTEGRATOR + EDEFTER_SIGN_ENDPOINT + INTEGRATOR_SIGNING_TOKEN sırrı) tanımlayın.");
    }
}
