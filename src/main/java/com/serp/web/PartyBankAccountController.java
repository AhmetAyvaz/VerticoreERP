package com.serp.web;

import com.serp.domain.common.PartyBankAccount;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyBankAccountRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.PartyBankAccountDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. {@link PartyContactController} ile AYNI desen (master prompt bölüm 6) - GET, Müşteri/
 * Tedarikçi Düzenle sayfasının mevcut banka hesaplarını yüklemesi içindir; gerçek kayıt
 * {@link com.serp.service.PartyBankAccountUpsertService} ile ana cari Kaydet isteğinin AYNI
 * transaction'ında yapılır. */
@RestController
@RequestMapping("/api/party-bank-accounts")
public class PartyBankAccountController {

    private final PartyBankAccountRepository partyBankAccountRepository;

    public PartyBankAccountController(PartyBankAccountRepository partyBankAccountRepository) {
        this.partyBankAccountRepository = partyBankAccountRepository;
    }

    @GetMapping
    public List<PartyBankAccountDto> list(@RequestParam String partyType, @RequestParam Long partyId) {
        Long companyId = CurrentUser.get().companyId();
        return partyBankAccountRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, PartyType.valueOf(partyType), partyId)
                .stream()
                .map(PartyBankAccountController::toDto)
                .toList();
    }

    @PostMapping
    public ResponseEntity<PartyBankAccountDto> create(
            @RequestParam String partyType, @RequestParam Long partyId, @RequestBody PartyBankAccountDto req) {
        Long companyId = CurrentUser.get().companyId();
        PartyBankAccount account = new PartyBankAccount();
        account.setCompanyId(companyId);
        account.setPartyType(PartyType.valueOf(partyType));
        account.setPartyId(partyId);
        applyRequest(account, req);
        account.setCreatedAt(LocalDateTime.now());
        account.setUpdatedAt(LocalDateTime.now());
        PartyBankAccount saved = partyBankAccountRepository.save(account);
        if (Boolean.TRUE.equals(req.getIsDefault())) {
            clearOtherDefaults(companyId, saved);
            saved.setIsDefault(true);
            saved = partyBankAccountRepository.save(saved);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PartyBankAccountDto> update(@PathVariable Long id, @RequestBody PartyBankAccountDto req) {
        Long companyId = CurrentUser.get().companyId();
        return partyBankAccountRepository
                .findById(id)
                .filter(a -> companyId.equals(a.getCompanyId()) && !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(account -> {
                    applyRequest(account, req);
                    account.setUpdatedAt(LocalDateTime.now());
                    PartyBankAccount saved = partyBankAccountRepository.save(account);
                    if (Boolean.TRUE.equals(req.getIsDefault())) {
                        clearOtherDefaults(companyId, saved);
                        saved.setIsDefault(true);
                        saved = partyBankAccountRepository.save(saved);
                    }
                    return ResponseEntity.ok(toDto(saved));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return partyBankAccountRepository
                .findById(id)
                .filter(a -> companyId.equals(a.getCompanyId()) && !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(account -> {
                    account.setIsDeleted(true);
                    account.setUpdatedAt(LocalDateTime.now());
                    partyBankAccountRepository.save(account);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private void applyRequest(PartyBankAccount account, PartyBankAccountDto req) {
        account.setBankName(req.getBankName());
        account.setBranchCode(req.getBranchCode());
        IbanCheck.require(req.getIban());
        account.setIban(req.getIban());
        account.setAccountHolderName(req.getAccountHolderName());
        account.setCurrency(req.getCurrency() == null ? "TRY" : req.getCurrency());
        account.setSwiftBic(req.getSwiftBic());
        account.setIsDefault(false);
    }

    private void clearOtherDefaults(Long companyId, PartyBankAccount keep) {
        for (PartyBankAccount other : partyBankAccountRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
                companyId, keep.getPartyType(), keep.getPartyId())) {
            if (!other.getId().equals(keep.getId()) && Boolean.TRUE.equals(other.getIsDefault())) {
                other.setIsDefault(false);
                partyBankAccountRepository.save(other);
            }
        }
    }

    private static PartyBankAccountDto toDto(PartyBankAccount a) {
        PartyBankAccountDto dto = new PartyBankAccountDto();
        dto.setId(a.getId());
        dto.setBankName(a.getBankName());
        dto.setBranchCode(a.getBranchCode());
        dto.setIban(a.getIban());
        dto.setAccountHolderName(a.getAccountHolderName());
        dto.setCurrency(a.getCurrency());
        dto.setSwiftBic(a.getSwiftBic());
        dto.setIsDefault(a.getIsDefault());
        return dto;
    }
}
