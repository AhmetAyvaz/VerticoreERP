package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SubmissionErrorClass;
import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - spec §29, §33. GİB / özel entegratör gönderim soyutlaması.
 *
 * <p>Impl'ler: {@link NotConfiguredSubmissionProvider} (varsayılan), {@link
 * MockSubmissionProvider} (yerel demo - gerçek GİB YOK), {@link IntegratorSubmissionProvider}
 * (HTTP). Yanıt YALNIZCA HTTP 200 ile değerlendirilmez - {@link SubmitResult}/{@link
 * StatusResult} gövde/durum/referans/hata alanlarını taşır (spec §33).
 */
public interface EdefterSubmissionProvider {

    SubmissionProviderType type();

    boolean isConfigured(Long companyId);

    SubmitResult submit(SubmitRequest request);

    StatusResult checkStatus(StatusRequest request);

    record SubmitRequest(Long companyId, Long periodId, String environment, java.util.List<BeratPayload> berats) {}

    record BeratPayload(Long beratArtifactId, String bookType, int partNumber, String beratXml,
            String beratSha256, String signatureValue) {}

    /** @param accepted GİB/entegratör beratı KABUL etti mi (spec §33 - HTTP 200 tek başına yeterli değil) */
    record SubmitResult(boolean accepted, String gibReference, String gibSubmissionId,
            String responseCode, String responseMessage, boolean rejected,
            String errorCode, String errorMessage, SubmissionErrorClass errorClass) {

        public static SubmitResult ok(String ref, String subId, String msg) {
            return new SubmitResult(true, ref, subId, "OK", msg, false, null, null, null);
        }

        public static SubmitResult permanentReject(String code, String msg) {
            return new SubmitResult(false, null, null, "REJECTED", msg, true, code, msg, SubmissionErrorClass.PERMANENT);
        }

        public static SubmitResult transientFailure(String code, String msg) {
            return new SubmitResult(false, null, null, "TRANSIENT_ERROR", msg, false, code, msg, SubmissionErrorClass.TRANSIENT);
        }
    }

    record StatusRequest(Long companyId, Long periodId, String gibSubmissionId) {}

    /** @param state PROCESSING | APPROVED | REJECTED | UNKNOWN */
    record StatusResult(String state, String gibReference,
            java.util.Map<Long, String> approvedBeratHashByArtifactId,
            String message) {}
}
