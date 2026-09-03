package com.serp.repository;

import com.serp.domain.finance.CashBankAccount;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CashBankAccountRepository extends JpaRepository<CashBankAccount, Long> {
    java.util.List<CashBankAccount> findByCompanyIdAndIsDeletedFalseOrderByIdAsc(Long companyId);
    boolean existsByCompanyIdAndAccountCode(Long companyId, String accountCode);

    /**
     * bkz. PROGRESS madde 131 (test.md CODE-07) - kasa/banka bakiyesi ATOMİK native UPDATE ile
     * hareket ettirilir (Product rezervasyonundaki desen). {@code @Version} yalnızca hesap
     * KARTI (ayar) düzenlemelerini korur; bakiye mutasyonları komütatiftir ve eşzamanlı iki
     * tahsilat/ödeme birbirini beklemeden serileşir - "2 kasiyer" senaryosu 409 vermez.
     */
    @Modifying
    @Query("UPDATE CashBankAccount a SET a.currentBalance = a.currentBalance + :delta WHERE a.id = :id")
    int applyBalanceDelta(@Param("id") Long id, @Param("delta") BigDecimal delta);

    /** Koşullu: bakiye + delta &lt; 0 olacaksa güncellemez (0 döner). Nakit ödemede yetersizlik guard'ı. */
    @Modifying
    @Query("UPDATE CashBankAccount a SET a.currentBalance = a.currentBalance + :delta "
            + "WHERE a.id = :id AND a.currentBalance + :delta >= 0")
    int applyBalanceDeltaIfNonNegative(@Param("id") Long id, @Param("delta") BigDecimal delta);

    /** bkz. PROGRESS madde 114 bölüm 5.B (VUK 359) - manuel Tediye Fişi'nde 100* satırının
     * bağlı olduğu Kasa kartının bakiyesini kontrol etmek için. */
    Optional<CashBankAccount> findFirstByCompanyIdAndAccountCodeAndIsDeletedFalse(Long companyId, String accountCode);

    /** bkz. AUDIT_REPORT.md v5 bulgu 1.2 - bir Banka hesabı silinmeden önce ona bağlı
     * (`linked_bank_account_id`) bir POS kartı olup olmadığının kontrolü için. */
    boolean existsByLinkedBankAccountId(Long linkedBankAccountId);
}
