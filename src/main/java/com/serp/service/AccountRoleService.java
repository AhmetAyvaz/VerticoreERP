package com.serp.service;

import com.serp.domain.accounting.AccountRole;
import com.serp.domain.accounting.AccountRoleAssignment;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.repository.AccountRoleAssignmentRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.web.dto.AccountRoleDto;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Muhasebe Hesap Tanımları (bkz. docs/muhasebe-hesap-tanimlari-tasarim.md) - yevmiye motorunun kodda sabit
 * yazılı hesapları artık şirketin tanımladığı "rol → hesap" atamalarından çözülür. Tanımsız rol için
 * varsayılan YOKTUR: {@link #require} belge onayını anlaşılır bir hata ile engeller.
 */
@Service
public class AccountRoleService {

    private final AccountRoleAssignmentRepository repository;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public AccountRoleService(AccountRoleAssignmentRepository repository, ChartOfAccountRepository chartOfAccountRepository) {
        this.repository = repository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    /** Rolün hesap kodunu döner; tanımsızsa ya da atanmış hesap hesap planında yoksa (silinmişse) belge onayını
     * engelleyen anlaşılır hata fırlatır - var olmayan bir hesaba sessizce yevmiye yazılmaz (KDV Hesap
     * Bağlantısı'ndaki {@code VatRateAccountRouter} ilkesiyle aynı). */
    public String require(Long companyId, AccountRole role) {
        String code = repository.findByCompanyIdAndRoleKey(companyId, role.name())
                .map(AccountRoleAssignment::getAccountCode)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Muhasebe Hesap Tanımları'nda '" + role.getTitle() + "' tanımlı değil - yevmiye kaydı "
                                + "oluşturulamadı. Muhasebe > Kurulum > Muhasebe Hesap Tanımları ekranından tanımlayın."));
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, code).filter(this::usable).isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Muhasebe Hesap Tanımları'nda '" + role.getTitle() + "' için atanmış '" + code + "' hesabı hesap "
                            + "planında bulunamadı - yevmiye kaydı oluşturulamadı. Muhasebe > Kurulum > Muhasebe Hesap "
                            + "Tanımları ekranından geçerli bir hesap seçin.");
        }
        return code;
    }

    /** Rapor/okuma amaçlı: atanmış hesap kodu, atanmamışsa rolün bilinen varsayılanı (hesap planı kontrolü ve hata YOK). */
    public String codeOf(Long companyId, AccountRole role) {
        return repository.findByCompanyIdAndRoleKey(companyId, role.name())
                .map(AccountRoleAssignment::getAccountCode).orElse(role.getLegacyDefault());
    }

    private boolean usable(ChartOfAccount account) {
        return !Boolean.TRUE.equals(account.getIsDeleted());
    }

    public List<AccountRoleDto> list(Long companyId) {
        Map<String, String> assigned = repository.findByCompanyId(companyId).stream()
                .collect(Collectors.toMap(AccountRoleAssignment::getRoleKey, AccountRoleAssignment::getAccountCode, (a, b) -> a));
        Map<String, ChartOfAccount> chart = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(this::usable)
                .collect(Collectors.toMap(ChartOfAccount::getAccountCode, Function.identity(), (a, b) -> a));
        return Arrays.stream(AccountRole.values()).map(role -> {
            AccountRoleDto dto = new AccountRoleDto();
            dto.setRoleKey(role.name());
            dto.setGroup(role.getGroup());
            dto.setTitle(role.getTitle());
            dto.setDescription(role.getDescription());
            dto.setUsedIn(role.getUsedIn());
            String code = assigned.get(role.name());
            dto.setAccountCode(code);
            if (code != null) {
                ChartOfAccount account = chart.get(code);
                dto.setAccountName(account == null ? null : account.getAccountName());
                dto.setAccountMissingInChart(account == null);
            } else {
                dto.setAccountMissingInChart(false);
            }
            return dto;
        }).toList();
    }

    /** Rolü hesaba bağlar (hesap planında var olmalı). Yalnızca SONRAKİ fişleri etkiler; geçmiş yevmiyeler değişmez. */
    @Transactional
    public AccountRoleDto assign(Long companyId, String roleKey, String accountCode, Long userId) {
        AccountRole role = parse(roleKey);
        if (accountCode == null || accountCode.isBlank()) {
            throw new IllegalArgumentException("Hesap kodu zorunludur");
        }
        String code = accountCode.trim();
        chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, code)
                .filter(this::usable)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Hesap şirketin hesap planında bulunamadı: " + code));
        AccountRoleAssignment a = repository.findByCompanyIdAndRoleKey(companyId, role.name())
                .orElseGet(AccountRoleAssignment::new);
        a.setCompanyId(companyId);
        a.setRoleKey(role.name());
        a.setAccountCode(code);
        a.setUpdatedBy(userId);
        a.setUpdatedAt(LocalDateTime.now());
        repository.save(a);
        return list(companyId).stream().filter(d -> d.getRoleKey().equals(role.name())).findFirst().orElseThrow();
    }

    /** Atamayı kaldırır (rol tekrar TANIMSIZ olur, ilgili belge onayları engellenir). */
    @Transactional
    public void clear(Long companyId, String roleKey) {
        AccountRole role = parse(roleKey);
        repository.findByCompanyIdAndRoleKey(companyId, role.name()).ifPresent(repository::delete);
    }

    private static AccountRole parse(String roleKey) {
        try {
            return AccountRole.valueOf(roleKey);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("Bilinmeyen hesap rolü: " + roleKey);
        }
    }
}
