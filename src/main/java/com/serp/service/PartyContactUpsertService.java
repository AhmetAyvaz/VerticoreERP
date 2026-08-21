package com.serp.service;

import com.serp.domain.common.PartyContact;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyContactRepository;
import com.serp.web.dto.PartyContactDto;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. GÖREV bölüm 4.A (madde 44) - {@link PartyAddressUpsertService} ile
 * AYNI desen: Müşteri/Tedarikçi Kaydet isteğinin `contacts[]` payload'ı, cari
 * verisiyle AYNI transaction'da (çağıran controller'ın @Transactional
 * metodu) toplu upsert edilir - id'si olanlar güncellenir, id'siz olanlar
 * eklenir, listeden çıkarılanlar soft-delete edilir. "Birincil İletişim
 * Kişisi" (is_primary) tek bir satırla sınırlıdır (exclusive) - kısmi
 * UNIQUE index'i (V22) ihlal etmemek için önce TÜMÜ false yazılır, hangi
 * satırın true olacağı ikinci bir geçişte çözülür (WarehouseService'teki
 * AYNI sıralama disiplini).
 */
@Service
public class PartyContactUpsertService {

    private final PartyContactRepository partyContactRepository;

    public PartyContactUpsertService(PartyContactRepository partyContactRepository) {
        this.partyContactRepository = partyContactRepository;
    }

    public void upsert(Long companyId, PartyType partyType, Long partyId, List<PartyContactDto> requested) {
        List<PartyContact> existing =
                partyContactRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, partyType, partyId);

        Set<Long> keptIds = new HashSet<>();
        Long wantsPrimaryId = null;
        if (requested != null) {
            for (PartyContactDto req : requested) {
                PartyContact contact = null;
                if (req.getId() != null) {
                    contact = existing.stream().filter(c -> c.getId().equals(req.getId())).findFirst().orElse(null);
                }
                boolean isNew = contact == null;
                if (isNew) {
                    contact = new PartyContact();
                    contact.setCompanyId(companyId);
                    contact.setPartyType(partyType);
                    contact.setPartyId(partyId);
                    contact.setCreatedAt(LocalDateTime.now());
                }
                contact.setFullName(req.getFullName());
                contact.setJobTitle(req.getJobTitle());
                contact.setEmail(req.getEmail());
                contact.setPhone(req.getPhone());
                contact.setPhoneExtension(req.getPhoneExtension());
                contact.setIsPrimary(false);
                contact.setUpdatedAt(LocalDateTime.now());
                PartyContact saved = partyContactRepository.save(contact);
                keptIds.add(saved.getId());
                if (Boolean.TRUE.equals(req.getIsPrimary())) {
                    wantsPrimaryId = saved.getId();
                }
            }
        }

        for (PartyContact old : existing) {
            if (!keptIds.contains(old.getId())) {
                old.setIsDeleted(true);
                old.setUpdatedAt(LocalDateTime.now());
                partyContactRepository.save(old);
            }
        }

        if (wantsPrimaryId != null) {
            Long targetId = wantsPrimaryId;
            partyContactRepository
                    .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, partyType, partyId)
                    .stream()
                    .filter(c -> c.getId().equals(targetId))
                    .findFirst()
                    .ifPresent(c -> {
                        c.setIsPrimary(true);
                        partyContactRepository.save(c);
                    });
        }
    }
}
