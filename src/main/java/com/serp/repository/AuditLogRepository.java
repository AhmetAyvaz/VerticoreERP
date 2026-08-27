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
}
