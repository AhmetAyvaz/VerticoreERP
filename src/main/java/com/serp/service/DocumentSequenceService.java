package com.serp.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PHASE 3 (Muhasebe Altyapısı) — bkz. GÖREV bölüm 25 (Journal Numbering) ve bölüm 60
 * (Concurrency) / bölüm 70 "[ ] Duplicate journal number cannot occur". Kod incelemesinde
 * bulunan GERÇEK bir hatanın düzeltmesi: {@code JournalEntryController}/
 * {@code JournalPostingService} fiş numarasını {@code journalEntryRepository.
 * countByCompanyId(companyId) + 1} ile üretiyordu - klasik bir yarış durumu (iki eşzamanlı
 * istek aynı count'u okuyup aynı numarayı üretebilirdi), ayrıca {@code entry_number}de hiçbir
 * unique constraint yoktu (bkz. V29 migration). Bu servis, {@code document_sequences}
 * tablosunda TEK bir atomik {@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING} deyimiyle
 * sayaç artırır - Postgres'in satır kilitleme garantisi sayesinde iki eşzamanlı çağrı ASLA
 * aynı değeri döndürmez (biri diğerini bekler, sıraya girer). Bilinçli olarak yalnızca
 * Yevmiye Fişi numaralandırması için kullanılır (bkz. PHASE 3 kapsam notu, PROGRESS.md) -
 * projedeki diğer modüllerin (Fatura/İrsaliye vb.) AYNI riski taşıyan {@code count()+1}
 * deseni bu fazın kapsamı DIŞINDA bırakıldı, ayrı bir görev olarak belgelendi.
 *
 * <p><b>Gerçek hata bulunup düzeltildi (20 eşzamanlı istekle canlı yük testinde):</b> bu
 * metod ilk sürümde {@code Propagation.REQUIRES_NEW} kullanıyordu ("çağıran işlem rollback
 * olsa bile numara geri verilmesin" niyetiyle) - ama bu, HER çağrının çağıran (`create()`)
 * işleminin ZATEN tuttuğu bağlantıya EK OLARAK HikariCP havuzundan İKİNCİ bir bağlantı
 * istemesine yol açtı; 10 bağlantılık varsayılan havuz 20 eşzamanlı istek altında ANINDA
 * tükendi ve 18 istek "Connection is not available" ile 500 döndü (yalnızca 2'si başarılı
 * oldu). Düzeltme: varsayılan `REQUIRED` yayılımına geçildi (çağıranla AYNI bağlantı/işlemi
 * paylaşır, istek başına yalnızca 1 bağlantı) - Postgres'in satır kilidi hâlâ sıralamayı
 * garanti eder (eşzamanlı çağrılar bağlantı yerine SATIR KİLİDİNDE sıraya girer, çok daha
 * ucuz bir darboğaz), sayaç artık çağıranla AYNI transaction'da rollback olabilir ama bu
 * ZARARSIZDIR (fiş de rollback olduğundan gerçek bir kayıtla ÇAKIŞMA oluşmaz, yalnızca
 * numara bir SONRAKİ başarılı çağrıya yeniden kullandırılır - "boşluksuz", duplicate YOK).
 * Düzeltme sonrası AYNI 20-eşzamanlı-istek testi 20/20 başarı ve 20 BENZERSİZ numara ile
 * geçti (bkz. PROGRESS.md).
 */
@Service
public class DocumentSequenceService {

    private final EntityManager entityManager;

    public DocumentSequenceService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** bkz. sınıf yorumu - varsayılan (`REQUIRED`) yayılım: çağıranın (`create()`/`reverse()`/
     * `JournalPostingService.post()`, üçü de zaten `@Transactional`) AYNI bağlantısını/
     * transaction'ını paylaşır - istek başına YALNIZCA 1 HikariCP bağlantısı kullanılır. */
    @Transactional
    public long next(Long companyId, String sequenceKey) {
        Number result = (Number) entityManager
                .createNativeQuery(
                        "INSERT INTO document_sequences (company_id, sequence_key, current_value) "
                                + "VALUES (:companyId, :sequenceKey, 1) "
                                + "ON CONFLICT (company_id, sequence_key) "
                                + "DO UPDATE SET current_value = document_sequences.current_value + 1 "
                                + "RETURNING current_value")
                .setParameter("companyId", companyId)
                .setParameter("sequenceKey", sequenceKey)
                .getSingleResult();
        return result.longValue();
    }
}
