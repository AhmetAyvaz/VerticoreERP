package com.serp.service;

import com.serp.domain.company.Company;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.domain.user.UserStatus;
import com.serp.repository.CompanyRepository;
import com.serp.repository.UserRepository;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * İlk kurulum: ortam değişkenleri {@code SERP_SUPERADMIN_USERNAME} / {@code SERP_SUPERADMIN_PASSWORD} verilmişse ve bu kullanıcı yoksa,
 * hiçbir şirkete üyeliği olmayan (yalnızca platform paneline giren) bir platform yöneticisi oluşturulur. Parola kaynak koda/migration'a
 * yazılmaz; kullanıcı bir kez oluştuktan sonra değişkenler tekrar verilmese de hesap kalır (mevcut hesabın parolası normalde ASLA ezilmez).
 *
 * <p>KURTARMA: {@code SERP_SUPERADMIN_RESET=true} verilirse (yalnız o çalıştırma için; deploy iş akışındaki "reset_superadmin" seçeneği) mevcut hesabın parolası değişkendeki değere çekilir,
 * hesap platform yöneticisi/etkin yapılır ve kilidi açılır. {@code SERP_SUPERADMIN_RESET_TOTP=true} ek olarak iki adımlı doğrulamayı sıfırlar (kullanıcı ilk girişte yeniden kurar).
 * İkisi de varsayılan KAPALIdır; hesap yoksa zaten oluşturulur.
 */
@Component
public class PlatformBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformBootstrapRunner.class);

    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String password;
    private final boolean reset;
    private final boolean resetTotp;

    public PlatformBootstrapRunner(UserRepository userRepository, CompanyRepository companyRepository, PasswordEncoder passwordEncoder,
            @Value("${SERP_SUPERADMIN_USERNAME:}") String username, @Value("${SERP_SUPERADMIN_PASSWORD:}") String password,
            @Value("${SERP_SUPERADMIN_RESET:false}") boolean reset, @Value("${SERP_SUPERADMIN_RESET_TOTP:false}") boolean resetTotp) {
        this.reset = reset;
        this.resetTotp = resetTotp;
        this.userRepository = userRepository;
        this.companyRepository = companyRepository;
        this.passwordEncoder = passwordEncoder;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (username.isBlank() || password.isBlank()) {
            return;
        }
        var existing = userRepository.findByUsername(username);
        if (existing.isPresent()) {
            if (reset) {
                recover(existing.get());
            }
            return;
        }
        // users.company_id zorunlu olduğundan ilk şirket "ev şirketi" olarak yazılır; üyelik satırı YOKTUR, platform_only ile şirket görünmez.
        Company home = companyRepository.findAll().stream().min(java.util.Comparator.comparing(Company::getId)).orElse(null);
        if (home == null) {
            log.warn("Platform yöneticisi oluşturulamadı: sistemde şirket yok.");
            return;
        }
        User u = new User();
        u.setUsername(username);
        u.setFullName("Platform Yöneticisi");
        u.setCompanyId(home.getId());
        u.setRole(UserRole.ADMIN);
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setStatus(UserStatus.ACTIVE);
        u.setIsActive(true);
        u.setMustChangePassword(false);
        u.setIsPlatformAdmin(true);
        u.setPlatformOnly(true);
        u.setCreatedAt(LocalDateTime.now());
        u.setPasswordChangedAt(LocalDateTime.now());
        userRepository.save(u);
        log.info("Şirketsiz platform yöneticisi oluşturuldu: {}", username);
    }

    /** Kurtarma: parola ortam değişkenindeki değere çekilir, hesap platform yöneticisi + etkin yapılır, kilit açılır (isteğe bağlı: 2FA sıfırlama). */
    private void recover(User u) {
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setPasswordChangedAt(LocalDateTime.now());
        u.setMustChangePassword(false);
        u.setStatus(UserStatus.ACTIVE);
        u.setIsActive(true);
        u.setIsPlatformAdmin(true);
        u.setPlatformOnly(true);
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        if (resetTotp) {
            u.setTotpEnabled(false);
            u.setTotpSecret(null);
            u.setTotpBackupCodes(null);
        }
        userRepository.save(u);
        log.warn("Platform yöneticisi KURTARILDI (parola sıfırlandı{}): {}", resetTotp ? ", 2FA sıfırlandı" : "", username);
    }
}
