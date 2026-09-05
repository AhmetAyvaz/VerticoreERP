package com.serp.service;

import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.NumeratorRepository;
import org.springframework.stereotype.Service;

/**
 * bkz. test.md KAT-MUHASEBE-16 - Yevmiye fişi numarası üretiminin "kendini onaran" sarmalayıcısı.
 *
 * <p><b>Sorun:</b> {@code numerators} tablosundaki müteselsil sayaç, bir dış transaction'ın
 * rollback'i (sayacı arttıran satır geri alınır ama numarayı ALMIŞ fişin ait olduğu başka bir
 * commit'lenmiş transaction kalır) ya da nadir bir yarış sonucu {@code journal_entries}
 * tablosunun GERÇEK maksimum ekinin GERİSİNE düşebilir. Bu durumda {@link
 * com.serp.service.NumeratorService#generate} her seferinde ZATEN VAR OLAN bir numara üretir →
 * {@code ux_journal_entries_number} ihlali → o şirkette KALICI olarak yeni fiş açılamaz
 * (kesilen tüm faturalar/tahsilatlar/iadeler onayda 400/500 alır).
 *
 * <p><b>Çözüm:</b> Numara üretmeden ÖNCE, sayaç tabanını (floor) gerçek maksimuma çek
 * ({@link NumeratorRepository#bumpCounterFloor}, tek atomik ifade, yalnızca gerideyse ve
 * {@code yearly_reset=false} numaratörlerde). Böylece sonraki {@code incrementAndGet} daima
 * boş bir numara döndürür. Ek DB maliyeti: fiş başına 1 hafif {@code SELECT MAX} + koşullu 1
 * {@code UPDATE} (yalnızca drift varsa).
 *
 * <p>Floor-sync numara üretiminden ÖNCE, çağıranın transaction'ı içinde yapılır (bu noktada
 * henüz constraint ihlali olmamıştır, tx rollback-only değildir). Onarım gereken durum ZATEN
 * kalıcıydı, bu yüzden bir sonraki istekte de düzeltilir.
 */
@Service
public class ResilientJournalNumberService {

    private static final String FORMAT_KEY = "ACCT_JOURNAL_NUMBERING_FORMAT";
    private static final String PREFIX = "YEV";
    private static final String SEQUENCE_KEY = "ACCT_JOURNAL";

    private final DocumentNumberGenerator documentNumberGenerator;
    private final NumeratorRepository numeratorRepository;
    private final JournalEntryRepository journalEntryRepository;

    public ResilientJournalNumberService(
            DocumentNumberGenerator documentNumberGenerator,
            NumeratorRepository numeratorRepository,
            JournalEntryRepository journalEntryRepository) {
        this.documentNumberGenerator = documentNumberGenerator;
        this.numeratorRepository = numeratorRepository;
        this.journalEntryRepository = journalEntryRepository;
    }

    /** Yevmiye fişi için bir sonraki (garanti boş) numarayı üretir. */
    public String next(Long companyId) {
        numeratorRepository.findByCompanyIdAndObjectType(companyId, NumeratorObjectType.JOURNAL_ENTRY)
                .ifPresent(num -> {
                    if (Boolean.TRUE.equals(num.getYearlyReset())) {
                        return; // yıllık sıfırlanan numaratöre dokunma
                    }
                    long actualMax = journalEntryRepository.maxEntryNumberNumericSuffix(companyId);
                    long counter = num.getCurrentCounter() == null ? 0L : num.getCurrentCounter();
                    if (counter < actualMax) {
                        numeratorRepository.bumpCounterFloor(num.getId(), actualMax);
                    }
                });
        return documentNumberGenerator.generate(
                companyId, NumeratorObjectType.JOURNAL_ENTRY, FORMAT_KEY, PREFIX, SEQUENCE_KEY);
    }
}
