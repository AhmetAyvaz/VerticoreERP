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
import com.serp.service.SystemParameterService;
import com.serp.web.dto.CheckNoteDto;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * <p>bkz. AUDIT_REPORT.md v5 bulgu 1.1/3.1/3.2 - TAMAMEN YENİDEN YAZILDI. Eski davranış: bir
 * çek/senet KABUL edildiğinde (`create`) carinin (120/320) borcuna/alacağına HİÇ dokunulmuyordu;
 * yalnızca TAHSIL_EDILDI'de bir Yevmiye Fişi kesiliyordu (ama o da cariye dokunmuyordu) - sonuç
 * olarak carinin borcu çek tahsil edildikten SONRA BİLE kapanmıyordu, üstelik KARŞILIKSIZ/İADE
 * durumunda mevcut (hiç azaltılmamış) bakiyeye BİR KERE DAHA aynı tutar ekleniyordu (çifte
 * yükleme). Ayrıca otomasyon yalnızca ALINAN yön için vardı (VERILEN çek/senet tahsil
 * edildiğinde/ödendiğinde hiçbir Yevmiye Fişi kesilmiyordu) ve hesap kodu ("101.01") Java
 * kaynak kodunda sabitti, enstrüman tipi (ÇEK/SENET) hiç ayrıştırılmıyordu (bir SENET de
 * yanlışlıkla 101'e - Alınan Çekler - postalanıyordu).
 *
 * <p><b>Yeni model (üç aşamalı, HER İKİ yön için de):</b>
 * <ol>
 *   <li><b>Kabul</b> ({@link #create}): ALINAN → [101/121] BORÇ / [120/320] ALACAK (cari
 *       BURADA kapanır - çek "hazır değer" sayılır); VERILEN → [120/320] BORÇ / [103/321]
 *       ALACAK (carinin borcu BURADA azalır). Hesap kodları artık Kontrol Paneli'nden
 *       (`FIN_CEK_ALINAN_ACCOUNT`/`FIN_SENET_ALINAN_ACCOUNT`/`FIN_CEK_VERILEN_ACCOUNT`/
 *       `FIN_SENET_VERILEN_ACCOUNT`) yönetilir, enstrüman tipine göre doğru hesap seçilir.</li>
 *   <li><b>Tahsilat/Ödeme</b> ({@link #postCollection}, `TAHSIL_EDILDI`): ALINAN → [Seçilen
 *       Kasa/Banka] BORÇ / [101/121] ALACAK (mevcut davranış); VERILEN → [103/321] BORÇ /
 *       [Seçilen Kasa/Banka] ALACAK (YENİ - eskiden hiç postalanmıyordu).</li>
 *   <li><b>Ters Kayıt</b> ({@link #reverseAndReinstate}, `KARSILIKSIZ`/`IADE_EDILDI`): hangi
 *       aşamaya kadar ilerlemişse (yalnızca Kabul mü, yoksa Tahsilat da mı işlenmiş) O aşamanın
 *       fişini/fişlerini BİREBİR ters kaydeder VE cari bakiyeyi (yalnızca Kabul'de azaltılan
 *       kadar) yeniden yükler - artık "hiç azaltılmamışı azaltma" çelişkisi yok.</li>
 * </ol>
 */
@RestController
@RequestMapping("/api/finance/checks")
public class CheckNoteController {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AccountRoleService accountRoleService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AccountMappingResolverService accountMappingResolverService;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.context.ApplicationEventPublisher events;

    private final CheckNoteRepository checkNoteRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final SystemParameterService systemParameterService;
    private final com.serp.service.AccountingPeriodLockService accountingPeriodLockService;
    private final com.serp.service.WorkflowEngine workflowEngine;
    private final com.serp.service.ExchangeRateService exchangeRateService;

    public CheckNoteController(
            CheckNoteRepository checkNoteRepository,
            CashBankAccountRepository cashBankAccountRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            JournalEntryRepository journalEntryRepository,
            FinanceJournalPostingService financeJournalPostingService,
            SystemParameterService systemParameterService,
            com.serp.service.AccountingPeriodLockService accountingPeriodLockService,
            com.serp.service.WorkflowEngine workflowEngine,
            com.serp.service.ExchangeRateService exchangeRateService) {
        this.workflowEngine = workflowEngine;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.checkNoteRepository = checkNoteRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.financeJournalPostingService = financeJournalPostingService;
        this.systemParameterService = systemParameterService;
        this.exchangeRateService = exchangeRateService;
    }

    /** bkz. test.md FIN-02 - dövizli Çek/Senet'te {@code checkNote.getAmount()} (KENDİ para
     * biriminde, örn. USD) hiçbir postalama/cari-bakiye noktasında TL'ye çevrilmeden doğrudan
     * kullanılıyordu. Kur, istemcinin gönderdiği (güvenilmez) {@code exchangeRate} DEĞİL,
     * sunucuda o ANKİ (postalama tarihli) kurdan yeniden çözülür (PaymentController'daki "Strict
     * Math Guard" ilkesiyle TUTARLI). TRY ise (en yaygın durum) hiçbir ek işlem yapmadan
     * `amount`'ı aynen döner. */
    private BigDecimal tlAmount(CheckNote checkNote) {
        String currency = checkNote.getCurrency();
        if (currency == null || "TRY".equalsIgnoreCase(currency)) {
            return checkNote.getAmount();
        }
        return exchangeRateService.convert(checkNote.getCompanyId(), checkNote.getAmount(), currency, "TRY", LocalDate.now());
    }

    @GetMapping
    public List<CheckNoteDto> list() {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order".
        Long companyId = CurrentUser.get().companyId();
        return checkNoteRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<CheckNoteDto> get(@PathVariable Long id) {
        return checkNoteRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(c -> ResponseEntity.ok(toDto(c))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @Transactional
    public CheckNoteDto create(@RequestBody CheckNoteDto request, @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        Long companyId = CurrentUser.get().companyId();
        // bkz. AUDIT_REPORT.md v5 bulgu 2.1 - eskiden bu parametre YALNIZCA menü görünürlüğünü
        // kontrol ediyordu (bkz. MenuService), API'de HİÇ okunmuyordu - Kontrol Paneli'nden
        // "kapatılan" bir modül REST çağrılarıyla tam çalışır durumda kalıyordu.
        if (!systemParameterService.getBoolean(companyId, "FIN_CHECK_NOTE_TRACKING_ENABLED", true)) {
            throw new BusinessRuleViolationException("Çek/Senet Takibi modülü bu şirket için kapalı.");
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<CheckNote> existing = checkNoteRepository.findByCompanyIdAndIdempotencyKey(companyId, idempotencyKey);
            if (existing.isPresent()) {
                return toDto(existing.get());
            }
        }

        // Denetim bulgusu: sıfır/negatif tutar, mükerrer çek no ve uç vadeler eskiden kabul ediliyordu.
        if (request.getAmount() == null || request.getAmount().signum() <= 0) {
            throw new BusinessRuleViolationException("Çek/senet tutarı sıfırdan büyük olmalıdır.");
        }
        if (request.getDueDate() == null
                || request.getDueDate().isBefore(LocalDate.now().minusYears(2))
                || request.getDueDate().isAfter(LocalDate.now().plusYears(5))) {
            throw new BusinessRuleViolationException("Vade tarihi geçersiz: bugünden en fazla 2 yıl geriye / 5 yıl ileriye olabilir.");
        }
        if (request.getInstrumentNumber() != null && !request.getInstrumentNumber().isBlank()
                && checkNoteRepository
                        .existsByCompanyIdAndInstrumentTypeAndDirectionAndBankNameAndInstrumentNumberAndIsDeletedFalseAndStatusNotIn(
                                companyId,
                                InstrumentType.valueOf(request.getInstrumentType()),
                                CheckDirection.valueOf(request.getDirection()),
                                request.getBankName(),
                                request.getInstrumentNumber(),
                                java.util.List.of(CheckStatus.IADE_EDILDI, CheckStatus.KARSILIKSIZ))) {
            throw new BusinessRuleViolationException(
                    "Bu banka ve numarayla kayıtlı bir çek/senet zaten var: " + request.getInstrumentNumber());
        }
        CheckNote checkNote = new CheckNote();
        checkNote.setCompanyId(companyId);
        checkNote.setInstrumentType(InstrumentType.valueOf(request.getInstrumentType()));
        checkNote.setDirection(CheckDirection.valueOf(request.getDirection()));
        checkNote.setPartyType(PartyType.valueOf(request.getPartyType()));
        checkNote.setPartyId(request.getPartyId());
        checkNote.setInstrumentNumber(request.getInstrumentNumber());
        checkNote.setBankName(request.getBankName());
        checkNote.setBranchName(request.getBranchName());
        checkNote.setAccountNo(request.getAccountNo());
        checkNote.setDrawerName(request.getDrawerName());
        checkNote.setDrawerTaxNo(request.getDrawerTaxNo());
        checkNote.setIssueDate(request.getIssueDate());
        checkNote.setIssuePlace(request.getIssuePlace());
        checkNote.setGuarantorName(request.getGuarantorName());
        checkNote.setDueDate(request.getDueDate());
        checkNote.setAmount(request.getAmount());
        // bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dövizli çek/senet: para birimi + deftere
        // alınan kur (boşsa TRY / kur yok - eski davranış).
        if (request.getCurrency() != null && !request.getCurrency().isBlank()) {
            checkNote.setCurrency(request.getCurrency().trim().toUpperCase());
        }
        checkNote.setExchangeRate(request.getExchangeRate());
        checkNote.setCashBankAccountId(request.getCashBankAccountId());
        checkNote.setCreatedAt(LocalDateTime.now());
        checkNote.setCreatedBy(CurrentUser.get().userId());
        checkNote.setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
        CheckNote saved = checkNoteRepository.save(checkNote);

        // bkz. sınıf yorumu "Kabul" aşaması - AUDIT_REPORT.md v5 bulgu 1.1'in asıl düzeltmesi:
        // carinin borcu/alacağı burada GERÇEKTEN kapanır (eskiden HİÇ kapanmıyordu).
        postAcceptance(saved);
        return toDto(checkNoteRepository.save(saved));
    }

    /** bkz. sınıf yorumu "Kabul" - ALINAN: [instrüman hesabı] BORÇ / [cari hesabı] ALACAK
     * (cari `balance`'ı azaltır, `applyPartyBalanceDelta(...,-amount)`); VERILEN: [cari hesabı]
     * BORÇ / [instrüman hesabı] ALACAK (cari `balance`'ı YİNE azaltır - iki yönde de bu aşama
     * "carinin bu tutar kadar hesabını KAPATIYOR" anlamına gelir, yön farkı yalnızca HANGİ
     * hesabın borç/alacak tarafında olduğunu belirler). */
    private void postAcceptance(CheckNote checkNote) {
        Long companyId = checkNote.getCompanyId();
        String instrumentAccount = resolveInstrumentAccountCode(companyId, checkNote.getInstrumentType(), checkNote.getDirection());
        // Cari hesabı: cari-özel > cari grubu bağlantısı (tanımsızsa çözümleyici belge işlemini engeller).
        String partyAccount = accountMappingResolverService.resolveOverride(
                companyId, checkNote.getPartyType(), checkNote.getPartyId(), partyAccountCode(companyId, checkNote.getPartyType()));
        // bkz. test.md FIN-02 - dövizli çek/senette TL karşılığı (native amount DEĞİL) postalanır.
        BigDecimal tlAmount = tlAmount(checkNote);
        List<Line> lines = checkNote.getDirection() == CheckDirection.ALINAN
                ? List.of(
                        Line.debit(instrumentAccount, tlAmount),
                        Line.creditParty(partyAccount, tlAmount, checkNote.getPartyType(), checkNote.getPartyId()))
                : List.of(
                        Line.debitParty(partyAccount, tlAmount, checkNote.getPartyType(), checkNote.getPartyId()),
                        Line.credit(instrumentAccount, tlAmount));
        JournalEntry entry = financeJournalPostingService.post(
                companyId,
                LocalDate.now(),
                PostingEventType.CHECK_NOTE_ACCEPTED,
                checkNote.getId(),
                "Çek/Senet Kabulü",
                CurrentUser.get().userId(),
                lines);
        checkNote.setJournalEntryId(entry.getId());
        applyPartyBalanceDelta(checkNote.getPartyType(), checkNote.getPartyId(), tlAmount.negate());
    }

    /** bkz. sınıf yorumu - AUDIT_REPORT.md v5 bulgu 3.1: hesap kodu artık Kontrol Paneli'nden
     * yönetilebilir (`FIN_*_ACCOUNT` parametreleri), enstrüman tipine (ÇEK/SENET) göre DOĞRU
     * hesap seçilir (eskiden her ikisi de yanlışlıkla "101.01"e - Alınan Çekler - postalanıyordu). */
    private String resolveInstrumentAccountCode(Long companyId, InstrumentType instrumentType, CheckDirection direction) {
        boolean senet = instrumentType == InstrumentType.SENET;
        com.serp.domain.accounting.AccountRole role = direction == CheckDirection.ALINAN
                ? (senet ? com.serp.domain.accounting.AccountRole.NOTE_RECEIVED_PORTFOLIO : com.serp.domain.accounting.AccountRole.CHECK_RECEIVED_PORTFOLIO)
                : (senet ? com.serp.domain.accounting.AccountRole.NOTE_ISSUED_PAYABLE : com.serp.domain.accounting.AccountRole.CHECK_ISSUED_PAYABLE);
        return accountRoleService.require(companyId, role);
    }

    private String partyAccountCode(Long companyId, PartyType partyType) {
        return accountRoleService.require(companyId, partyType == PartyType.CUSTOMER
                ? com.serp.domain.accounting.AccountRole.CHECK_PARTY_RECEIVABLE_120 : com.serp.domain.accounting.AccountRole.CHECK_PARTY_PAYABLE_320);
    }

    /** bkz. sinif yorumu. `collectionCashBankAccountId` her iki yön için de TAHSIL_EDILDI
     * gecisinde ZORUNLUDUR ("Tahsilat/Ödeme Bankası" dropdown'u - bkz. GOREV bolum 3, AUDIT_
     * REPORT.md v5 bulgu 3.2 ile VERILEN yönüne de genişletildi). TEMINATA_VERILDI (bkz. v5
     * bulgu 4.3) ve CIRO_EDILDI durum geçişlerinin BİLİNÇLİ OLARAK hiçbir mali etkisi yoktur -
     * TEMINATA_VERILDI salt izlenebilirlik; CIRO_EDILDI'nin gerçek muhasebeleştirilmesi
     * (çekin HANGİ ÜÇÜNCÜ TARAFA ciro edildiğinin seçilmesini gerektirir) bu ekranda henüz
     * modellenmemiş yeni bir girdi alanı ister - kapsam dışı bırakıldı, bilinçli bir eksik
     * olarak kaydedildi (bkz. PROGRESS.md). */
    /**
     * bkz. test.md 2. tur BUG-R2-007 - eskiden {@code updateStatus} HİÇBİR geçiş doğrulaması
     * yapmıyordu: {@code TAHSIL_EDILDI → TAHSIL_EDILDI} tekrar çağrılınca {@link #postCollection}
     * bir kez daha çalışıp ÇİFT banka bakiyesi + ÇİFT Yevmiye Fişi üretiyordu; {@code KARSILIKSIZ}
     * sonrası {@code IADE_EDILDI} çağrısı {@link #reverseAndReinstate}'i İKİNCİ kez çalıştırıp cari
     * bakiyeyi 2× şişiriyordu. İzin verilen geçişler açıkça tanımlandı.
     *
     * <p>bkz. test.md §15 (RC-4) FAZ 1 - geçiş grafiği artık {@code workflow_transition} tablosunda
     * ({@code document_type = 'CHECK_NOTE'}); {@link WorkflowEngine} okur. Bu ekranın "aynı duruma
     * geçiş" mesajı + 409 davranışı korundu.
     */
    @PatchMapping("/{id}/status")
    @Transactional
    public ResponseEntity<CheckNoteDto> updateStatus(
            @PathVariable Long id, @RequestParam String status, @RequestParam(required = false) Long collectionCashBankAccountId,
            @RequestParam(required = false) Long endorseeSupplierId) {
        Long companyId = CurrentUser.get().companyId();
        return checkNoteRepository
                .findByIdForUpdate(id)
                .filter(c -> companyId.equals(c.getCompanyId()))
                .map(checkNote -> {
                    CheckStatus oldStatus = checkNote.getStatus();
                    CheckStatus newStatus = CheckStatus.valueOf(status);

                    if (newStatus == oldStatus) {
                        throw new BusinessRuleViolationException(
                                "Çek/senet zaten '" + oldStatus + "' durumunda - aynı duruma geçiş yapılamaz.");
                    }
                    // bkz. test.md §15 FAZ 3 - grafik + (varsa) SpEL guard; geçersizde 409.
                    workflowEngine.assertTransitionConflict(companyId, "CHECK_NOTE", oldStatus.name(), newStatus.name(), checkNote);

                    if (newStatus == CheckStatus.TAHSIL_EDILDI) {
                        postCollection(checkNote, collectionCashBankAccountId);
                    } else if (newStatus == CheckStatus.CIRO_EDILDI) {
                        postEndorsement(checkNote, endorseeSupplierId);
                    } else if (newStatus == CheckStatus.KARSILIKSIZ || newStatus == CheckStatus.IADE_EDILDI) {
                        reverseAndReinstate(checkNote, oldStatus);
                    }

                    checkNote.setStatus(newStatus);
                    CheckNoteDto result = toDto(checkNoteRepository.save(checkNote));
                    if (newStatus == CheckStatus.KARSILIKSIZ) {
                        events.publishEvent(new com.serp.service.CheckBouncedEvent(companyId, checkNote.getId()));
                    }
                    return ResponseEntity.ok(result);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** Ciro: alınan çek/senet tedarikçiye devredilir - 320 (tedarikçi hesabı) BORÇ / 101-121 ALACAK; tedarikçi borcu azalır. */
    private void postEndorsement(CheckNote checkNote, Long supplierId) {
        if (checkNote.getDirection() != CheckDirection.ALINAN) {
            throw new BusinessRuleViolationException("Yalnızca alınan çek/senet ciro edilebilir.");
        }
        if (supplierId == null) {
            throw new BusinessRuleViolationException("Ciro için çekin devredildiği tedarikçi seçilmelidir.");
        }
        Long companyId = checkNote.getCompanyId();
        supplierRepository.findById(supplierId).filter(sp -> companyId.equals(sp.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Tedarikçi bulunamadı: id=" + supplierId));
        String instrumentAccount = resolveInstrumentAccountCode(companyId, checkNote.getInstrumentType(), checkNote.getDirection());
        String supplierAccount = accountMappingResolverService.resolveOverride(companyId, PartyType.SUPPLIER, supplierId, partyAccountCode(companyId, PartyType.SUPPLIER));
        BigDecimal tlAmount = tlAmount(checkNote);
        JournalEntry entry = financeJournalPostingService.post(companyId, java.time.LocalDate.now(), PostingEventType.CHECK_NOTE_ENDORSED,
                checkNote.getId(), "Çek/Senet Cirosu", CurrentUser.get().userId(),
                List.of(Line.debitParty(supplierAccount, tlAmount, PartyType.SUPPLIER, supplierId), Line.credit(instrumentAccount, tlAmount)));
        checkNote.setEndorsedSupplierId(supplierId);
        checkNote.setEndorsementJournalEntryId(entry.getId());
        applyPartyBalanceDelta(PartyType.SUPPLIER, supplierId, tlAmount.negate());
    }

    /** bkz. sınıf yorumu "Tahsilat/Ödeme" - ALINAN: [Seçilen Kasa/Banka] BORÇ / [101/121]
     * ALACAK (mevcut davranış); VERILEN: [103/321] BORÇ / [Seçilen Kasa/Banka] ALACAK (YENİ -
     * AUDIT_REPORT.md v5 bulgu 3.2'nin düzeltmesi, eskiden VERILEN yönü için HİÇ postalama
     * yapılmıyordu). */
    private void postCollection(CheckNote checkNote, Long collectionCashBankAccountId) {
        if (collectionCashBankAccountId == null) {
            throw new BusinessRuleViolationException("Tahsil Edildi için 'Tahsilat/Odeme Bankasi' seçilmelidir");
        }
        CashBankAccount account = cashBankAccountRepository
                .findById(collectionCashBankAccountId)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Tahsilat/Odeme Bankasi bulunamadı: id=" + collectionCashBankAccountId));

        Long companyId = checkNote.getCompanyId();
        String instrumentAccount = resolveInstrumentAccountCode(companyId, checkNote.getInstrumentType(), checkNote.getDirection());
        // bkz. test.md FIN-02 - Tahsilat/Ödeme aşamasında da AYNI TL çevrimi uygulanır (Kabul'de
        // kullanılan `tlAmount` ile TUTARLI - aksi halde 101/121 hesabı dövizli tutarla, seçilen
        // kasa/banka hesabı TL tutarla postalanır ve fiş DENGESİZ kalırdı).
        BigDecimal tlAmount = tlAmount(checkNote);
        List<Line> lines = checkNote.getDirection() == CheckDirection.ALINAN
                ? List.of(Line.debit(account.getAccountCode(), tlAmount), Line.credit(instrumentAccount, tlAmount))
                : List.of(Line.debit(instrumentAccount, tlAmount), Line.credit(account.getAccountCode(), tlAmount));
        JournalEntry entry = financeJournalPostingService.post(
                companyId,
                java.time.LocalDate.now(),
                PostingEventType.CHECK_NOTE_COLLECTED,
                checkNote.getId(),
                // bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 2 - Belge No
                // zaten "Belge No / Kaynak" sütununda gösterildiğinden açıklamada tekrarlanmaz.
                "Çek/Senet Tahsilatı",
                CurrentUser.get().userId(),
                lines);

        checkNote.setCashBankAccountId(account.getId());
        checkNote.setJournalEntryId(entry.getId());

        BigDecimal balanceDelta = checkNote.getDirection() == CheckDirection.ALINAN ? tlAmount : tlAmount.negate();
        // bkz. PROGRESS madde 131 (test.md CODE-07) - atomik bakiye hareketi.
        cashBankAccountRepository.applyBalanceDelta(account.getId(), balanceDelta);
    }

    /** bkz. sınıf yorumu "Ters Kayıt" - AUDIT_REPORT.md v5 bulgu 1.1'in ikinci yarısı: eskiden
     * bu metot yalnızca cari bakiyeye "geri ekleme" yapıyordu (hiç azaltılmamış bir bakiyeye) -
     * artık GERÇEKTEN postalanmış fiş(ler)i BİREBİR ters kaydeder VE yalnızca Kabul aşamasında
     * azaltılan tutar kadar cari bakiyeyi yeniden yükler. `oldStatus==TAHSIL_EDILDI` ise (nadir
     * ama gerçek senaryo - banka DAHA ÖNCE alacaklandırdığı bir tutarı SONRADAN ters çevirir)
     * hem Tahsilat hem Kabul fişi ters kaydedilir; aksi halde yalnızca Kabul fişi. */
    private void reverseAndReinstate(CheckNote checkNote, CheckStatus oldStatus) {
        // bkz. test.md FIN-02 - ters kayıtta da AYNI TL çevrimi (Kabul/Tahsilat aşamasında
        // uygulanan `tlAmount` ile TUTARLI - aksi halde döviz kurundaki değişim ters kayıtta
        // kalıntı bir tutarsızlık bırakırdı).
        BigDecimal tlAmount = tlAmount(checkNote);
        if (oldStatus == CheckStatus.TAHSIL_EDILDI) {
            reverseJournalEntry(checkNote, PostingEventType.CHECK_NOTE_COLLECTED, "İptal - Çek/Senet Tahsilatı");
            if (checkNote.getCashBankAccountId() != null) {
                cashBankAccountRepository.findById(checkNote.getCashBankAccountId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).ifPresent(account -> {
                    BigDecimal delta = checkNote.getDirection() == CheckDirection.ALINAN ? tlAmount.negate() : tlAmount;
                    cashBankAccountRepository.applyBalanceDelta(account.getId(), delta);
                });
            }
        }
        reverseJournalEntry(checkNote, PostingEventType.CHECK_NOTE_ACCEPTED, "İptal - Çek/Senet Kabulü");
        applyPartyBalanceDelta(checkNote.getPartyType(), checkNote.getPartyId(), tlAmount);
    }

    /** Kaynak olayına (`sourceEvent`) göre bulunan EN SON fişin satırlarını borç/alacak
     * TERSİNE çevirip yeni bir Yevmiye Fişi olarak postalar (`SalesInvoiceService#cancelApproved`
     * ile AYNI, kanıtlanmış desen) - `reversalOfEntryId` ile orijinaline bağlanır. */
    private void reverseJournalEntry(CheckNote checkNote, PostingEventType sourceEvent, String description) {
        journalEntryRepository
                .findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(checkNote.getCompanyId(), sourceEvent, checkNote.getId())
                .ifPresent(original -> {
                    // bkz. PROGRESS madde 131 (test.md GAP-13) - orijinal fişin dönemi muhasebe
                    // dönem kilidi VEYA e-Defter kilidi altındaysa çek/senet durumu geri alınamaz.
                    accountingPeriodLockService.assertNotLocked(original.getCompanyId(), original.getEntryDate());
                    List<Line> reversedLines = original.getLines().stream()
                            .map(l -> l.getDebit() != null && l.getDebit().compareTo(BigDecimal.ZERO) > 0
                                    ? new Line(l.getAccountCode(), false, l.getDebit(), l.getPartyType(), l.getPartyId())
                                    : new Line(l.getAccountCode(), true, l.getCredit(), l.getPartyType(), l.getPartyId()))
                            .toList();
                    JournalEntry reversal = financeJournalPostingService.post(
                            checkNote.getCompanyId(),
                            java.time.LocalDate.now(),
                            PostingEventType.CHECK_NOTE_REVERSED,
                            checkNote.getId(),
                            description,
                            CurrentUser.get().userId(),
                            reversedLines);
                    reversal.setReversalOfEntryId(original.getId());
                    journalEntryRepository.save(reversal);
                });
    }

    private void applyPartyBalanceDelta(PartyType partyType, Long partyId, BigDecimal delta) {
        if (partyType == PartyType.CUSTOMER) {
            customerRepository.findById(partyId).ifPresent(customer -> {
                customer.setBalance(nz(customer.getBalance()).add(delta));
                customerRepository.save(customer);
            });
        } else if (partyType == PartyType.SUPPLIER) {
            supplierRepository.findById(partyId).ifPresent(supplier -> {
                supplier.setBalance(nz(supplier.getBalance()).add(delta));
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
        dto.setBranchName(checkNote.getBranchName());
        dto.setAccountNo(checkNote.getAccountNo());
        dto.setDrawerName(checkNote.getDrawerName());
        dto.setDrawerTaxNo(checkNote.getDrawerTaxNo());
        dto.setIssueDate(checkNote.getIssueDate());
        dto.setIssuePlace(checkNote.getIssuePlace());
        dto.setGuarantorName(checkNote.getGuarantorName());
        dto.setDueDate(checkNote.getDueDate());
        dto.setAmount(checkNote.getAmount());
        dto.setCurrency(checkNote.getCurrency());
        dto.setExchangeRate(checkNote.getExchangeRate());
        dto.setStatus(checkNote.getStatus().name());
        dto.setCashBankAccountId(checkNote.getCashBankAccountId());
        dto.setJournalEntryId(checkNote.getJournalEntryId());
        if (checkNote.getJournalEntryId() != null) {
            journalEntryRepository.findById(checkNote.getJournalEntryId()).ifPresent(je -> dto.setJournalEntryNumber(je.getEntryNumber()));
        }
        return dto;
    }
}
