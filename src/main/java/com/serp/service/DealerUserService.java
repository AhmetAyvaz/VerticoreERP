package com.serp.service;

import com.serp.domain.storefront.Storefront;
import com.serp.domain.storefront.StorefrontAccount;
import com.serp.repository.StorefrontAccountRepository;
import com.serp.repository.StorefrontRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S3b2. Bayi başına 1 yönetici (başvuruda açılan hesap) + yöneticinin davet ettiği ek
 * kullanıcılar (sipariş veren / yalnız görüntüleyen). Alt bayi ve alıcı iç onayı sonraki sürüm. Tüm işlemler oturumdaki bayi yöneticisi adına,
 * yöneticinin kendi vitrini ve cari kapsamıyla yapılır; başka bayinin kullanıcısına dokunulamaz.
 */
@Service
public class DealerUserService {

    public record UserDto(Long id, String email, String fullName, String phone, String dealerRole, String status, Boolean totpEnabled,
            LocalDateTime lastLoginAt, java.math.BigDecimal orderLimit) {}

    public record Invited(Long accountId, StorefrontAccountService.Issued invite) {}

    static final Set<String> EXTRA_ROLES = Set.of("ORDERER", "VIEWER");
    static final int MAX_USERS_PER_DEALER = 25;

    private final StorefrontAccountRepository accounts;
    private final StorefrontRepository storefronts;
    private final StorefrontAccountService accountService;
    private final JdbcTemplate jdbc;

    public DealerUserService(StorefrontAccountRepository accounts, StorefrontRepository storefronts, StorefrontAccountService accountService, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.storefronts = storefronts;
        this.accountService = accountService;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<UserDto> list(Long companyId, Long adminAccountId) {
        StorefrontAccount admin = requireAdmin(companyId, adminAccountId);
        return members(admin).stream().map(DealerUserService::toDto).toList();
    }

    @Transactional
    public Invited invite(Long companyId, Long adminAccountId, String email, String fullName, String phone, String role) {
        StorefrontAccount admin = requireAdmin(companyId, adminAccountId);
        if (!EXTRA_ROLES.contains(role)) {
            throw new BusinessRuleViolationException("Rol ORDERER (sipariş veren) veya VIEWER (yalnız görüntüleyen) olmalıdır.");
        }
        if (members(admin).stream().filter(m -> !"DELETED".equals(m.getStatus())).count() >= MAX_USERS_PER_DEALER) {
            throw new BusinessRuleViolationException("Bir bayide en fazla " + MAX_USERS_PER_DEALER + " kullanıcı olabilir.");
        }
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(admin.getStorefrontId(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı."));
        StorefrontAccount user = accountService.createAccount(sf, "B2B_USER", role, email, null, fullName, phone, "PENDING");
        user.setCustomerId(admin.getCustomerId());
        accounts.save(user);
        return new Invited(user.getId(), accountService.issueInvite(user.getId()));
    }

    /** Henüz daveti kabul etmemiş kullanıcıya yeni davet bağlantısı (eskisi geçersiz olur). */
    @Transactional
    public StorefrontAccountService.Issued resendInvite(Long companyId, Long adminAccountId, Long userId) {
        StorefrontAccount user = member(companyId, adminAccountId, userId);
        if (!"PENDING".equals(user.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca daveti kabul etmemiş kullanıcıya yeniden davet gönderilir.");
        }
        return accountService.issueInvite(user.getId());
    }

    @Transactional
    public UserDto changeRole(Long companyId, Long adminAccountId, Long userId, String role) {
        StorefrontAccount user = member(companyId, adminAccountId, userId);
        if (!EXTRA_ROLES.contains(role)) {
            throw new BusinessRuleViolationException("Rol ORDERER veya VIEWER olmalıdır.");
        }
        user.setDealerRole(role);
        user.setUpdatedAt(LocalDateTime.now());
        return toDto(accounts.save(user));
    }

    /** Sipariş veren kullanıcının sipariş başına limiti (boş = limitsiz); aşan sipariş yönetici onayına düşer. */
    @Transactional
    public UserDto setOrderLimit(Long companyId, Long adminAccountId, Long userId, java.math.BigDecimal limit) {
        StorefrontAccount user = member(companyId, adminAccountId, userId);
        if (!"ORDERER".equals(user.getDealerRole())) {
            throw new BusinessRuleViolationException("Limit yalnızca sipariş veren kullanıcıya tanımlanır.");
        }
        if (limit != null && limit.signum() <= 0) {
            throw new BusinessRuleViolationException("Limit 0'dan büyük olmalıdır (limitsiz için boş bırakın).");
        }
        user.setOrderLimit(limit == null ? null : limit.setScale(2, java.math.RoundingMode.HALF_UP));
        user.setUpdatedAt(LocalDateTime.now());
        return toDto(accounts.save(user));
    }

    /** Kullanıcıyı devre dışı bırakır (oturumları kapanır) ya da yeniden etkinleştirir. Yönetici kendini devre dışı bırakamaz. */
    @Transactional
    public UserDto setEnabled(Long companyId, Long adminAccountId, Long userId, boolean enabled) {
        StorefrontAccount user = member(companyId, adminAccountId, userId);
        if ("PENDING".equals(user.getStatus())) {
            throw new BusinessRuleViolationException("Daveti kabul etmemiş kullanıcı devre dışı bırakılamaz; daveti yenileyin.");
        }
        user.setStatus(enabled ? "ACTIVE" : "DISABLED");
        user.setUpdatedAt(LocalDateTime.now());
        if (!enabled) {
            jdbc.update("DELETE FROM storefront_sessions WHERE account_id = ?", user.getId());
        }
        return toDto(accounts.save(user));
    }

    // ───────────────────────────── iç ─────────────────────────────

    private StorefrontAccount requireAdmin(Long companyId, Long accountId) {
        StorefrontAccount a = accounts.findByIdAndCompanyId(accountId, companyId).filter(x -> "ACTIVE".equals(x.getStatus()))
                .orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı."));
        if (!"B2B_USER".equals(a.getAccountType()) || !"ADMIN".equals(a.getDealerRole()) || a.getCustomerId() == null) {
            throw new BusinessRuleViolationException("Bu işlem yalnızca bayi yöneticisi içindir.");
        }
        return a;
    }

    /** Yöneticinin kendi bayisindeki (aynı vitrin + cari) YÖNETİCİ OLMAYAN kullanıcı. */
    private StorefrontAccount member(Long companyId, Long adminAccountId, Long userId) {
        StorefrontAccount admin = requireAdmin(companyId, adminAccountId);
        StorefrontAccount user = members(admin).stream().filter(m -> m.getId().equals(userId)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Kullanıcı bulunamadı."));
        if ("ADMIN".equals(user.getDealerRole())) {
            throw new BusinessRuleViolationException("Bayi yöneticisi üzerinde bu işlem yapılamaz.");
        }
        return user;
    }

    private List<StorefrontAccount> members(StorefrontAccount admin) {
        return accounts.findByCompanyIdAndStorefrontIdOrderByIdDesc(admin.getCompanyId(), admin.getStorefrontId()).stream()
                .filter(a -> "B2B_USER".equals(a.getAccountType()) && admin.getCustomerId().equals(a.getCustomerId()) && !"DELETED".equals(a.getStatus()))
                .toList();
    }

    private static UserDto toDto(StorefrontAccount a) {
        return new UserDto(a.getId(), a.getEmail(), a.getFullName(), a.getPhone(), a.getDealerRole(), a.getStatus(), a.getTotpEnabled(), a.getLastLoginAt(), a.getOrderLimit());
    }
}
