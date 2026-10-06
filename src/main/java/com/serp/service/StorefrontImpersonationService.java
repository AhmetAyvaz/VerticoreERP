package com.serp.service;

import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.storefront.Storefront;
import com.serp.domain.storefront.StorefrontAccount;
import com.serp.repository.StorefrontAccountRepository;
import com.serp.repository.StorefrontRepository;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 / §3 (kavram 18) - Faz S / S3e. Plasiyerin "bayi adına" portalda işlem yapması (telefonla sipariş, saha satışı).
 * Her oturum: gerekçeli, kısa ömürlü (4 saat, uzamaz), oturum kaydında ERP kullanıcısı işaretli ve denetim izine yazılı. Oturumdaki işlemler
 * {@code SessionPrincipal#impersonatedBy} ile "kim adına kim" olarak ilerler; hesap sahibine özel işlemler yapılamaz.
 *
 * <p>Yetki ERP tarafında {@code STOREFRONT.ACCOUNTS} sayfa iznidir. Plasiyer ↔ ERP kullanıcı bağı henüz olmadığından "yalnız kendi bayilerim"
 * süzgeci yoktur; izin verilen her kullanıcı şirketin bütün aktif bayileri adına girebilir (açık nokta, kullanıcı-plasiyer eşlemesiyle kapanacak).
 */
@Service
public class StorefrontImpersonationService {

    public record Started(StorefrontAccountService.Issued session, Long storefrontId, String domain, String publicUrl, String email) {}

    private final StorefrontAccountRepository accounts;
    private final StorefrontRepository storefronts;
    private final StorefrontAccountService accountService;
    private final AuditLogService audit;

    public StorefrontImpersonationService(StorefrontAccountRepository accounts, StorefrontRepository storefronts,
            StorefrontAccountService accountService, AuditLogService audit) {
        this.accounts = accounts;
        this.storefronts = storefronts;
        this.accountService = accountService;
        this.audit = audit;
    }

    @Transactional
    public Started start(Long companyId, Long erpUserId, Long dealerAccountId, String reason, String ip, String userAgent) {
        if (reason == null || reason.trim().length() < 5) {
            throw new BusinessRuleViolationException("Bayi adına giriş için gerekçe (en az 5 karakter) zorunludur.");
        }
        StorefrontAccount a = accounts.findByIdAndCompanyId(dealerAccountId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı."));
        if (!"B2B_USER".equals(a.getAccountType()) || !"ACTIVE".equals(a.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca etkin bir bayi hesabı adına giriş yapılabilir.");
        }
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(a.getStorefrontId(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı."));
        if (!Set.of("TEST", "LIVE").contains(sf.getStatus())) {
            throw new BusinessRuleViolationException("Vitrin şu anda erişime açık değil.");
        }
        var session = accountService.newSession(sf, a.getId(), erpUserId);
        audit.record(AuditSeverity.WARNING, companyId, "STOREFRONT_IMPERSONATION",
                "ERP kullanıcısı #" + erpUserId + " bayi hesabı #" + a.getId() + " (" + a.getEmail() + ", " + sf.getCode() + ") adına oturum açtı. Gerekçe: " + reason.trim(),
                "StorefrontAccount", a.getId(), erpUserId, ip, userAgent, "CREATE", "STOREFRONT", "STOREFRONT.ACCOUNTS", null, null);
        return new Started(session, sf.getId(), sf.getDomain(), sf.publicBaseUrl(), a.getEmail());
    }

    /** Oturumu bitirir (plasiyer çıkışı). */
    @Transactional
    public void stop(Long companyId, Long erpUserId, String rawToken) {
        accountService.authenticate(rawToken).filter(p -> companyId.equals(p.companyId()) && erpUserId.equals(p.impersonatedBy())).ifPresent(p -> {
            accountService.logout(rawToken);
            audit.record(AuditSeverity.INFO, companyId, "STOREFRONT_IMPERSONATION_END",
                    "ERP kullanıcısı #" + erpUserId + " bayi hesabı #" + p.accountId() + " adına oturumu kapattı.",
                    "StorefrontAccount", p.accountId(), erpUserId, null, null, "DELETE", "STOREFRONT", "STOREFRONT.ACCOUNTS", null, null);
        });
    }
}
