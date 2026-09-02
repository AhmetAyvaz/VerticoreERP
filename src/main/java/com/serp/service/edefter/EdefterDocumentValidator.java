package com.serp.service.edefter;

import com.serp.domain.accounting.JournalDocumentType;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.edefter.EdefterEnums.PrecheckGroup;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.JournalEntryRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - spec §12. Belge validasyonları. Belge tipleri HARD-CODE
 * EDİLMEZ - mevcut {@link JournalDocumentType} parametrik enum'u kullanılır. GİB'in gerçek
 * belge-tipi eşlemesi farklıysa versiyonlu mapping ({@code edefter_rule_versions}) uygulanır
 * (FAZ 6 XML mapper); burası yalnızca "referans gerektiren belge tipinde numara/tarih var mı"
 * kontrolünü yapar.
 */
@Component
public class EdefterDocumentValidator {

    private final JournalEntryRepository journalEntryRepository;

    public EdefterDocumentValidator(JournalEntryRepository journalEntryRepository) {
        this.journalEntryRepository = journalEntryRepository;
    }

    public List<EdefterPrecheckFinding> validate(EdefterPeriod period) {
        List<JournalEntry> entries = journalEntryRepository.findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(
                period.getCompanyId(), period.getStartDate(), period.getEndDate());
        List<EdefterPrecheckFinding> f = new java.util.ArrayList<>();
        var G = PrecheckGroup.DOCUMENT;

        for (JournalEntry e : entries) {
            if (e.getStatus() != JournalStatus.POSTED || Boolean.TRUE.equals(e.getIsDeleted())) {
                continue;
            }
            for (JournalEntryLine l : e.getLines()) {
                JournalDocumentType dt = l.getDocumentType();
                if (dt == null || dt == JournalDocumentType.DIGER) {
                    continue; // referans zorunlu değil
                }
                boolean noNumber = l.getDocumentNumber() == null || l.getDocumentNumber().isBlank();
                boolean noDate = l.getDocumentDate() == null;
                if (noNumber || noDate) {
                    f.add(EdefterPrecheckFinding.warning(G, "DOC-001", "JournalEntryLine", l.getId(),
                            "Belge tipi '" + dt + "' seçili ama "
                                    + (noNumber && noDate ? "belge no ve tarihi" : noNumber ? "belge no" : "belge tarihi")
                                    + " eksik (fiş " + e.getEntryNumber() + ", hesap " + l.getAccountCode() + "). "
                                    + "e-Defter belge referansı için önerilir."));
                }
            }
        }
        return f;
    }
}
