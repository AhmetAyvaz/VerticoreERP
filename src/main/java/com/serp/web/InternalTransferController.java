package com.serp.web;

import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.InternalTransfer;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.InternalTransferRepository;
import com.serp.security.CurrentUser;
import com.serp.service.InternalTransferService;
import com.serp.web.dto.InternalTransferDto;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN) VE YEVMİYE OTOMASYONU ENTEGRASYONU" master promptu. */
@RestController
@RequestMapping("/api/finance/internal-transfers")
public class InternalTransferController {

    private final InternalTransferRepository internalTransferRepository;
    private final InternalTransferService internalTransferService;
    private final CashBankAccountRepository cashBankAccountRepository;

    public InternalTransferController(
            InternalTransferRepository internalTransferRepository,
            InternalTransferService internalTransferService,
            CashBankAccountRepository cashBankAccountRepository) {
        this.internalTransferRepository = internalTransferRepository;
        this.internalTransferService = internalTransferService;
        this.cashBankAccountRepository = cashBankAccountRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<InternalTransferDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return internalTransferRepository.findByCompanyIdOrderByIdDesc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    @Transactional
    public InternalTransferDto create(@RequestBody InternalTransferDto request) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        InternalTransfer saved = internalTransferService.create(
                companyId, userId, request.getSourceAccountId(), request.getTargetAccountId(),
                request.getAmount(), request.getTargetAmount(), request.getTransferDate(), request.getDescription());
        return toDto(saved);
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public InternalTransferDto cancel(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        InternalTransfer cancelled = internalTransferService.cancel(companyId, id);
        return toDto(cancelled);
    }

    private InternalTransferDto toDto(InternalTransfer transfer) {
        InternalTransferDto dto = new InternalTransferDto();
        dto.setId(transfer.getId());
        dto.setTransferNumber(transfer.getTransferNumber());
        dto.setTransferDate(transfer.getTransferDate());
        dto.setSourceAccountId(transfer.getSourceAccountId());
        dto.setTargetAccountId(transfer.getTargetAccountId());
        dto.setAmount(transfer.getAmount());
        dto.setTargetAmount(transfer.getTargetAmount());
        dto.setExchangeRate(transfer.getExchangeRate());
        dto.setDescription(transfer.getDescription());
        dto.setStatus(transfer.getStatus() == null ? null : transfer.getStatus().name());
        CashBankAccount source = cashBankAccountRepository.findById(transfer.getSourceAccountId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElse(null);
        CashBankAccount target = cashBankAccountRepository.findById(transfer.getTargetAccountId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElse(null);
        dto.setSourceAccountName(source == null ? null : source.getAccountName());
        dto.setTargetAccountName(target == null ? null : target.getAccountName());
        return dto;
    }
}
