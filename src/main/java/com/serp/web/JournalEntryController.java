package com.serp.web;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.JournalVoucherType;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.repository.CashBankAccountRepository;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.sales.Invoice;
import com.serp.domain.user.User;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.service.AccountingPeriodLockService;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.CariMovementService;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.SystemParameterService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import com.serp.web.dto.JournalEntryDto;
import com.serp.web.dto.JournalEntryLineDto;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. serp-spec.md SS5.2 (Yevmiye Fisi Olusturma) ve GÖREV bölüm 1-2/5.C
 * (madde 47-48) - Yevmiye Fiş Listesi entegre mimarisi + cross-navigation
 * (Belge No/Kaynak) + Ters Kayıt (Storno).
 */
@RestController
@RequestMapping("/api/accounting/journal-entries")
public class JournalEntryController {

    private static final String SCREEN_KEY = "accounting.journal_entries.form";

    private final JournalEntryRepository journalEntryRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final UserRepository userRepository;
    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final SystemParameterService systemParameterService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final CariMovementService cariMovementService;
    private final AccountingPeriodLockService accountingPeriodLockService;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final com.serp.service.ResilientJournalNumberService resilientJournalNumberService;

    public JournalEntryController(
            JournalEntryRepository journalEntryRepository,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            ChartOfAccountRepository chartOfAccountRepository,
            UserRepository userRepository,
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            SystemParameterService systemParameterService,
            DocumentNumberGenerator documentNumberGenerator,
            CariMovementService cariMovementService,
            AccountingPeriodLockService accountingPeriodLockService,
            CashBankAccountRepository cashBankAccountRepository,
            com.serp.service.ResilientJournalNumberService resilientJournalNumberService) {
        this.resilientJournalNumberService = resilientJournalNumberService;
        this.journalEntryRepository = journalEntryRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.userRepository = userRepository;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.systemParameterService = systemParameterService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.cariMovementService = cariMovementService;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.cashBankAccountRepository = cashBankAccountRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<JournalEntryDto> list() {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order": varsayılan
        // sıralama HER ZAMAN en yeni kayıt en üstte (id DESC).
        Long companyId = CurrentUser.get().companyId();
        return journalEntryRepository.findByCompanyIdOrderByIdDesc(companyId).stream()
                .filter(e -> !Boolean.TRUE.equals(e.getIsDeleted()))
                .map(e -> toDto(e, companyId))
                .toList();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public JournalEntryDto get(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        JournalEntry entry = journalEntryRepository
                .findById(id)
                .filter(e -> companyId.equals(e.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Yevmiye fisi bulunamadı: id=" + id));
        return toDto(entry, companyId);
    }

    /**
     * bkz. GÖREV bölüm 3.C.3 (Katı Kaydetme Şartları) - frontend'in `Kaydet` butonunu
     * `disabled` bıraktığı AYNI 3 şart burada da (savunmanın ikinci katmanı olarak) zorunlu
     * kılınır: (1) Borç toplamı == Alacak toplamı, (2) toplam sıfırdan büyük, (3) en az 2
     * GEÇERLİ satır (hesap kodu dolu VE borç veya alacaktan biri sıfırdan büyük).
     */
    @PostMapping
    @Transactional
    public JournalEntryDto create(@RequestBody JournalEntryDto request) {
        Long companyId = CurrentUser.get().companyId();
        JournalEntryType entryType =
                request.getEntryType() == null ? JournalEntryType.MAHSUP : JournalEntryType.valueOf(request.getEntryType());
        // bkz. PHASE 1 (Muhasebe Altyapısı) - savunma: OTOMATIK yalnızca JournalPostingService
        // (fatura onayı vb. sistem olayları) tarafından üretilir, bu uç noktadan MANUEL asla
        // gönderilemez (aksi halde DRAFT-başlangıç kuralı sessizce atlanmış olurdu).
        if (entryType == JournalEntryType.OTOMATIK) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'OTOMATIK' fiş türü yalnızca sistem tarafından üretilir, manuel oluşturulamaz.");
        }
        List<JournalEntryLineDto> validLines = validateLines(request, companyId);
        // bkz. test.md BUG-0003 - fiş tarihi tanımlı bir Mali Yıla düşmeli (DRAFT dahil).
        accountingPeriodLockService.assertDateWithinDefinedFiscalYear(
                companyId, request.getEntryDate() == null ? java.time.LocalDate.now() : request.getEntryDate());

        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(
                request.getEntryNumber() != null && !request.getEntryNumber().isBlank()
                        ? request.getEntryNumber()
                        // bkz. PROGRESS madde 115 - Numaratör Yönetimi (JOURNAL_ENTRY) tek kaynak.
                        // bkz. test.md KAT-MUHASEBE-16 - sayaç drifti self-heal.
                        : resilientJournalNumberService.next(companyId));
        entry.setEntryDate(request.getEntryDate() == null ? java.time.LocalDate.now() : request.getEntryDate());
        entry.setEntryType(entryType);
        // bkz. PROGRESS madde 114 bölüm 5 - manuel fişte VUK Fiş Tipi = seçilen entryType.
        entry.setVoucherType(toVoucherType(entryType));
        assertKasaSufficientForTediye(companyId, entry.getVoucherType(), validLines);
        entry.setDescription(request.getDescription());
        entry.setCreatedBy(CurrentUser.get().userId());
        entry.setCreatedAt(LocalDateTime.now());
        // bkz. PHASE 1 - CONFLICT #1 (onaylandı): manuel fişler artık DRAFT başlar, `POST
        // /{id}/post` ile kesinleşir (bkz. post()). Raporlara (Mizan/Bilanço/Gelir Tablosu/
        // Muavin) yalnızca POSTED fişler dahil edilir.
        entry.setStatus(JournalStatus.DRAFT);
        applyLines(entry, validLines);
        return toDto(journalEntryRepository.save(entry), companyId);
    }

    /**
     * bkz. PHASE 1 (Muhasebe Altyapısı) - Taslak (DRAFT) bir fişi kesinleştirir (POSTED).
     * Mali Yıl OPEN değilse (CLOSED/LOCKED) veya fiş tarihi ACCT_LOCK_DATE'den önceyse
     * reddedilir (bkz. GÖREV §27/§7). Mali Yıl bu tarih için hiç TANIMLI değilse (henüz
     * kurulmamışsa) kısıtlama UYGULANMAZ - geriye dönük uyumluluk (bkz. FiscalYearRepository
     * javadoc).
     */
    @PostMapping("/{id}/post")
    @Transactional
    public JournalEntryDto post(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        JournalEntry entry = journalEntryRepository
                .findById(id)
                .filter(e -> companyId.equals(e.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Yevmiye fisi bulunamadı: id=" + id));
        if (entry.getStatus() != JournalStatus.DRAFT) {
            throw new BusinessRuleViolationException("Yalnızca Taslak (DRAFT) durumundaki bir fiş postalanabilir: id=" + id);
        }
        BigDecimal totalDebit = entry.getLines().stream().map(l -> nz(l.getDebit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCredit = entry.getLines().stream().map(l -> nz(l.getCredit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        // bkz. GÖREV bölüm 24/26 - validateLines() ile AYNI ACCT_ALLOW_UNBALANCED_JOURNAL
        // parametresi (savunmanın ikinci katmanı - postalama anında da tekrar kontrol edilir).
        boolean allowUnbalanced = false; // borç = alacak zorunlu (çift kayıt ilkesi); ACCT_ALLOW_UNBALANCED_JOURNAL artık etkisiz
        if ((!allowUnbalanced && totalDebit.compareTo(totalCredit) != 0)
                || (totalDebit.signum() <= 0 && totalCredit.signum() <= 0)) {
            throw new BusinessRuleViolationException("Fiş dengesiz veya toplam sıfır - postalanamaz: id=" + id);
        }
        // bkz. test.md BUG-0003 - manuel fiş tarihi tanımlı bir Mali Yıla düşmeli.
        accountingPeriodLockService.assertDateWithinDefinedFiscalYear(companyId, entry.getEntryDate());
        assertNotLocked(companyId, entry.getEntryDate());
        entry.setStatus(JournalStatus.POSTED);
        JournalEntry posted = journalEntryRepository.save(entry);
        // bkz. GÖREV bölüm 10 (madde 63) - Manuel fiş POSTED'a geçtiği AN, 120/320 + Cari
        // Kart içeren satırlar için cari_movements'a yazılır ve bakiye bu satırların NET
        // etkisiyle güncellenir (bkz. CariMovementService). OTOMATIK fişler zaten burada asla
        // DRAFT olarak bulunmaz (her zaman doğrudan POSTED üretilir), bu yüzden ek bir
        // entryType kontrolüne gerek YOK - bu endpoint'e ulaşan her fiş zaten MANUELdir.
        cariMovementService.recordForJournalEntry(posted);
        return toDto(posted, companyId);
    }

    /** bkz. post()/update()/delete() - GÖREV §7 (Mali Yıl) ve §27 (ACCT_LOCK_DATE). ERP Sistem
     * Bütünlüğü Denetimi bulgusu 1.2 sonrası ortak mantık {@link AccountingPeriodLockService}'e
     * taşındı - artık YALNIZCA manuel fişler değil, JournalPostingService (fatura) ve
     * FinanceJournalPostingService (Tahsilat/Ödeme) de AYNI kontrolü uyguluyor. */
    private void assertNotLocked(Long companyId, LocalDate entryDate) {
        accountingPeriodLockService.assertNotLocked(companyId, entryDate);
    }

    /**
     * bkz. GÖREV bölüm 5.C (madde 48) - "Statü Kısıt Mimarisi": bu şemada ayrı bir
     * Taslak/Kesinleşti alanı YOK - `entryType` bizzat bu ayrımı taşır: `OTOMATIK` (faturadan
     * otomatik üretilmiş) fişler DAİMA kilitlidir (yalnızca /reverse ile Storno edilebilir);
     * MANUEL girilen tüm türler (MAHSUP/TAHSIL/TEDIYE/AÇILIŞ/KAPANIŞ) PRD'nin "Taslak/Geçici
     * Kayıt" katmanına karşılık gelir ve DAİMA düzenlenebilir/silinebilir (bu sistemde manuel
     * fişler için ayrı bir "kesinleştir/e-Defter mühürle" iş akışı henüz yok - bilinçli kapsam
     * kararı, bkz. PROGRESS.md madde 48).
     */
    @PutMapping("/{id}")
    @Transactional
    public JournalEntryDto update(@PathVariable Long id, @RequestBody JournalEntryDto request) {
        Long companyId = CurrentUser.get().companyId();
        JournalEntry entry = journalEntryRepository
                .findById(id)
                .filter(e -> companyId.equals(e.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Yevmiye fisi bulunamadı: id=" + id));
        assertEditableOrDeletable(entry);
        List<JournalEntryLineDto> validLines = validateLines(request, companyId);
        entry.setEntryDate(request.getEntryDate() == null ? entry.getEntryDate() : request.getEntryDate());
        // bkz. test.md BUG-0003 - güncellenen tarih de tanımlı bir Mali Yıla düşmeli.
        accountingPeriodLockService.assertDateWithinDefinedFiscalYear(companyId, entry.getEntryDate());
        entry.setEntryType(request.getEntryType() == null ? entry.getEntryType() : JournalEntryType.valueOf(request.getEntryType()));
        entry.setVoucherType(toVoucherType(entry.getEntryType()));
        assertKasaSufficientForTediye(companyId, entry.getVoucherType(), validLines);
        entry.setDescription(request.getDescription());
        entry.getLines().clear();
        applyLines(entry, validLines);
        return toDto(journalEntryRepository.save(entry), companyId);
    }

    /** bkz. update()/delete() - PHASE 1 (CONFLICT #1) ile genişletilen "Statü Kısıt Mimarisi"
     * (madde 48'in orijinal OTOMATIK guard'ı KORUNDU, YENİ olarak status==DRAFT şartı eklendi -
     * artık POSTED bir manuel fiş de doğrudan düzenlenemez/silinemez, yalnızca Ters Kayıt/Storno
     * ile düzeltilir). */
    private void assertEditableOrDeletable(JournalEntry entry) {
        if (entry.getEntryType() == JournalEntryType.OTOMATIK) {
            throw new BusinessRuleViolationException(
                    "Bu yevmiye fişi resmi bir faturadan otomatik üretilmiştir; üzerinde manuel değişiklik yapılamaz. "
                            + "Hata durumunda Fatura İptal/Storno süreci işletilmelidir.");
        }
        if (entry.getStatus() != JournalStatus.DRAFT) {
            throw new BusinessRuleViolationException(
                    "Yalnızca Taslak (DRAFT) durumundaki fişler düzenlenebilir/silinebilir; kesinleşmiş (POSTED) bir fişi "
                            + "düzeltmek için Ters Kayıt (Storno) kullanın: id=" + entry.getId());
        }
    }

    /** bkz. update() ile AYNI statü kısıtı - yalnızca manuel (OTOMATIK olmayan) fişler silinebilir. */
    @DeleteMapping("/{id}")
    @Transactional
    public org.springframework.http.ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        JournalEntry entry = journalEntryRepository
                .findById(id)
                .filter(e -> companyId.equals(e.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Yevmiye fisi bulunamadı: id=" + id));
        assertEditableOrDeletable(entry);
        entry.setIsDeleted(true);
        journalEntryRepository.save(entry);
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    /**
     * bkz. GÖREV bölüm 3.C.3 (Katı Kaydetme Şartları) - frontend'in `Kaydet` butonunu
     * `disabled` bıraktığı AYNI 3 şart burada da (savunmanın ikinci katmanı olarak) zorunlu
     * kılınır: (1) Borç toplamı == Alacak toplamı, (2) toplam sıfırdan büyük, (3) en az 2
     * GEÇERLİ satır (hesap kodu dolu VE borç veya alacaktan biri sıfırdan büyük). create() ve
     * update() ARASINDA PAYLAŞILIR (bkz. madde 48 - update() eklenirken tekrar önlendi).
     */
    private List<JournalEntryLineDto> validateLines(JournalEntryDto request, Long companyId) {
        List<JournalEntryLineDto> rawLines = request.getLines() == null ? List.of() : request.getLines();
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 5 - "her satırda Hesap Kodu seçimi
        // ZORUNLU": eskiden Borç/Alacak tutarı GİRİLMİŞ ama Hesap Kodu BOŞ bırakılmış bir
        // satır sessizce bu filtreden DÜŞÜRÜLÜYORDU (kullanıcı verisi sessizce kaybolurdu) -
        // frontend'de (bkz. JournalEntryForm.tsx `orphanLineKeys`) artık zaten engellenir,
        // ama backend de (ikinci savunma katmanı) böyle bir "yetim" satır GÖRÜRSE fişi
        // TAMAMEN reddeder (400), sessizce yok saymaz.
        boolean hasOrphanLine = rawLines.stream()
                .anyMatch(l -> (nz(l.getDebit()).signum() > 0 || nz(l.getCredit()).signum() > 0)
                        && (l.getAccountCode() == null || l.getAccountCode().isBlank()));
        if (hasOrphanLine) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Borç/Alacak tutarı girilmiş her satırda Hesap Kodu seçilmelidir.");
        }
        List<JournalEntryLineDto> validLines = rawLines.stream()
                .filter(l -> l.getAccountCode() != null && !l.getAccountCode().isBlank())
                .filter(l -> nz(l.getDebit()).signum() > 0 || nz(l.getCredit()).signum() > 0)
                .toList();
        if (validLines.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fiş içerisinde en az 2 geçerli satır bulunmalıdır.");
        }
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "entry_date", request.getEntryDate() == null ? "" : request.getEntryDate(),
                        "description", request.getDescription() == null ? "" : request.getDescription()));
        // bkz. PHASE 3 (Muhasebe Altyapısı) - GÖREV bölüm 14: "Normal durumda muhasebe
        // fişlerinde yalnızca is_selectable=true olan hesaplar kullanılabilir. Üst hesaplara
        // fiş kesilmesi: ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY = FALSE ise yasaktır." Kod
        // incelemesinde bulunan GERÇEK bir eksiklik: bu şart daha önce HİÇ kontrol
        // edilmiyordu (herhangi bir accountCode - GRUP/SINIF/ANA_HESAP dahil - kabul
        // ediliyordu). §70 test listesindeki "[ ] Parent account cannot receive journal
        // entry" / "[ ] Leaf account can receive journal entry" bu guard'ı doğrular.
        boolean allowNonLeaf = systemParameterService.getBoolean(companyId, "ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY", false);
        for (JournalEntryLineDto lineDto : validLines) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    SCREEN_KEY,
                    Map.of(
                            "account_code", lineDto.getAccountCode() == null ? "" : lineDto.getAccountCode(),
                            "line_description", lineDto.getDescription() == null ? "" : lineDto.getDescription(),
                            "debit", lineDto.getDebit() == null ? "" : lineDto.getDebit(),
                            "credit", lineDto.getCredit() == null ? "" : lineDto.getCredit()));
            if (!allowNonLeaf) {
                ChartOfAccount account = chartOfAccountRepository
                        .findByCompanyIdAndAccountCode(companyId, lineDto.getAccountCode())
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.BAD_REQUEST, "Hesap tanımlı değil: " + lineDto.getAccountCode()));
                if (!Boolean.TRUE.equals(account.getIsSelectable())) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Hesap '" + lineDto.getAccountCode() + "' bir Alt Hesap değil (" + account.getAccountLevel()
                                    + ") - yalnızca Alt Hesaplar fişte kullanılabilir.");
                }
            }
        }
        BigDecimal totalDebit = validLines.stream().map(l -> nz(l.getDebit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCredit = validLines.stream().map(l -> nz(l.getCredit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        // bkz. GÖREV bölüm 24 - varsayılan (parametre tanımsızsa) davranış DEĞİŞMEDİ (denklik
        // ZORUNLU); yalnızca ACCT_ALLOW_UNBALANCED_JOURNAL AÇIKÇA true ise gevşetilir.
        boolean allowUnbalanced = false; // borç = alacak zorunlu (çift kayıt ilkesi); ACCT_ALLOW_UNBALANCED_JOURNAL artık etkisiz
        if (!allowUnbalanced && totalDebit.compareTo(totalCredit) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Borc ve alacak toplamlari esit değil");
        }
        if (totalDebit.signum() <= 0 && totalCredit.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Toplam tutar sifirdan buyuk olmalıdır");
        }
        return validLines;
    }

    private void applyLines(JournalEntry entry, List<JournalEntryLineDto> lineDtos) {
        for (JournalEntryLineDto lineDto : lineDtos) {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(lineDto.getAccountCode());
            line.setDescription(lineDto.getDescription());
            line.setDebit(nz(lineDto.getDebit()));
            line.setCredit(nz(lineDto.getCredit()));
            line.setDocumentType(lineDto.getDocumentType() == null || lineDto.getDocumentType().isBlank()
                    ? null
                    : com.serp.domain.accounting.JournalDocumentType.valueOf(lineDto.getDocumentType()));
            line.setDocumentDate(lineDto.getDocumentDate());
            line.setDocumentNumber(lineDto.getDocumentNumber());
            // bkz. AUDIT_REPORT.md bulgu 1.1 - manuel fiş formunda kullanıcı bir satıra döviz
            // cinsi/tutar/kur girebilir (bkz. JournalEntryForm.tsx "Kur Getir"); debit/credit'e
            // DOKUNULMAZ (istemci zaten TL karşılığını debit/credit'e yazar) - bu 3 alan salt
            // izlenebilirlik amaçlıdır.
            if (lineDto.getOriginalCurrency() != null && !lineDto.getOriginalCurrency().isBlank()) {
                line.setOriginalCurrency(lineDto.getOriginalCurrency().toUpperCase());
                line.setOriginalAmount(lineDto.getOriginalAmount());
                line.setExchangeRate(lineDto.getExchangeRate());
            }
            // bkz. GÖREV bölüm 3.B.6 - Cari alanı yalnızca 120/320 önekli hesaplarda anlamlıdır;
            // baska bir hesapta gonderilse dahi (istemci zaten kilitliyor, burasi ikinci savunma
            // katmanidir) sessizce yok sayilir.
            if (lineDto.getPartyId() != null && lineDto.getAccountCode() != null) {
                if (lineDto.getAccountCode().startsWith("120")) {
                    line.setPartyType(PartyType.CUSTOMER);
                    line.setPartyId(lineDto.getPartyId());
                } else if (lineDto.getAccountCode().startsWith("320")) {
                    line.setPartyType(PartyType.SUPPLIER);
                    line.setPartyId(lineDto.getPartyId());
                }
            }
            entry.addLine(line);
        }
    }

    /**
     * bkz. GÖREV bölüm 5.C (madde 48) - "Ters Kayıt (Storno)": kesinleşmiş bir fişin
     * DEĞİŞTİRİLMESİ yerine, tüm satırlarının Borç/Alacak'ı TERS ÇEVRİLEREK yeni bir fiş
     * oluşturulur - orijinal fiş SİLİNMEZ/DEĞİŞTİRİLMEZ (audit-log ilkesi). `OTOMATIK`
     * (faturadan üretilmiş) fişler bu uç noktadan KESİNLİKLE storno edilemez - onların
     * doğru düzeltme yolu ilgili Fatura'nın KENDİ İptal akışıdır (bkz.
     * SalesInvoiceService/PurchaseInvoiceService.cancelApproved, madde 46), çünkü yalnızca o
     * akış stok/cari bakiye gibi YAN etkileri de doğru şekilde geri alır - salt Yevmiye
     * satırlarını ters çevirmek muhasebe kaydını fatura'nın gerçek durumuyla TUTARSIZ
     * bırakırdı.
     */
    @PostMapping("/{id}/reverse")
    @Transactional
    public JournalEntryDto reverse(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        JournalEntry original = journalEntryRepository
                .findById(id)
                .filter(e -> companyId.equals(e.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Yevmiye fisi bulunamadı: id=" + id));
        if (original.getEntryType() == JournalEntryType.OTOMATIK) {
            throw new BusinessRuleViolationException(
                    "Bu yevmiye fişi resmi bir faturadan otomatik üretilmiştir; üzerinde manuel değişiklik yapılamaz. "
                            + "Hata durumunda Fatura İptal/Storno süreci işletilmelidir.");
        }
        // bkz. PHASE 1 (Muhasebe Altyapısı) - Ters Kayıt (Storno) yalnızca KESİNLEŞMİŞ
        // (POSTED) fişler için anlamlıdır; bir Taslak (DRAFT) zaten doğrudan silinebilir/
        // düzenlenebilir, storno'ya gerek yoktur.
        if (original.getStatus() != JournalStatus.POSTED) {
            throw new BusinessRuleViolationException(
                    "Ters Kayıt (Storno) yalnızca kesinleşmiş (POSTED) fişler için yapılabilir; bir Taslak (DRAFT) fiş "
                            + "doğrudan silinebilir: id=" + id);
        }
        if (journalEntryRepository.existsByCompanyIdAndReversalOfEntryId(companyId, id)) {
            throw new BusinessRuleViolationException("Bu fişin ters kaydı (storno) zaten daha önce oluşturulmuş.");
        }
        assertNotLocked(companyId, LocalDate.now());

        JournalEntry reversal = new JournalEntry();
        reversal.setCompanyId(companyId);
        reversal.setStatus(JournalStatus.POSTED);
        reversal.setEntryNumber(resilientJournalNumberService.next(companyId)); // bkz. test.md KAT-MUHASEBE-16
        reversal.setEntryDate(java.time.LocalDate.now());
        reversal.setEntryType(original.getEntryType());
        // bkz. PROGRESS madde 114 bölüm 5 - storno satırları Borç/Alacak yer değiştirdiğinden
        // Fiş Tipi de ters yönde olabilir (TAHSIL storno -> nakit ÇIKIŞ); satırlara bakıp
        // yeniden belirlenir (100* yoksa MAHSUP - manuel/banka fişlerinin storno'su için doğru).
        reversal.setVoucherType(toVoucherType(original.getEntryType()));
        reversal.setDescription("Ters Kayıt (Storno) - " + original.getEntryNumber()
                + (original.getDescription() != null ? ": " + original.getDescription() : ""));
        reversal.setCreatedBy(CurrentUser.get().userId());
        reversal.setCreatedAt(LocalDateTime.now());
        reversal.setReversalOfEntryId(original.getId());
        for (JournalEntryLine originalLine : original.getLines()) {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(originalLine.getAccountCode());
            line.setDescription(originalLine.getDescription());
            // bkz. yorum - TERS kayit: Borc<->Alacak yer degistirir.
            line.setDebit(originalLine.getCredit());
            line.setCredit(originalLine.getDebit());
            line.setDocumentType(originalLine.getDocumentType());
            line.setDocumentDate(originalLine.getDocumentDate());
            line.setDocumentNumber(originalLine.getDocumentNumber());
            line.setPartyType(originalLine.getPartyType());
            line.setPartyId(originalLine.getPartyId());
            reversal.addLine(line);
        }
        JournalEntry savedReversal = journalEntryRepository.save(reversal);
        // bkz. GÖREV bölüm 10 - orijinal fişin cari etkisini de TERSİNE çevirir (satırlar
        // BORÇ/ALACAK yer değiştirmiş halde kopyalandığından, aynı metod NET etkiyi doğru
        // hesaplar - iki cari_movements satırı birbirini sıfırlar).
        cariMovementService.recordForJournalEntry(savedReversal);
        return toDto(savedReversal, companyId);
    }

    private JournalEntryDto toDto(JournalEntry entry, Long companyId) {
        JournalEntryDto dto = new JournalEntryDto();
        dto.setId(entry.getId());
        dto.setEntryNumber(entry.getEntryNumber());
        dto.setEntryDate(entry.getEntryDate());
        dto.setEntryType(entry.getEntryType() == null ? null : entry.getEntryType().name());
        dto.setVoucherType(entry.getVoucherType() == null ? null : entry.getVoucherType().name());
        dto.setStatus(entry.getStatus() == null ? null : entry.getStatus().name());
        dto.setDescription(entry.getDescription());
        dto.setLines(entry.getLines().stream().map(line -> toLineDto(line, companyId)).toList());

        dto.setLineAccountCodes(entry.getLines().stream().map(JournalEntryLine::getAccountCode).toList());
        BigDecimal total = entry.getLines().stream().map(l -> nz(l.getDebit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        dto.setTotalAmount(total);

        dto.setSourceEvent(entry.getSourceEvent() == null ? null : entry.getSourceEvent().name());
        dto.setSourceDocumentId(entry.getSourceDocumentId());
        dto.setSourceDocumentNumber(resolveSourceDocumentNumber(entry, companyId));

        User creator = entry.getCreatedBy() == null ? null : userRepository.findById(entry.getCreatedBy()).orElse(null);
        dto.setCreatedByName(creator == null ? null : (creator.getFullName() != null ? creator.getFullName() : creator.getUsername()));
        dto.setCreatedAt(entry.getCreatedAt());

        dto.setReversalOfEntryId(entry.getReversalOfEntryId());
        if (entry.getReversalOfEntryId() != null) {
            journalEntryRepository
                    .findById(entry.getReversalOfEntryId())
                    .ifPresent(orig -> dto.setReversalOfEntryNumber(orig.getEntryNumber()));
        }
        dto.setIsReversed(journalEntryRepository.existsByCompanyIdAndReversalOfEntryId(companyId, entry.getId()));
        journalEntryRepository
                .findFirstByCompanyIdAndReversalOfEntryId(companyId, entry.getId())
                .ifPresent(reversal -> {
                    dto.setReversalEntryNumber(reversal.getEntryNumber());
                    dto.setReversalEntryId(reversal.getId());
                });
        return dto;
    }

    /** bkz. GÖREV bölüm 1 (madde 48) - "BELGE NO / KAYNAK" cross-navigation: fatura onayında
     * (bkz. JournalPostingService, madde 46) `sourceEvent`/`sourceDocumentId` zaten
     * doldurulmuştu ama hiç OKUNMUYORDU (yalnızca yazılıyordu) - burada ilk kez gerçek fatura
     * numarasına çözülüp frontend'e sunulur. */
    private String resolveSourceDocumentNumber(JournalEntry entry, Long companyId) {
        if (entry.getSourceEvent() == null || entry.getSourceDocumentId() == null) {
            return null;
        }
        PostingEventType eventType = entry.getSourceEvent();
        if (eventType == PostingEventType.SALES_INVOICE_APPROVED || eventType == PostingEventType.SALES_INVOICE_CANCELLED) {
            return invoiceRepository
                    .findById(entry.getSourceDocumentId())
                    .filter(inv -> companyId.equals(inv.getCompanyId()))
                    .map(Invoice::getInvoiceNumber)
                    .orElse(null);
        }
        if (eventType == PostingEventType.PURCHASE_INVOICE_APPROVED || eventType == PostingEventType.PURCHASE_INVOICE_CANCELLED) {
            return purchaseInvoiceRepository
                    .findById(entry.getSourceDocumentId())
                    .filter(inv -> companyId.equals(inv.getCompanyId()))
                    .map(PurchaseInvoice::getInvoiceNumber)
                    .orElse(null);
        }
        return null;
    }

    private JournalEntryLineDto toLineDto(JournalEntryLine line, Long companyId) {
        JournalEntryLineDto dto = new JournalEntryLineDto();
        dto.setAccountCode(line.getAccountCode());
        dto.setDescription(line.getDescription());
        dto.setDebit(line.getDebit());
        dto.setCredit(line.getCredit());
        dto.setDocumentType(line.getDocumentType() == null ? null : line.getDocumentType().name());
        dto.setDocumentDate(line.getDocumentDate());
        dto.setDocumentNumber(line.getDocumentNumber());
        dto.setPartyType(line.getPartyType() == null ? null : line.getPartyType().name());
        dto.setPartyId(line.getPartyId());
        dto.setOriginalCurrency(line.getOriginalCurrency());
        dto.setOriginalAmount(line.getOriginalAmount());
        dto.setExchangeRate(line.getExchangeRate());
        ChartOfAccount account =
                chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, line.getAccountCode()).orElse(null);
        dto.setAccountName(account == null ? null : account.getAccountName());
        return dto;
    }

    /** bkz. PROGRESS madde 114 bölüm 5 - manuel {@link JournalEntryType} -> VUK {@link
     * JournalVoucherType}. OTOMATIK bu uç noktaya asla ulaşmaz (create() guard'ı). */
    private static JournalVoucherType toVoucherType(JournalEntryType entryType) {
        return switch (entryType) {
            case ACILIS -> JournalVoucherType.ACILIS;
            case TAHSIL -> JournalVoucherType.TAHSIL;
            case TEDIYE -> JournalVoucherType.TEDIYE;
            case KAPANIS -> JournalVoucherType.KAPANIS;
            case MAHSUP, OTOMATIK -> JournalVoucherType.MAHSUP;
        };
    }

    /** bkz. PROGRESS madde 114 bölüm 5.B (VUK 359 Control) - TEDIYE (nakit çıkış) fişinde
     * 100* (Kasa) hesabının ALACAK toplamı, o Kasa kartının mevcut bakiyesini AŞAMAZ. Kasa
     * kartı (cash_bank_accounts) satırın hesap koduyla eşleşmiyorsa kontrol atlanır. */
    private void assertKasaSufficientForTediye(Long companyId, JournalVoucherType voucherType, List<JournalEntryLineDto> lines) {
        if (voucherType != JournalVoucherType.TEDIYE) {
            return;
        }
        Map<String, BigDecimal> creditByCode = new java.util.HashMap<>();
        for (JournalEntryLineDto line : lines) {
            String code = line.getAccountCode();
            if (code != null && code.startsWith("100") && nz(line.getCredit()).signum() > 0) {
                creditByCode.merge(code, nz(line.getCredit()), BigDecimal::add);
            }
        }
        for (Map.Entry<String, BigDecimal> e : creditByCode.entrySet()) {
            CashBankAccount account = cashBankAccountRepository
                    .findFirstByCompanyIdAndAccountCodeAndIsDeletedFalse(companyId, e.getKey())
                    .orElse(null);
            if (account == null) {
                continue;
            }
            if (nz(account.getCurrentBalance()).subtract(e.getValue()).signum() < 0) {
                throw new BusinessRuleViolationException(
                        "Yetersiz Kasa Bakiyesi (VUK 359): '" + account.getAccountName() + "' kasasının bakiyesi ("
                                + nz(account.getCurrentBalance()) + ") çıkış tutarından (" + e.getValue() + ") küçük. Tediye Fişi kaydedilemez.");
            }
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
