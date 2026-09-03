package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.InternalTransfer;
import com.serp.domain.finance.InternalTransferStatus;
import com.serp.engine.PostingContext;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.InternalTransferRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN) VE YEVMİYE OTOMASYONU ENTEGRASYONU" master promptu
 * (AUDIT_REPORT.md bulgu 2.3). GÖREV'in 5 katı iş kuralı:
 * <ol>
 *   <li>Aynı Hesap Engeli - {@link #create}'de doğrudan kontrol edilir.</li>
 *   <li>Eksi Bakiye Engeli - Kaynak hesap KASA ise `PaymentController`'daki "Kasa Yetersiz
 *       Bakiye Guard'ı" ile AYNI, koşulsuz kural uygulanır (bu projede negatif kasa bakiyesi
 *       için ayrı, parametrik bir sistem parametresi YOK - GÖREV'in "INV_ALLOW_NEGATIVE_STOCK
 *       benzeri" ifadesi örnek/benzetme niteliğindeydi; gerçek karşılığı MEVCUT, zaten
 *       uygulanan bu guard'dır - ikinci, senkronsuz bir kopya YARATILMADI).</li>
 *   <li>Atomik İşlem - {@link #create}/{@link #cancel} tek bir {@code @Transactional}.</li>
 *   <li>İptal Mantığı - {@link #cancel} her iki hesabın bakiyesini VE Yevmiye Fişini
 *       (ters kayıtla) geri alır.</li>
 *   <li>Cari İzolasyonu - {@code cari_movements}/{@code Customer.balance}/{@code
 *       Supplier.balance}'a HİÇ dokunulmaz (bu servis onları hiç enjekte etmez bile).</li>
 * </ol>
 */
@Service
public class InternalTransferService {

    private final InternalTransferRepository internalTransferRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final SystemParameterService systemParameterService;
    private final JournalPostingService journalPostingService;
    private final DocumentNumberingService documentNumberingService;

    public InternalTransferService(
            InternalTransferRepository internalTransferRepository,
            CashBankAccountRepository cashBankAccountRepository,
            SystemParameterService systemParameterService,
            JournalPostingService journalPostingService,
            DocumentNumberingService documentNumberingService) {
        this.internalTransferRepository = internalTransferRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.systemParameterService = systemParameterService;
        this.journalPostingService = journalPostingService;
        this.documentNumberingService = documentNumberingService;
    }

    @Transactional
    public InternalTransfer create(Long companyId, Long createdByUserId, Long sourceAccountId, Long targetAccountId, BigDecimal amount, LocalDate transferDate, String description) {
        if (!systemParameterService.getBoolean(companyId, "FIN_ENABLE_INTERNAL_TRANSFER", true)) {
            throw new BusinessRuleViolationException("Kasa/Banka İç Transfer (Virman) modülü bu şirket için kapalı.");
        }
        // Kural 1 - Aynı Hesap Engeli.
        if (sourceAccountId == null || targetAccountId == null || sourceAccountId.equals(targetAccountId)) {
            throw new BusinessRuleViolationException("Kaynak Hesap ile Hedef Hesap aynı olamaz.");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessRuleViolationException("Transfer tutarı sıfırdan büyük olmalıdır.");
        }
        CashBankAccount source = cashBankAccountRepository.findById(sourceAccountId)
                .orElseThrow(() -> new BusinessRuleViolationException("Kaynak Hesap bulunamadı."));
        CashBankAccount target = cashBankAccountRepository.findById(targetAccountId)
                .orElseThrow(() -> new BusinessRuleViolationException("Hedef Hesap bulunamadı."));

        InternalTransfer transfer = new InternalTransfer();
        transfer.setCompanyId(companyId);
        transfer.setTransferNumber(documentNumberingService.next("VRM", LocalDateTime.now().getYear(), internalTransferRepository.countByCompanyId(companyId) + 1));
        transfer.setTransferDate(transferDate == null ? LocalDate.now() : transferDate);
        transfer.setSourceAccountId(source.getId());
        transfer.setTargetAccountId(target.getId());
        transfer.setAmount(amount);
        transfer.setDescription(description);
        transfer.setStatus(InternalTransferStatus.COMPLETED);
        transfer.setCreatedBy(createdByUserId);
        transfer.setCreatedAt(LocalDateTime.now());

        // Kural 3 - Atomik İşlem (bkz. PROGRESS madde 131 - test.md CODE-07): bakiyeler + Yevmiye
        // Fişi AYNI transaction içinde; KASA çıkışında bakiye negatife düşecekse koşullu UPDATE
        // 0 satır günceller → 409 (yarış penceresi yok).
        int srcUpdated = source.getAccountType() == AccountType.KASA
                ? cashBankAccountRepository.applyBalanceDeltaIfNonNegative(source.getId(), amount.negate())
                : cashBankAccountRepository.applyBalanceDelta(source.getId(), amount.negate());
        if (source.getAccountType() == AccountType.KASA && srcUpdated == 0) {
            throw new BusinessRuleViolationException(
                    "Yetersiz Kasa Bakiyesi: transfer tutarı (" + amount + ") kasa bakiyesinden büyük.");
        }
        cashBankAccountRepository.applyBalanceDelta(target.getId(), amount);

        InternalTransfer saved = internalTransferRepository.save(transfer);

        JournalEntry entry = journalPostingService.post(postingContext(saved, source, target, false));
        saved.setJournalEntryId(entry.getId());
        return internalTransferRepository.save(saved);
    }

    /** Kural 4 - İptal: her iki hesabın bakiyesi eski haline döner, orijinal Yevmiye Fişi'nin
     * BİREBİR tersi (aynı posting_rule, taraflar TERSİNDEN) postalanır. */
    @Transactional
    public InternalTransfer cancel(Long companyId, Long transferId) {
        InternalTransfer transfer = internalTransferRepository.findById(transferId)
                .filter(t -> companyId.equals(t.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("İç transfer fişi bulunamadı: id=" + transferId));
        if (transfer.getStatus() != InternalTransferStatus.COMPLETED) {
            throw new BusinessRuleViolationException("Bu iç transfer fişi zaten iptal edilmiş: id=" + transferId);
        }
        CashBankAccount source = cashBankAccountRepository.findById(transfer.getSourceAccountId())
                .orElseThrow(() -> new BusinessRuleViolationException("Kaynak Hesap bulunamadı."));
        CashBankAccount target = cashBankAccountRepository.findById(transfer.getTargetAccountId())
                .orElseThrow(() -> new BusinessRuleViolationException("Hedef Hesap bulunamadı."));

        // bkz. PROGRESS madde 131 (test.md CODE-07) - iptal: atomik ters bakiye hareketi.
        cashBankAccountRepository.applyBalanceDelta(source.getId(), transfer.getAmount());
        cashBankAccountRepository.applyBalanceDelta(target.getId(), transfer.getAmount().negate());

        journalPostingService.post(postingContext(transfer, source, target, true));

        transfer.setStatus(InternalTransferStatus.CANCELLED);
        return internalTransferRepository.save(transfer);
    }

    /** {@code reversed=true} iken taraflar (source/target) TERSİNDEN geçirilir - AYNI
     * posting_rule (DEBIT hedef/CREDIT kaynak) böylece otomatik olarak ters kaydı üretir. */
    private PostingContext postingContext(InternalTransfer transfer, CashBankAccount source, CashBankAccount target, boolean reversed) {
        Map<String, Object> extraFields = new HashMap<>();
        extraFields.put("source_account_code", reversed ? target.getAccountCode() : source.getAccountCode());
        extraFields.put("target_account_code", reversed ? source.getAccountCode() : target.getAccountCode());
        return PostingContext.builder()
                .companyId(transfer.getCompanyId())
                .eventType(PostingEventType.INTERNAL_TRANSFER_POSTED)
                .sourceDocumentId(transfer.getId())
                .grandTotal(transfer.getAmount())
                .entryDate(reversed ? LocalDate.now() : transfer.getTransferDate())
                .createdBy(transfer.getCreatedBy())
                .description((reversed ? "İptal - " : "") + "Kasa/Banka İç Transfer (Virman): " + source.getAccountName() + " → " + target.getAccountName())
                .extraFields(extraFields)
                .build();
    }
}
