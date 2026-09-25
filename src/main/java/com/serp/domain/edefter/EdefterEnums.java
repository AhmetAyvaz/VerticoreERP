package com.serp.domain.edefter;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * bkz. PROGRESS madde 127 - e-Defter Management Engine. Modülün tüm enum'ları (pricing
 * modülündeki {@code PricingEnums} deseniyle AYNI - tek dosya, iç içe {@code public static}
 * enum'lar, JPA {@code @Enumerated(STRING)} ile kullanılır).
 *
 * <p>Merkezi state machine (spec §7): {@link EdefterState} geçiş tablosunu KENDİ içinde taşır;
 * {@code com.serp.service.edefter.EdefterStateTransitionService} TEK geçiş kapısıdır (UI/
 * controller/repository/SQL doğrudan state değiştirmez - spec §7.2).
 */
public final class EdefterEnums {

    private EdefterEnums() {}

    // ─────────────────────────────────────────────────────────────────────────
    // spec §7 - Merkezi State Machine
    // ─────────────────────────────────────────────────────────────────────────
    public enum EdefterState {
        DRAFT,
        PRECHECK_RUNNING,
        PRECHECK_FAILED,
        PRECHECK_PASSED,
        NUMBERING,
        NUMBERED,
        LOCKING,
        LOCKED,
        GENERATING,
        GENERATED,
        GENERATION_FAILED,
        SIGNING,
        SIGNED,
        SIGNING_FAILED,
        SUBMITTING,
        SUBMITTED,
        GIB_PROCESSING,
        GIB_APPROVED,
        GIB_REJECTED,
        ARCHIVING,
        ARCHIVED,
        ARCHIVE_FAILED,
        CANCELLED;

        private static final Map<EdefterState, Set<EdefterState>> GRAPH = new EnumMap<>(EdefterState.class);

        static {
            GRAPH.put(DRAFT, EnumSet.of(PRECHECK_RUNNING, CANCELLED));
            GRAPH.put(PRECHECK_RUNNING, EnumSet.of(PRECHECK_PASSED, PRECHECK_FAILED));
            GRAPH.put(PRECHECK_FAILED, EnumSet.of(PRECHECK_RUNNING, DRAFT, CANCELLED));
            GRAPH.put(PRECHECK_PASSED, EnumSet.of(NUMBERING, PRECHECK_RUNNING, DRAFT, CANCELLED));
            GRAPH.put(NUMBERING, EnumSet.of(NUMBERED, PRECHECK_PASSED));   // başarısızlıkta rollback
            GRAPH.put(NUMBERED, EnumSet.of(LOCKING));
            GRAPH.put(LOCKING, EnumSet.of(LOCKED, NUMBERED));
            GRAPH.put(LOCKED, EnumSet.of(GENERATING));
            GRAPH.put(GENERATING, EnumSet.of(GENERATED, GENERATION_FAILED));
            GRAPH.put(GENERATION_FAILED, EnumSet.of(GENERATING, LOCKED));
            GRAPH.put(GENERATED, EnumSet.of(SIGNING, GENERATING));         // regenerate (spec §68)
            GRAPH.put(SIGNING, EnumSet.of(SIGNED, SIGNING_FAILED));
            GRAPH.put(SIGNING_FAILED, EnumSet.of(SIGNING, GENERATED));
            GRAPH.put(SIGNED, EnumSet.of(SUBMITTING, GENERATING));
            GRAPH.put(SUBMITTING, EnumSet.of(SUBMITTED, GIB_REJECTED, SIGNED));
            GRAPH.put(SUBMITTED, EnumSet.of(GIB_PROCESSING, GIB_APPROVED, GIB_REJECTED));
            GRAPH.put(GIB_PROCESSING, EnumSet.of(GIB_APPROVED, GIB_REJECTED));
            GRAPH.put(GIB_REJECTED, EnumSet.of(GENERATING, SIGNING, SUBMITTING));
            GRAPH.put(GIB_APPROVED, EnumSet.of(ARCHIVING));
            GRAPH.put(ARCHIVING, EnumSet.of(ARCHIVED, ARCHIVE_FAILED));
            GRAPH.put(ARCHIVE_FAILED, EnumSet.of(ARCHIVING));
            GRAPH.put(ARCHIVED, EnumSet.noneOf(EdefterState.class));      // terminal (düzeltme AYRI lifecycle)
            GRAPH.put(CANCELLED, EnumSet.noneOf(EdefterState.class));     // terminal
        }

        public boolean canTransitionTo(EdefterState target) {
            return GRAPH.getOrDefault(this, EnumSet.noneOf(EdefterState.class)).contains(target);
        }

        public Set<EdefterState> allowedNext() {
            return EnumSet.copyOf(GRAPH.getOrDefault(this, EnumSet.noneOf(EdefterState.class)));
        }

        /** Bu state'te e-Defter kapsamındaki yevmiye kayıtları DEĞİŞTİRİLEMEZ (spec §8/§9). */
        public boolean isJournalHardLocked() {
            return ordinal() >= LOCKING.ordinal() && this != CANCELLED;
        }

        public boolean isTerminal() {
            return this == ARCHIVED || this == CANCELLED;
        }
    }

    /** spec §3.2 - e-Defter dönemi DAİMA aylıktır; bu yalnızca yükleme takvimi tercihi. */
    public enum UploadPreference {
        MONTHLY,
        TAX_PERIOD_BASED
    }

    /** spec §25 - fiscal_years.signature_method. */
    public enum SignatureMethod {
        LOCAL_QUALIFIED,
        LOCAL_MALI_MUHUR,
        CLOUD_HSM,
        INTEGRATOR
    }

    /** edefter_periods.status ile AYNI değildir - bu, muhasebe döneminin türetilmiş etiketi. */
    public enum AccountingPeriodStatus {
        OPEN,
        CLOSED,
        LOCKED
    }

    /** spec §6 - e-Defter değişmezlik kilidi (muhasebe kapanışından AYRI). */
    public enum EdefterLockStatus {
        UNLOCKED,
        LOCKED
    }

    public enum EdefterBookType {
        JOURNAL,
        GENERAL_LEDGER
    }

    /** spec §20/§21 - GENERATED_ARTIFACT / SUBMITTABLE_ARTIFACT / GIB_RESPONSE_ARTIFACT ayrımı. */
    public enum EdefterArtifactType {
        JOURNAL_XML,
        GENERAL_LEDGER_XML,
        JOURNAL_BERAT,
        GENERAL_LEDGER_BERAT,
        GIB_APPROVED_JOURNAL_BERAT,
        GIB_APPROVED_GENERAL_LEDGER_BERAT,
        SUBMISSION_RESPONSE,
        SIGNATURE_ENVELOPE,
        /** İmzalı (XAdES) defter/berat dosyaları - GİB'e yüklenen resmî dosyalar. */
        JOURNAL_XML_SIGNED,
        GENERAL_LEDGER_XML_SIGNED,
        JOURNAL_BERAT_SIGNED,
        GENERAL_LEDGER_BERAT_SIGNED,
        /** Defter Raporu (mizan beratı, DR) - aylık tek dosya; imzasız ve imzalı hâli. */
        DEFTER_RAPORU,
        DEFTER_RAPORU_SIGNED
    }

    public enum EdefterBeratStatus {
        DRAFT,
        HASHED,
        SIGNED,
        SUBMITTED,
        GIB_APPROVED,
        GIB_REJECTED
    }

    /** spec §47 - ağır işlem türleri. */
    public enum EdefterJobOperation {
        EDEFTER_PRECHECK,
        EDEFTER_NUMBERING,
        EDEFTER_GENERATION,
        EDEFTER_SIGNING,
        EDEFTER_SUBMISSION,
        EDEFTER_GIB_STATUS_CHECK,
        EDEFTER_DOWNLOAD,
        EDEFTER_ARCHIVE,
        EDEFTER_INTEGRITY_SCAN
    }

    public enum EdefterJobStatus {
        QUEUED,
        RUNNING,
        SUCCEEDED,
        FAILED,
        CANCELLED;

        public boolean isActive() {
            return this == QUEUED || this == RUNNING;
        }
    }

    public enum EdefterSubmissionStatus {
        CREATED,
        SUBMITTING,
        SUBMITTED,
        GIB_PROCESSING,
        GIB_APPROVED,
        GIB_REJECTED,
        FAILED,
        TIMEOUT
    }

    /** spec §32 - transient hatalar retry edilir; permanent hatalar EDİLMEZ. */
    public enum SubmissionErrorClass {
        TRANSIENT,
        PERMANENT,
        UNKNOWN
    }

    /** spec §10-11 - ön-uçuş denetim grupları. */
    public enum PrecheckGroup {
        ACCOUNTING,
        DOCUMENT,
        TECHNICAL
    }

    public enum PrecheckSeverity {
        ERROR,
        WARNING,
        INFO
    }

    /** spec §39 - düzeltme yöntemi TEK bir kurala hard-code EDİLMEZ. */
    public enum CorrectionType {
        REVERSAL,
        ADJUSTMENT,
        OMITTED_ENTRY,
        WRONG_ACCOUNT,
        WRONG_AMOUNT,
        WRONG_DOCUMENT_REFERENCE,
        TECHNICAL_REGENERATION,
        OTHER
    }

    public enum CorrectionStatus {
        DRAFT,
        PENDING_APPROVAL,
        APPROVED,
        APPLIED,
        REJECTED,
        CANCELLED
    }

    public enum ArchiveCopyType {
        PRIMARY,
        SECONDARY
    }

    public enum ArchiveVerifyResult {
        OK,
        MISMATCH,
        MISSING,
        UNREADABLE
    }

    /** spec §25/§29 - imza/gönderim sağlayıcı kimliği (adapter seçimi). */
    public enum SignerProviderType {
        NOT_CONFIGURED,
        INTEGRATOR,
        LOCAL_MALI_MUHUR,
        /** Yerel PKCS#12 (.p12/.pfx) sertifika dosyasıyla zarflı XAdES imzası (dosya içine gömülür). */
        LOCAL_PKCS12,
        CLOUD_HSM
    }

    public enum SubmissionProviderType {
        NOT_CONFIGURED,
        GIB_DIRECT,
        PRIVATE_INTEGRATOR,
        MOCK,
        SANDBOX
    }

    public enum GenerationRunKind {
        XML,
        BERAT,
        REGENERATION
    }
}
