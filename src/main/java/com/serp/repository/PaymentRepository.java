package com.serp.repository;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.Payment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    java.util.List<com.serp.domain.finance.Payment> findByCompanyIdOrderByIdDesc(Long companyId);

    Optional<Payment> findByCompanyIdAndIdempotencyKey(Long companyId, String idempotencyKey);

    /** bkz. PROGRESS.md madde 69 (Rapor 2 - FIFO yaşlandırma). idx_payments_customer_lookup
     * indeksi (party_id, party_type, status, payment_date) bu şirket-genelinde TEK sorguyu
     * (N+1 DEĞİL - tüm müşterilerin ödemeleri tek seferde çekilir, servis katmanında partyId'ye
     * göre gruplanır) karşılar. Doğrudan bir faturaya eşlenmiş (matchedInvoiceId dolu) ödemeler
     * o faturadan direkt düşülür, boş (matchedInvoiceId=null) ödemeler o müşterinin en eski
     * açık faturasından başlayarak FIFO havuzu olarak dağıtılır (bkz. AgingAnalysisService). */
    List<Payment> findByCompanyIdAndPartyTypeAndStatusOrderByPartyIdAscPaymentDateAsc(
            Long companyId, PartyType partyType, String status);

    /** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 8 - Toplu Tahsilat
     * Girişi'nde bir faturanın kalan açık bakiyesini hesaplamak için (bkz.
     * BulkInvoiceActionsService). */
    List<Payment> findByCompanyIdAndMatchedInvoiceIdAndStatus(Long companyId, Long matchedInvoiceId, String status);

    /** bkz. AUDIT_REPORT.md v5 bulgu 1.2 - Kasa/Banka hesap silme guard'ı için. */
    boolean existsByCashBankAccountId(Long cashBankAccountId);

    /** bkz. test.md REG-10 - FinanceReportController günlük kasa raporu (findAll().filter YERİNE). */
    List<Payment> findByCompanyIdAndPaymentDate(Long companyId, java.time.LocalDate paymentDate);

    /** bkz. test.md REG-10 - FinanceReportController hesap ekstresi. */
    List<Payment> findByCompanyIdAndCashBankAccountIdOrderByPaymentDateAsc(Long companyId, Long cashBankAccountId);
}
