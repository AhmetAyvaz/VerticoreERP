package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - spec §29. YEREL DEMO sağlayıcı - GERÇEK GİB'e BAĞLANMAZ.
 * Beratları "kabul edilmiş" sayar ve deterministik bir referans üretir; durum sorgusunda
 * doğrudan APPROVED döner. Yalnızca demo/test ortamları için (kullanıcı bilinçli olarak
 * {@code EDEFTER_SUBMIT_PROVIDER=MOCK} seçer).
 */
@Component
public class MockSubmissionProvider implements EdefterSubmissionProvider {

    @Override
    public SubmissionProviderType type() {
        return SubmissionProviderType.MOCK;
    }

    @Override
    public boolean isConfigured(Long companyId) {
        return true;
    }

    @Override
    public SubmitResult submit(SubmitRequest req) {
        // deterministik referans: dönem + berat hash'lerinden
        String seed = req.periodId() + ":" + req.berats().stream()
                .map(BeratPayload::beratSha256).reduce("", (a, b) -> a + b);
        String ref = "MOCK-" + Integer.toHexString(seed.hashCode());
        return EdefterSubmissionProvider.SubmitResult.ok(ref, ref + "-SUB", "MOCK: berat kabul edildi (gerçek GİB DEĞİL).");
    }

    @Override
    public StatusResult checkStatus(StatusRequest req) {
        Map<Long, String> approved = new LinkedHashMap<>();
        return new StatusResult("APPROVED", req.gibSubmissionId(), approved,
                "MOCK: GİB tarafından kabul edildi (içerik denetimi anlamına GELMEZ - spec §34).");
    }
}
