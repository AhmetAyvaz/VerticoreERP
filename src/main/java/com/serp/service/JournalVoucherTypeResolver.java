package com.serp.service;

import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalVoucherType;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 114 (System Refactoring) bölüm 5 - "Smart Routing (Fiş Tipi)".
 * Otomatik üretilen bir Yevmiye Fişi'nin satırlarına bakarak VUK 225 fiş tipini belirler:
 * <ul>
 *   <li>100* (KASA) hesabı BORÇ tarafında ise -> {@link JournalVoucherType#TAHSIL} (nakit giriş)</li>
 *   <li>100* (KASA) hesabı ALACAK tarafında ise -> {@link JournalVoucherType#TEDIYE} (nakit çıkış)</li>
 *   <li>100* hiç yoksa (banka, cari mahsup, çek/senet, bordro...) -> {@link JournalVoucherType#MAHSUP}</li>
 * </ul>
 * Açılış/Kapanış fişleri {@link FiscalYearClosingService} tarafından doğrudan atanır
 * (bu resolver'a uğramaz).
 */
@Service
public class JournalVoucherTypeResolver {

    /** {@link JournalEntryLine} veya benzeri (accountCode + debit/credit) satırlar için. */
    public JournalVoucherType resolve(List<JournalEntryLine> lines) {
        boolean cashDebit = false;
        boolean cashCredit = false;
        for (JournalEntryLine line : lines) {
            String code = line.getAccountCode();
            if (code == null || !code.startsWith("100")) {
                continue;
            }
            if (nz(line.getDebit()).signum() > 0) {
                cashDebit = true;
            }
            if (nz(line.getCredit()).signum() > 0) {
                cashCredit = true;
            }
        }
        if (cashDebit) {
            return JournalVoucherType.TAHSIL;
        }
        if (cashCredit) {
            return JournalVoucherType.TEDIYE;
        }
        return JournalVoucherType.MAHSUP;
    }

    /** {accountCode, isDebit, amount} üçlüleri için (satır entity'si henüz kurulmadan). */
    public JournalVoucherType resolveFromTriples(List<AccountLine> lines) {
        boolean cashDebit = false;
        boolean cashCredit = false;
        for (AccountLine line : lines) {
            if (line.accountCode() == null || !line.accountCode().startsWith("100")) {
                continue;
            }
            if (line.amount() != null && line.amount().signum() > 0) {
                if (line.debit()) {
                    cashDebit = true;
                } else {
                    cashCredit = true;
                }
            }
        }
        if (cashDebit) {
            return JournalVoucherType.TAHSIL;
        }
        if (cashCredit) {
            return JournalVoucherType.TEDIYE;
        }
        return JournalVoucherType.MAHSUP;
    }

    public record AccountLine(String accountCode, boolean debit, BigDecimal amount) {}

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
