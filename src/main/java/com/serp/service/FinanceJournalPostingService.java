package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "SERP Finans, Kasa/Banka, POS ve Tahsilat/Odeme Modulu..." master prompt bolum 4
 * (Otomatik Yevmiye Fisi Kural Motoru). {@link com.serp.engine.PostingRuleEngine} (fatura/
 * iade icin kullanilan jenerik token/amount-basis motoru) BILINCLI olarak burada
 * KULLANILMADI: o motor yalnizca NET_TOTAL/VAT_TOTAL/GRAND_TOTAL amount-basis'i ve
 * {DEFAULT_CASH_ACCOUNT} gibi "sirket-capinda varsayilan" token'lari destekler - ama Finans
 * modulunde hesap kodlari HER ISLEMDE KULLANICININ SECTIGI SPESIFIK bir Kasa/Banka/POS
 * kartindan (ve o kartin KENDI komisyon/KDV kod alanlarindan) gelir, tutarlar da
 * (komisyon/komisyon KDV/net) her islemde FARKLI bir oranla ANLIK hesaplanir - bu ikisi
 * genel motorun sabit token/amount-basis modeline UYMAZ. Bunun yerine (ReturnController'in
 * odeme/iade akisinda oldugu gibi) JournalEntry+JournalEntryLine dogrudan, cagiran
 * controller'in hazirladigi {@link Line} listesinden insa edilir.
 *
 * <p>bkz. GOREV bolum 5 "Kur Farki & Kurus Yuvarlama" - {@link #post} SUM(Debit)==
 * SUM(Credit) esitligini KATI olarak zorlar; iki tarafin toplami arasinda (yalnizca kurus
 * duzeyinde beklenen) bir fark varsa 679.01 (Diger Olagandisi Gelir - fazlalik ALACAK
 * tarafta ise) veya 689.01 (Diger Olagandisi Gider - fazlalik BORC tarafta ise) hesabina
 * otomatik bir dengeleme satiri EKLENIR; fark 1 TL'yi (kurus yuvarlamasinin cok otesi bir
 * tutar, muhtemelen bir hesaplama HATASI) asarsa GUVENLIK icin fis REDDEDILIR (istisna
 * firlatilir, cagiran islem rollback olur - bkz. GOREV bolum 6 ACID garantisi).
 */
@Service
public class FinanceJournalPostingService {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AccountRoleService accountRoleService;

    /** bkz. sinif yorumu - kurus yuvarlama toleransi; bunun USTUNDEKI bir dengesizlik
     * gercek bir hesaplama hatasidir, sessizce "yuvarlama farki" olarak yutulmaz. */
    private static final BigDecimal ROUNDING_TOLERANCE = new BigDecimal("1.00");

    private final JournalEntryRepository journalEntryRepository;
    private final DocumentNumberingService documentNumberingService;
    private final DocumentSequenceService documentSequenceService;
    private final AccountingPeriodLockService accountingPeriodLockService;
    private final JournalVoucherTypeResolver journalVoucherTypeResolver;
    private final SystemParameterService systemParameterService;

    public FinanceJournalPostingService(
            JournalEntryRepository journalEntryRepository,
            DocumentNumberingService documentNumberingService,
            DocumentSequenceService documentSequenceService,
            AccountingPeriodLockService accountingPeriodLockService,
            JournalVoucherTypeResolver journalVoucherTypeResolver,
            SystemParameterService systemParameterService) {
        this.journalEntryRepository = journalEntryRepository;
        this.documentNumberingService = documentNumberingService;
        this.documentSequenceService = documentSequenceService;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.journalVoucherTypeResolver = journalVoucherTypeResolver;
        this.systemParameterService = systemParameterService;
    }

    /** Bir yevmiye fisi satirini temsil eder; {@code partyType}/{@code partyId} yalnizca
     * 120/320 ile baslayan hesap kodlarinda (Alicilar/Saticilar) anlamlidir. */
    public record Line(String accountCode, boolean debit, BigDecimal amount, PartyType partyType, Long partyId) {
        public static Line debit(String accountCode, BigDecimal amount) {
            return new Line(accountCode, true, amount, null, null);
        }

        public static Line credit(String accountCode, BigDecimal amount) {
            return new Line(accountCode, false, amount, null, null);
        }

        public static Line debitParty(String accountCode, BigDecimal amount, PartyType partyType, Long partyId) {
            return new Line(accountCode, true, amount, partyType, partyId);
        }

        public static Line creditParty(String accountCode, BigDecimal amount, PartyType partyType, Long partyId) {
            return new Line(accountCode, false, amount, partyType, partyId);
        }
    }

    @Transactional
    public JournalEntry post(
            Long companyId,
            LocalDate entryDate,
            PostingEventType sourceEvent,
            Long sourceDocumentId,
            String description,
            Long createdBy,
            List<Line> lines) {
        // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu 1.2 - eskiden Tahsilat/Ödeme akışı Mali
        // Yıl/ACCT_LOCK_DATE kontrolünü hiç yapmıyordu (bkz. JournalPostingService AYNI yorum).
        accountingPeriodLockService.assertNotLocked(companyId, entryDate);
        List<Line> balanced = withRoundingBalanceLine(companyId, lines);

        JournalEntry journalEntry = new JournalEntry();
        journalEntry.setCompanyId(companyId);
        journalEntry.setEntryNumber(nextEntryNumber(companyId));
        journalEntry.setEntryDate(entryDate);
        journalEntry.setEntryType(JournalEntryType.OTOMATIK);
        journalEntry.setSourceEvent(sourceEvent);
        journalEntry.setSourceDocumentId(sourceDocumentId);
        journalEntry.setDescription(description);
        journalEntry.setCreatedBy(createdBy);
        journalEntry.setCreatedAt(LocalDateTime.now());
        journalEntry.setStatus(JournalStatus.POSTED);

        for (Line line : balanced) {
            JournalEntryLine entryLine = new JournalEntryLine();
            entryLine.setAccountCode(line.accountCode());
            if (line.debit()) {
                entryLine.setDebit(line.amount());
            } else {
                entryLine.setCredit(line.amount());
            }
            entryLine.setPartyType(line.partyType());
            entryLine.setPartyId(line.partyId());
            journalEntry.addLine(entryLine);
        }

        // bkz. PROGRESS madde 114 bölüm 5 - VUK 225 Fiş Tipi (Smart Routing).
        journalEntry.setVoucherType(journalVoucherTypeResolver.resolve(journalEntry.getLines()));

        return journalEntryRepository.save(journalEntry);
    }

    private List<Line> withRoundingBalanceLine(Long companyId, List<Line> lines) {
        BigDecimal debitTotal = sum(lines, true);
        BigDecimal creditTotal = sum(lines, false);
        BigDecimal diff = debitTotal.subtract(creditTotal).setScale(2, RoundingMode.HALF_UP);
        if (diff.compareTo(BigDecimal.ZERO) == 0) {
            return lines;
        }
        if (diff.abs().compareTo(ROUNDING_TOLERANCE) > 0) {
            throw new IllegalStateException(
                    "Fis dengesiz (kurus yuvarlamasinin cok otesinde bir fark): borc=" + debitTotal + " alacak=" + creditTotal);
        }
        // bkz. test.md HC-03 - hesap kodlari V137 ile parametrik (FIN_ROUNDING_GAIN/LOSS_ACCOUNT).
        String gainAccount = diff.signum() > 0
                ? accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.ROUNDING_GAIN) : null;
        String lossAccount = diff.signum() < 0
                ? accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.ROUNDING_LOSS) : null;
        List<Line> withBalance = new ArrayList<>(lines);
        if (diff.compareTo(BigDecimal.ZERO) > 0) {
            // Borc fazla -> ALACAK tarafina bir "Diger Olagandisi Gelir" satiri eklenerek dengelenir.
            withBalance.add(Line.credit(gainAccount, diff.abs()));
        } else {
            // Alacak fazla -> borc tarafina "Diger Olagandisi Gider" eklenir.
            withBalance.add(Line.debit(lossAccount, diff.abs()));
        }
        return withBalance;
    }

    private BigDecimal sum(List<Line> lines, boolean debit) {
        return lines.stream()
                .filter(l -> l.debit() == debit)
                .map(Line::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String nextEntryNumber(Long companyId) {
        // bkz. PROGRESS madde 134 FAZ C - `ACCT_JOURNAL` sırası ile journal_entries'in gerçek
        // en yüksek numarası desenkron olabildiğinden (Finans modülü bu yolu nadiren kullanır;
        // parametrik JournalPostingService AYRI bir numaratör kullanır), üretilen numara zaten
        // varsa çakışmayı geçene kadar sırayı ilerlet (en çok birkaç adım).
        for (int attempt = 0; attempt < 10_000; attempt++) {
            long sequence = documentSequenceService.next(companyId, "ACCT_JOURNAL");
            String number = documentNumberingService.generate(companyId, "ACCT_JOURNAL_NUMBERING_FORMAT", "YEV", sequence);
            if (!journalEntryRepository.existsByCompanyIdAndEntryNumber(companyId, number)) {
                return number;
            }
        }
        throw new IllegalStateException("Yevmiye numarası üretilemedi (ACCT_JOURNAL sırası çakışması)");
    }
}
