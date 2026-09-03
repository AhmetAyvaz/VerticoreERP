package com.serp.repository;

import com.serp.domain.report.ExchangeRate;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExchangeRateRepository extends JpaRepository<ExchangeRate, Long> {

    /** bkz. PROGRESS.md madde 69 - "Tatil Günü İstisnası": tam o tarihte kur yoksa (hafta
     * sonu/resmi tatil) en yakın ÖNCEKİ iş gününün kuru kullanılır - bu yüzden "<=" ve
     * rateDate DESC ile ilk satır alınır (bkz. ExchangeRateService.getSellingRate). */
    List<ExchangeRate> findFirst1ByCurrencyCodeAndRateDateLessThanEqualOrderByRateDateDesc(
            String currencyCode, LocalDate date);

    default Optional<ExchangeRate> findLatestOnOrBefore(String currencyCode, LocalDate date) {
        List<ExchangeRate> rows = findFirst1ByCurrencyCodeAndRateDateLessThanEqualOrderByRateDateDesc(
                currencyCode, date);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** bkz. PROGRESS madde 135 ([TC-DOVIZ-002/003/008]) - kur giriş ekranı için son N gün. */
    List<ExchangeRate> findByRateDateGreaterThanEqualOrderByRateDateDescCurrencyCodeAsc(LocalDate from);

    Optional<ExchangeRate> findByCurrencyCodeAndRateDate(String currencyCode, LocalDate rateDate);
}
