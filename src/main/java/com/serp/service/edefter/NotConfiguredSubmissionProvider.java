package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 8 - spec §29. Varsayılan: GİB gönderimi YAPILANDIRILMADI. */
@Component
public class NotConfiguredSubmissionProvider implements EdefterSubmissionProvider {

    @Override
    public SubmissionProviderType type() {
        return SubmissionProviderType.NOT_CONFIGURED;
    }

    @Override
    public boolean isConfigured(Long companyId) {
        return false;
    }

    @Override
    public SubmitResult submit(SubmitRequest request) {
        throw EdefterException.conflict("SUBMISSION_NOT_CONFIGURED",
                "e-Defter GİB gönderimi yapılandırılmadı. Sistem > Entegrasyonlar'dan bir gönderim sağlayıcı "
                        + "(EDEFTER_SUBMIT_PROVIDER) tanımlayın.");
    }

    @Override
    public StatusResult checkStatus(StatusRequest request) {
        throw EdefterException.conflict("SUBMISSION_NOT_CONFIGURED", "e-Defter GİB gönderimi yapılandırılmadı.");
    }
}
