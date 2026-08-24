package com.serp.service;

import com.serp.domain.common.PartyBankAccount;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyBankAccountRepository;
import com.serp.web.dto.PartyBankAccountDto;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. {@link PartyContactUpsertService} ile AYNI desen (master prompt bölüm 6) - Müşteri/
 * Tedarikçi Kaydet isteğinin `bankAccounts[]` payload'ı, cari verisiyle AYNI transaction'da
 * toplu upsert edilir. "Varsayılan Hesap" tek bir satırla sınırlıdır (exclusive).
 */
@Service
public class PartyBankAccountUpsertService {

    private final PartyBankAccountRepository partyBankAccountRepository;

    public PartyBankAccountUpsertService(PartyBankAccountRepository partyBankAccountRepository) {
        this.partyBankAccountRepository = partyBankAccountRepository;
    }

    public void upsert(Long companyId, PartyType partyType, Long partyId, List<PartyBankAccountDto> requested) {
        List<PartyBankAccount> existing =
                partyBankAccountRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, partyType, partyId);

        Set<Long> keptIds = new HashSet<>();
        Long wantsDefaultId = null;
        if (requested != null) {
            for (PartyBankAccountDto req : requested) {
                PartyBankAccount account = null;
                if (req.getId() != null) {
                    account = existing.stream().filter(a -> a.getId().equals(req.getId())).findFirst().orElse(null);
                }
                boolean isNew = account == null;
                if (isNew) {
                    account = new PartyBankAccount();
                    account.setCompanyId(companyId);
                    account.setPartyType(partyType);
                    account.setPartyId(partyId);
                    account.setCreatedAt(LocalDateTime.now());
                }
                account.setBankName(req.getBankName());
                account.setBranchCode(req.getBranchCode());
                account.setIban(req.getIban());
                account.setAccountHolderName(req.getAccountHolderName());
                account.setCurrency(req.getCurrency() == null ? "TRY" : req.getCurrency());
                account.setSwiftBic(req.getSwiftBic());
                account.setIsDefault(false);
                account.setUpdatedAt(LocalDateTime.now());
                PartyBankAccount saved = partyBankAccountRepository.save(account);
                keptIds.add(saved.getId());
                if (Boolean.TRUE.equals(req.getIsDefault())) {
                    wantsDefaultId = saved.getId();
                }
            }
        }

        for (PartyBankAccount old : existing) {
            if (!keptIds.contains(old.getId())) {
                old.setIsDeleted(true);
                old.setUpdatedAt(LocalDateTime.now());
                partyBankAccountRepository.save(old);
            }
        }

        if (wantsDefaultId != null) {
            Long targetId = wantsDefaultId;
            partyBankAccountRepository
                    .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, partyType, partyId)
                    .stream()
                    .filter(a -> a.getId().equals(targetId))
                    .findFirst()
                    .ifPresent(a -> {
                        a.setIsDefault(true);
                        partyBankAccountRepository.save(a);
                    });
        }
    }
}
