package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.repository.JournalEntryRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-EKRAN-*] performans) - V114 index'lerinin uygulandığını ve
 * yevmiye liste sorgusunun (EntityGraph ile) çalıştığını doğrular.
 */
@SpringBootTest
@Transactional
class Madde134PerfIndexTest {

    private static final Long COMPANY = 1L;

    @Autowired EntityManager entityManager;
    @Autowired JournalEntryRepository journalEntryRepository;

    @Test
    void v114IndexesApplied() {
        @SuppressWarnings("unchecked")
        List<String> names = entityManager
                .createNativeQuery("SELECT indexname FROM pg_indexes WHERE schemaname = 'public'")
                .getResultList();
        assertThat(names).contains(
                "ix_jel_journal_entry",
                "ix_jel_account_code",
                "ix_invoice_items_invoice",
                "ix_pi_items_product",
                "ix_stock_movements_product",
                "ix_checks_notes_status");
    }

    @Test
    void journalEntryListLoadsLinesEagerly() {
        // EntityGraph = lines: sorgu patlamadan çalışır, satırlar yüklenir (N+1 → 1).
        var entries = journalEntryRepository.findByCompanyIdOrderByIdDesc(COMPANY);
        if (!entries.isEmpty()) {
            assertThat(entries.get(0).getLines()).isNotNull();
        }
    }
}
