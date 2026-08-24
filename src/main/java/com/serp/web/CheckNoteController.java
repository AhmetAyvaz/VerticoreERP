package com.serp.web;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.CheckDirection;
import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import com.serp.domain.finance.InstrumentType;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.FinanceJournalPostingService;
import com.serp.service.FinanceJournalPostingService.Line;
import com.serp.web.dto.CheckNoteDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. serp-spec.md SS4.5/SS4.6 (Cek/Senet Kayit ve Hareketleri).
 *
 * <p>bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 3 - "Status Lifecycle &amp;
 * Dynamic Virman": ALINAN yon icin TAHSIL_EDILDI'ye gecis artik ZORUNLU bir "Tahsilat
 * Bankasi" (collectionCashBankAccountId) ister ve otomatik [Secilen Kart] BORC / 101.01
 * Alinan Cekler ALACAK virmanini keser; KARSILIKSIZ/IADE_EDILDI ilgili carinin borcunu
 * yeniden yansitir. <b>Bilincli kapsam siniri:</b> bu otomasyon YALNIZCA ALINAN yon icindir
 * - GOREV metni literal olarak yalnizca bu senaryoyu tarif eder ("paranin GIRECEGI...");
 * VERILEN cek/senetlerin TAHSIL_EDILDI'ye (odendi) gecisinde henuz otomatik postalama YOK
 * (mevcut, degistirilmemis "Faz 2" davranisi - bkz. PROGRESS.md).
 */
@RestController
@RequestMapping("/api/finance/checks")
public class CheckNoteController {

    private final CheckNoteRepository checkNoteRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final FinanceJournalPostingService financeJournalPostingService;

    public CheckNoteController(
            CheckNoteRepository checkNoteRepository,
            CashBankAccountRepository cashBankAccountRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            JournalEntryRepository journalEntryRepository,
            FinanceJournalPostingService financeJournalPostingService) {
        this.checkNoteRepository = checkNoteRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.financeJournalPostingService = financeJournalPostingService;
    }

    @GetMapping
    public List<CheckNoteDto> list() {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order".
        Long companyId = CurrentUser.get().companyId();
        return checkNoteRepository.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<CheckNoteDto> get(@PathVariable Long id) {
        return checkNoteRepository.findById(id).map(c -> ResponseEntity.ok(toDto(c))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @Transactional
    public CheckNoteDto create(@RequestBody CheckNoteDto request, @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        Long companyId = CurrentUser.get().companyId();
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<CheckNote> existing = checkNoteRepository.findByCompanyIdAndIdempotencyKey(companyId, idempotencyKey);
            if (existing.isPresent()) {
                return toDto(existing.get());
            }
        }

        CheckNote checkNote = new CheckNote();
        checkNote.setCompanyId(companyId);
        checkNote.setInstrumentType(InstrumentType.valueOf(request.getInstrumentType()));
        checkNote.setDirection(CheckDirection.valueOf(request.getDirection()));
        checkNote.setPartyType(PartyType.valueOf(request.getPartyType()));
        checkNote.setPartyId(request.getPartyId());
        checkNote.setInstrumentNumber(request.getInstrumentNumber());
        checkNote.setBankName(request.getBankName());
        checkNote.setDueDate(request.getDueDate());
        checkNote.setAmount(request.getAmount());
        checkNote.setCashBankAccountId(request.getCashBankAccountId());
        checkNote.setCreatedAt(LocalDateTime.now());
        checkNote.setCreatedBy(CurrentUser.get().userId());
        checkNote.setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
        return toDto(checkNoteRepository.save(checkNote));
    }

    /** bkz. sinif yorumu. `collectionCashBankAccountId` yalnizca ALINAN + TAHSIL_EDILDI
     * gecisinde ZORUNLUDUR ("Tahsilat Bankasi" dropdown'u - bkz. GOREV bolum 3). */
    @PatchMapping("/{id}/status")
    @Transactional
    public ResponseEntity<CheckNoteDto> updateStatus(
            @PathVariable Long id, @RequestParam String status, @RequestParam(required = false) Long collectionCashBankAccountId) {
        Long companyId = CurrentUser.get().companyId();
        return checkNoteRepository
                .findById(id)
                .filter(c -> companyId.equals(c.getCompanyId()))
                .map(checkNote -> {
                    CheckStatus newStatus = CheckStatus.valueOf(status);

                    if (checkNote.getDirection() == CheckDirection.ALINAN && newStatus == CheckStatus.TAHSIL_EDILDI) {
                        postCollection(checkNote, collectionCashBankAccountId);
                    } else if (checkNote.getDirection() == CheckDirection.ALINAN
                            && (newStatus == CheckStatus.KARSILIKSIZ || newStatus == CheckStatus.IADE_EDILDI)) {
                        reinstatePartyDebt(checkNote);
                    }

                    checkNote.setStatus(newStatus);
                    return ResponseEntity.ok(toDto(checkNoteRepository.save(checkNote)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GOREV bolum 3 - "Seçim yapıldığı an sistem arka planda otomatik olarak [Seçilen
     * Banka Kartı TDHP Alt Kodu] BORÇ / 101 Alınan Çekler ALACAK virman yevmiye fişini
     * kesmelidir." */
    private void postCollection(CheckNote checkNote, Long collectionCashBankAccountId) {
        if (collectionCashBankAccountId == null) {
            throw new BusinessRuleViolationException("Tahsil Edildi icin 'Tahsilat Bankasi' (paranin girecegi Kasa/Banka) secilmelidir");
        }
        CashBankAccount account = cashBankAccountRepository
                .findById(collectionCashBankAccountId)
                .orElseThrow(() -> new BusinessRuleViolationException("Tahsilat Bankasi bulunamadi: id=" + collectionCashBankAccountId));

        Long companyId = checkNote.getCompanyId();
        JournalEntry entry = financeJournalPostingService.post(
                companyId,
                java.time.LocalDate.now(),
                PostingEventType.CHECK_NOTE_COLLECTED,
                checkNote.getId(),
                // bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 2 - Belge No
                // zaten "Belge No / Kaynak" sütununda gösterildiğinden açıklamada tekrarlanmaz.
                "Çek/Senet Tahsilatı",
                CurrentUser.get().userId(),
                List.of(Line.debit(account.getAccountCode(), checkNote.getAmount()), Line.credit("101.01", checkNote.getAmount())));

        checkNote.setCashBankAccountId(account.getId());
        checkNote.setJournalEntryId(entry.getId());

        account.setCurrentBalance(account.getCurrentBalance().add(checkNote.getAmount()));
        cashBankAccountRepository.save(account);
    }

    /** bkz. GOREV bolum 3 - "KARŞILIKSIZ/İADE seçilirse ilgili cari karta borç/alacak yükü
     * otomatik yansıtılmalıdır." Cek artik "hazir deger" sayilmadigindan, temsil ettigi
     * borç/alacak ilgili cariye GERI yansitilir. */
    private void reinstatePartyDebt(CheckNote checkNote) {
        if (checkNote.getPartyType() == PartyType.CUSTOMER) {
            customerRepository.findById(checkNote.getPartyId()).ifPresent(customer -> {
                customer.setBalance(nz(customer.getBalance()).add(checkNote.getAmount()));
                customerRepository.save(customer);
            });
        } else if (checkNote.getPartyType() == PartyType.SUPPLIER) {
            supplierRepository.findById(checkNote.getPartyId()).ifPresent(supplier -> {
                supplier.setBalance(nz(supplier.getBalance()).add(checkNote.getAmount()));
                supplierRepository.save(supplier);
            });
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private CheckNoteDto toDto(CheckNote checkNote) {
        CheckNoteDto dto = new CheckNoteDto();
        dto.setId(checkNote.getId());
        dto.setCompanyId(checkNote.getCompanyId());
        dto.setInstrumentType(checkNote.getInstrumentType().name());
        dto.setDirection(checkNote.getDirection().name());
        dto.setPartyType(checkNote.getPartyType().name());
        dto.setPartyId(checkNote.getPartyId());
        dto.setInstrumentNumber(checkNote.getInstrumentNumber());
        dto.setBankName(checkNote.getBankName());
        dto.setDueDate(checkNote.getDueDate());
        dto.setAmount(checkNote.getAmount());
        dto.setStatus(checkNote.getStatus().name());
        dto.setCashBankAccountId(checkNote.getCashBankAccountId());
        dto.setJournalEntryId(checkNote.getJournalEntryId());
        if (checkNote.getJournalEntryId() != null) {
            journalEntryRepository.findById(checkNote.getJournalEntryId()).ifPresent(je -> dto.setJournalEntryNumber(je.getEntryNumber()));
        }
        return dto;
    }
}
