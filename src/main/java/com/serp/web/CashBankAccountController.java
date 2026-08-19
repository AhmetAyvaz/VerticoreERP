package com.serp.web;

import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.repository.CashBankAccountRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.CashBankAccountDto;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS4.1 (Kasa/Banka Kart Tanimlama). */
@RestController
@RequestMapping("/api/finance/accounts")
public class CashBankAccountController {

    private final CashBankAccountRepository cashBankAccountRepository;

    public CashBankAccountController(CashBankAccountRepository cashBankAccountRepository) {
        this.cashBankAccountRepository = cashBankAccountRepository;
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
        CashBankAccount account = new CashBankAccount();
        account.setCompanyId(CurrentUser.get().companyId());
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
