package com.serp.service;

import com.serp.domain.storefront.StorefrontAccount;
import com.serp.repository.StorefrontAccountRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §4 (ekran 6) - Faz S / S3f. Kurum çalışanının vitrin hesaplarını yönetmesi: listeleme, rıza geçmişi, devre dışı
 * bırakma/etkinleştirme, iki adımlı doğrulama sıfırlama. Parola özeti ve sırlar hiçbir yanıtta yer almaz; her sorgu company_id ile süzülür.
 */
@Service
public class StorefrontAccountAdminService {

    public record AccountDto(Long id, Long storefrontId, String accountType, String email, String fullName, String phone, String dealerRole, String status,
            boolean emailVerified, boolean phoneVerified, boolean totpEnabled, Long customerId, LocalDateTime lastLoginAt, LocalDateTime createdAt) {}

    private final StorefrontAccountRepository accounts;
    private final StorefrontAccountService accountService;
    private final StorefrontConsentService consents;
    private final JdbcTemplate jdbc;

    public StorefrontAccountAdminService(StorefrontAccountRepository accounts, StorefrontAccountService accountService,
            StorefrontConsentService consents, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.accountService = accountService;
        this.consents = consents;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<AccountDto> list(Long companyId, Long storefrontId, String accountType) {
        return accounts.findByCompanyIdAndStorefrontIdOrderByIdDesc(companyId, storefrontId).stream()
                .filter(a -> accountType == null || accountType.isBlank() || accountType.equals(a.getAccountType()))
                .map(StorefrontAccountAdminService::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<StorefrontConsentService.ConsentState> consentHistory(Long companyId, Long accountId) {
        return consents.history(load(companyId, accountId).getId());
    }

    /** Hesabı devre dışı bırakır (oturumları kapanır) ya da yeniden etkinleştirir. Anonimleştirilmiş ve davet bekleyen hesap değiştirilemez. */
    @Transactional
    public AccountDto setEnabled(Long companyId, Long accountId, boolean enabled) {
        StorefrontAccount a = load(companyId, accountId);
        if (!List.of("ACTIVE", "DISABLED").contains(a.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca etkin ya da devre dışı hesabın durumu değiştirilebilir.");
        }
        a.setStatus(enabled ? "ACTIVE" : "DISABLED");
        a.setUpdatedAt(LocalDateTime.now());
        accounts.saveAndFlush(a);
        if (!enabled) {
            jdbc.update("DELETE FROM storefront_sessions WHERE account_id = ?", a.getId());
        }
        return toDto(a);
    }

    @Transactional
    public AccountDto resetTotp(Long companyId, Long accountId) {
        accountService.resetTotp(companyId, accountId);
        return toDto(load(companyId, accountId));
    }

    private StorefrontAccount load(Long companyId, Long accountId) {
        return accounts.findByIdAndCompanyId(accountId, companyId).orElseThrow(() -> new BusinessRuleViolationException("Hesap bulunamadı."));
    }

    private static AccountDto toDto(StorefrontAccount a) {
        return new AccountDto(a.getId(), a.getStorefrontId(), a.getAccountType(), a.getEmail(), a.getFullName(), a.getPhone(), a.getDealerRole(), a.getStatus(),
                a.getEmailVerifiedAt() != null, a.getPhoneVerifiedAt() != null, Boolean.TRUE.equals(a.getTotpEnabled()), a.getCustomerId(), a.getLastLoginAt(), a.getCreatedAt());
    }
}
