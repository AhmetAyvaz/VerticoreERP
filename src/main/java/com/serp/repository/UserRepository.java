package com.serp.repository;

import com.serp.domain.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    /** bkz. PROGRESS.md madde 69 (Rapor 3 - Kasiyer dropdown/ad çözümlemesi). */
    List<User> findByCompanyId(Long companyId);

    /** bkz. PROGRESS madde 136 - otomatik gün sonu cron'u için şirketin sistem kullanıcısı. */
    Optional<User> findFirstByCompanyIdAndRoleOrderByIdAsc(Long companyId, com.serp.domain.user.UserRole role);

    // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
    // REFACTORING" bölüm 9.A - davet kabul/şifre sıfırlama token çözümlemesi.
    Optional<User> findByInviteToken(String inviteToken);

    Optional<User> findByResetToken(String resetToken);
}
