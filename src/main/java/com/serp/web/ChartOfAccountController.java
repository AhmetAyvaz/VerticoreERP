package com.serp.web;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.ChartOfAccountDto;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS5.1 (Tek Duzen Hesap Plani). */
@RestController
@RequestMapping("/api/accounting/chart-of-accounts")
public class ChartOfAccountController {

    private final ChartOfAccountRepository chartOfAccountRepository;

    public ChartOfAccountController(ChartOfAccountRepository chartOfAccountRepository) {
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    @GetMapping
    public List<ChartOfAccountDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return chartOfAccountRepository.findAll().stream()
                .filter(a -> companyId.equals(a.getCompanyId()))
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    public ChartOfAccountDto create(@RequestBody ChartOfAccountDto request) {
        ChartOfAccount account = new ChartOfAccount();
        account.setCompanyId(CurrentUser.get().companyId());
        account.setAccountCode(request.getAccountCode());
        account.setAccountName(request.getAccountName());
        account.setParentCode(request.getParentCode());
        account.setAccountType(request.getAccountType());
        account.setIsActive(true);
        return toDto(chartOfAccountRepository.save(account));
    }

    private ChartOfAccountDto toDto(ChartOfAccount account) {
        ChartOfAccountDto dto = new ChartOfAccountDto();
        dto.setId(account.getId());
        dto.setAccountCode(account.getAccountCode());
        dto.setAccountName(account.getAccountName());
        dto.setParentCode(account.getParentCode());
        dto.setAccountType(account.getAccountType());
        dto.setIsActive(account.getIsActive());
        return dto;
    }
}
