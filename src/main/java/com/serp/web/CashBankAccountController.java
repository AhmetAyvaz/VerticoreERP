package com.serp.web;

import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.repository.CashBankAccountRepository;
import com.serp.security.CurrentUser;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.CashBankAccountDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS4.1 (Kasa/Banka Kart Tanimlama), SS0.1/SS1/SS4/SS13. */
@RestController
@RequestMapping("/api/finance/accounts")
public class CashBankAccountController {

    private static final String SCREEN_KEY = "finance.accounts.form";

    private final CashBankAccountRepository cashBankAccountRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;

    public CashBankAccountController(
            CashBankAccountRepository cashBankAccountRepository, FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    @GetMapping
    public List<CashBankAccountDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return cashBankAccountRepository.findAll().stream()
                .filter(a -> companyId.equals(a.getCompanyId()))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<CashBankAccountDto> get(@PathVariable Long id) {
        return cashBankAccountRepository.findById(id).map(a -> ResponseEntity.ok(toDto(a))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public CashBankAccountDto create(@RequestBody CashBankAccountDto request) {
        Long companyId = CurrentUser.get().companyId();
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "account_name", request.getAccountName() == null ? "" : request.getAccountName(),
                        "account_type", request.getAccountType() == null ? "" : request.getAccountType(),
                        "bank_name", request.getBankName() == null ? "" : request.getBankName(),
                        "iban", request.getIban() == null ? "" : request.getIban(),
                        "account_code", request.getAccountCode() == null ? "" : request.getAccountCode(),
                        "currency", request.getCurrency() == null ? "" : request.getCurrency()));

        CashBankAccount account = new CashBankAccount();
        account.setCompanyId(companyId);
        account.setAccountName(request.getAccountName());
        account.setAccountType(AccountType.valueOf(request.getAccountType()));
        account.setCurrency(request.getCurrency() == null ? "TRY" : request.getCurrency());
        account.setBankName(request.getBankName());
        account.setIban(request.getIban());
        account.setAccountCode(request.getAccountCode());
        account.setCurrentBalance(BigDecimal.ZERO);
        return toDto(cashBankAccountRepository.save(account));
    }

    private CashBankAccountDto toDto(CashBankAccount account) {
        CashBankAccountDto dto = new CashBankAccountDto();
        dto.setId(account.getId());
        dto.setCompanyId(account.getCompanyId());
        dto.setAccountName(account.getAccountName());
        dto.setAccountType(account.getAccountType() == null ? null : account.getAccountType().name());
        dto.setCurrency(account.getCurrency());
        dto.setBankName(account.getBankName());
        dto.setIban(account.getIban());
        dto.setAccountCode(account.getAccountCode());
        dto.setCurrentBalance(account.getCurrentBalance());
        return dto;
    }
}
