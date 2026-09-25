package com.serp.service;

import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CheckDirection;
import com.serp.domain.finance.CheckStatus;
import com.serp.domain.finance.InstrumentType;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.JournalEntryLineRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-009]) - Alt Defter ↔ Mizan Mutabakatı.
 *
 * <p>Her yardımcı defter (cari, kasa/banka, çek/senet, stok) toplamının Genel Muhasebe'deki
 * (Mizan) karşılık hesabının net bakiyesiyle tutması gerekir. Bu servis bir tarih itibarıyla
 * farkları tespit eder; fark {@code TOLERANCE}'ı aşıyorsa {@code MISMATCH} olarak işaretlenir
 * (eksik/çift yevmiye, elle mizan düzeltmesi, senkronizasyon hatası göstergesi).
 */
@Service
public class SubLedgerReconciliationService {

    private final JournalEntryLineRepository journalEntryLineRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final CheckNoteRepository checkNoteRepository;
    private final ProductRepository productRepository;
    private final SystemParameterService systemParameterService;

    public SubLedgerReconciliationService(JournalEntryLineRepository journalEntryLineRepository,
            CustomerRepository customerRepository, SupplierRepository supplierRepository,
            CashBankAccountRepository cashBankAccountRepository, CheckNoteRepository checkNoteRepository,
            ProductRepository productRepository, SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
        this.journalEntryLineRepository = journalEntryLineRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.checkNoteRepository = checkNoteRepository;
        this.productRepository = productRepository;
    }

    public List<Row> audit(Long companyId, LocalDate asOf) {
        LocalDate date = asOf != null ? asOf : LocalDate.now();
        BigDecimal tol = systemParameterService.getBigDecimal(companyId, "ACCT_SUBLEDGER_TOLERANCE", new BigDecimal("1.00"));

        // Mizan: her hesabın net bakiyesi (borç − alacak)
        Map<String, BigDecimal> gl = new TreeMap<>();
        for (Object[] r : journalEntryLineRepository.netBalancesAsOf(companyId, date)) {
            gl.merge((String) r[0], toBig(r[1]), BigDecimal::add);
        }

        var openCheckStatuses = List.of(CheckStatus.PORTFOYDE, CheckStatus.TAHSILDE, CheckStatus.TEMINATA_VERILDI);
        var openChecks = checkNoteRepository.findByCompanyIdAndIsDeletedFalseAndStatusIn(companyId, openCheckStatuses);

        List<Row> rows = new ArrayList<>();

        BigDecimal customers = customerRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .map(c -> nz(c.getBalance())).reduce(BigDecimal.ZERO, BigDecimal::add);
        rows.add(row(tol, "Alıcılar (120)", "120", customers, glOriented(gl, "120", true)));

        BigDecimal suppliers = supplierRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .map(s -> nz(s.getBalance())).reduce(BigDecimal.ZERO, BigDecimal::add);
        rows.add(row(tol, "Satıcılar (320)", "320", suppliers, glOriented(gl, "320", false)));

        var accounts = cashBankAccountRepository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId);
        BigDecimal cash = accounts.stream().filter(a -> a.getAccountType() == AccountType.KASA)
                .map(a -> nz(a.getCurrentBalance())).reduce(BigDecimal.ZERO, BigDecimal::add);
        rows.add(row(tol, "Kasa (100)", "100", cash, glOriented(gl, "100", true)));

        BigDecimal bank = accounts.stream().filter(a -> a.getAccountType() == AccountType.BANKA)
                .map(a -> nz(a.getCurrentBalance())).reduce(BigDecimal.ZERO, BigDecimal::add);
        rows.add(row(tol, "Bankalar (102)", "102", bank, glOriented(gl, "102", true)));

        rows.add(row(tol, "Alınan Çekler (101)", "101",
                checkSum(openChecks, CheckDirection.ALINAN, InstrumentType.CEK), glOriented(gl, "101", true)));
        rows.add(row(tol, "Alacak Senetleri (121)", "121",
                checkSum(openChecks, CheckDirection.ALINAN, InstrumentType.SENET), glOriented(gl, "121", true)));
        rows.add(row(tol, "Verilen Çekler (103)", "103",
                checkSum(openChecks, CheckDirection.VERILEN, InstrumentType.CEK), glOriented(gl, "103", true)));
        rows.add(row(tol, "Borç Senetleri (321)", "321",
                checkSum(openChecks, CheckDirection.VERILEN, InstrumentType.SENET), glOriented(gl, "321", false)));

        BigDecimal stockValue = productRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .map(p -> nz(p.getCurrentStock()).multiply(nz(p.getMovingAvgCost())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        rows.add(row(tol, "Ticari Mallar (153)", "153", stockValue, glOriented(gl, "153", true)));

        return rows;
    }

    /** Bir prefix'in tüm alt hesaplarının net bakiyesi; pasif hesapta işareti çevir (alt defter
     * tutarı pozitif "borçluluk/alacaklılık" olarak tutulduğundan). */
    private static BigDecimal glOriented(Map<String, BigDecimal> gl, String prefix, boolean asset) {
        BigDecimal sum = BigDecimal.ZERO;
        for (var e : gl.entrySet()) {
            if (e.getKey() != null && e.getKey().startsWith(prefix)) {
                sum = sum.add(e.getValue());
            }
        }
        return asset ? sum : sum.negate();
    }

    private static BigDecimal checkSum(List<com.serp.domain.finance.CheckNote> checks, CheckDirection dir, InstrumentType type) {
        return checks.stream()
                .filter(c -> c.getDirection() == dir && c.getInstrumentType() == type)
                .map(c -> nz(c.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Row row(BigDecimal tol, String label, String account, BigDecimal subLedger, BigDecimal gl) {
        BigDecimal sub = subLedger.setScale(2, RoundingMode.HALF_UP);
        BigDecimal g = gl.setScale(2, RoundingMode.HALF_UP);
        BigDecimal diff = sub.subtract(g);
        String status = diff.abs().compareTo(tol) <= 0 ? "OK" : "MISMATCH";
        return new Row(label, account, sub, g, diff, status);
    }

    private static BigDecimal toBig(Object o) {
        if (o == null) {
            return BigDecimal.ZERO;
        }
        return o instanceof BigDecimal b ? b : new BigDecimal(o.toString());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public record Row(String ledger, String glAccountPrefix, BigDecimal subLedgerTotal,
            BigDecimal glBalance, BigDecimal difference, String status) {}
}
