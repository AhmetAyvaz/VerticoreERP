package com.serp.repository;

import com.serp.domain.audit.AuditLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    List<AuditLog> findByCompanyIdOrderByCreatedAtDesc(Long companyId);

    // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
    // REFACTORING" bölüm 9.D - AuditLogController#list; bu projenin diğer TÜM liste
    // ekranlarındaki "tam veri çek, DataTable'da filtrele/sırala/sayfala" deseniyle TUTARLI,
    // ama sınırsız büyüyebilen bir tablo için makul bir üst sınır (500 satır) eklendi.
    List<AuditLog> findTop500ByCompanyIdOrderByCreatedAtDesc(Long companyId);

    /** Platform denetim ekranı: şirketler arası, modül bazlı en son kayıtlar. */
    List<AuditLog> findTop300ByModuleOrderByCreatedAtDesc(String module);

    /** bkz. PROGRESS madde 162 FAZ 5 - tek bir belgeye ("Bağlı Belgeler" çekmecesindeki "İşlem
     * Tarihçesi" sekmesi) ait audit log'ları; V170'teki `(related_entity, related_id, created_at)`
     * indeksini kullanır. */
    List<AuditLog> findTop200ByCompanyIdAndRelatedEntityAndRelatedIdOrderByCreatedAtDesc(
            Long companyId, String relatedEntity, Long relatedId);
}
