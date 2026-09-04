package com.serp.service;

import com.serp.domain.company.Company;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CompanyRepository;
import com.serp.repository.UserRepository;
import com.serp.security.AuthenticatedPrincipal;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 136 MODÜL 1 - her gece 23:59'da faturalanmamış perakende fişleri şirket
 * bazında tek e-Arşiv gün sonu faturasına konsolide eder. `POS_AUTO_DAYEND_ENABLED` (varsayılan
 * true) ile kapatılabilir. ({@code PricingExpiryScheduledJob} ile AYNI {@code @Scheduled} deseni.)
 */
@Component
public class PosDayEndScheduledJob {

    private static final Logger log = LoggerFactory.getLogger(PosDayEndScheduledJob.class);

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final PosDayEndService posDayEndService;
    private final SystemParameterService systemParameterService;

    public PosDayEndScheduledJob(CompanyRepository companyRepository, UserRepository userRepository,
            PosDayEndService posDayEndService, SystemParameterService systemParameterService) {
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.posDayEndService = posDayEndService;
        this.systemParameterService = systemParameterService;
    }

    @Scheduled(cron = "0 59 23 * * *")
    public void autoDayEnd() {
        LocalDate today = LocalDate.now();
        for (Company company : companyRepository.findAll()) {
            Long companyId = company.getId();
            if (!systemParameterService.getBoolean(companyId, "POS_AUTO_DAYEND_ENABLED", true)) {
                continue;
            }
            User sysUser = userRepository.findFirstByCompanyIdAndRoleOrderByIdAsc(companyId, UserRole.ADMIN)
                    .orElseGet(() -> userRepository.findByCompanyId(companyId).stream().findFirst().orElse(null));
            if (sysUser == null) {
                log.warn("POS gün sonu: şirket {} için sistem kullanıcısı bulunamadı, atlanıyor.", companyId);
                continue;
            }
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    new AuthenticatedPrincipal(sysUser.getId(), companyId, sysUser.getUsername(), sysUser.getRole(), 0L),
                    "system", List.of()));
            try {
                var result = posDayEndService.run(companyId, null, null, today, sysUser.getId());
                log.info("POS otomatik gün sonu: şirket {} → {} fiş, fatura {}.",
                        companyId, result.receiptCount(), result.invoiceNumber());
            } catch (BusinessRuleViolationException e) {
                // faturalanmamış fiş yoksa normal — sessiz geç
                log.debug("POS otomatik gün sonu: şirket {} → {}", companyId, e.getMessage());
            } catch (RuntimeException e) {
                log.error("POS otomatik gün sonu hatası (şirket {})", companyId, e);
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }
}
