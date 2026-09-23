package com.serp.service;

import com.serp.domain.accounting.AccountRole;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * test.md STK-05 - konsinye malın maliyeti nazım (bilanço dışı) hesaplarda izlenir. Hesaplar Muhasebe Hesap
 * Tanımları'ndan gelir; rol tanımsızsa ilgili belge onayı {@link AccountRoleService#require} ile engellenir.
 * <ul>
 *   <li><b>OUT</b> (malımız müşteride): Konsinye Verilen Mallar BORÇ / ... Alacaklısı ALACAK.</li>
 *   <li><b>IN</b> (tedarikçinin malı bizde): Konsinye Emanet Mallar BORÇ / ... Alacaklısı ALACAK.</li>
 * </ul>
 * Fiş onayı kaydı açar; fiş iptali ve Konsinye Sat/Al faturası (kapatılan miktar oranında) ters kayıtla kapatır.
 * Cari (120/320) hesabına dokunulmadığından satırlara cari bilgisi yazılmaz.
 */
@Service
public class ConsignmentMemoService {

    private final AccountRoleService accountRoleService;
    private final FinanceJournalPostingService financeJournalPostingService;

    public ConsignmentMemoService(AccountRoleService accountRoleService,
            FinanceJournalPostingService financeJournalPostingService) {
        this.accountRoleService = accountRoleService;
        this.financeJournalPostingService = financeJournalPostingService;
    }

    /** Nazım kaydı atar; {@code open=true} borç nazım hesabı borçlandırır (açılış), {@code false} tersini (kapanış).
     * Tutar sıfırsa kayıt atılmaz ama roller yine doğrulanır (tanımsız rol onayı engeller). */
    public JournalEntry post(Long companyId, String direction, boolean open, BigDecimal amount, LocalDate date,
            PostingEventType event, Long sourceDocumentId, String description, Long userId) {
        boolean in = "IN".equalsIgnoreCase(direction);
        String goods = accountRoleService.require(companyId,
                in ? AccountRole.CONSIGNMENT_IN_GOODS : AccountRole.CONSIGNMENT_OUT_GOODS);
        String contra = accountRoleService.require(companyId,
                in ? AccountRole.CONSIGNMENT_IN_CONTRA : AccountRole.CONSIGNMENT_OUT_CONTRA);
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP);
        if (value.signum() <= 0) {
            return null;
        }
        List<Line> lines = open
                ? List.of(Line.debit(goods, value), Line.credit(contra, value))
                : List.of(Line.debit(contra, value), Line.credit(goods, value));
        return financeJournalPostingService.post(companyId, date, event, sourceDocumentId, description, userId, lines);
    }

    /** Bakiyeden {@code qty} kapatılırken düşülecek nazım değer: bakiyenin tamamı kapanıyorsa kalan değerin tamamı
     * (kuruş artığı kalmaz), aksi halde miktar oranı. Bakiyenin miktarı ve değeri burada güncellenmez. */
    public static BigDecimal closingValue(ConsignmentBalance balance, BigDecimal qty) {
        BigDecimal onHand = balance.getQtyOnHand() == null ? BigDecimal.ZERO : balance.getQtyOnHand();
        BigDecimal value = balance.getMemoValue() == null ? BigDecimal.ZERO : balance.getMemoValue();
        if (onHand.signum() <= 0 || value.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        if (qty.compareTo(onHand) >= 0) {
            return value;
        }
        return value.multiply(qty).divide(onHand, 2, RoundingMode.HALF_UP);
    }
}
