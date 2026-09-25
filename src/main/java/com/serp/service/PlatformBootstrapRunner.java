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
 * yazılmaz; kullanıcı bir kez oluştuktan sonra değişkenler tekrar verilmese de hesap kalır (mevcut hesabın parolası ASLA ezilmez).
 */
@Component
public class PlatformBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformBootstrapRunner.class);

    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String password;

    public PlatformBootstrapRunner(UserRepository userRepository, CompanyRepository companyRepository, PasswordEncoder passwordEncoder,
            @Value("${SERP_SUPERADMIN_USERNAME:}") String username, @Value("${SERP_SUPERADMIN_PASSWORD:}") String password) {
        this.userRepository = userRepository;
        this.companyRepository = companyRepository;
        this.passwordEncoder = passwordEncoder;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (username.isBlank() || password.isBlank() || userRepository.findByUsername(username).isPresent()) {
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
}
