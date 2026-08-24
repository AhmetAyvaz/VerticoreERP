package com.serp.service;

import com.serp.domain.common.PartyCommunicationChannel;
import com.serp.domain.common.PartyCommunicationType;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyCommunicationChannelRepository;
import com.serp.web.dto.PartyCommunicationChannelDto;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. {@link PartyContactUpsertService} ile AYNI desen (master prompt bölüm 7) - "İletişim"
 * dinamik listesinin `communicationChannels[]` payload'ı, cari verisiyle AYNI transaction'da
 * toplu upsert edilir. Ayrıca, GENEL tipli + varsayılan kanalın email/telefon değerleri geriye
 * dönük uyumluluk için (bkz. CustomerController/SupplierController - eski
 * `customers.email`/`phone` alanlarını hâlâ okuyan kodlar) çağıran tarafa döndürülür.
 */
@Service
public class PartyCommunicationChannelUpsertService {

    private final PartyCommunicationChannelRepository repository;

    public PartyCommunicationChannelUpsertService(PartyCommunicationChannelRepository repository) {
        this.repository = repository;
    }

    public record DefaultChannel(String email, String phone) {}

    public DefaultChannel upsert(Long companyId, PartyType partyType, Long partyId, List<PartyCommunicationChannelDto> requested) {
        List<PartyCommunicationChannel> existing =
                repository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, partyType, partyId);

        Set<Long> keptIds = new HashSet<>();
        Long wantsDefaultId = null;
        if (requested != null) {
            for (PartyCommunicationChannelDto req : requested) {
                PartyCommunicationChannel channel = null;
                if (req.getId() != null) {
                    channel = existing.stream().filter(c -> c.getId().equals(req.getId())).findFirst().orElse(null);
                }
                boolean isNew = channel == null;
                if (isNew) {
                    channel = new PartyCommunicationChannel();
                    channel.setCompanyId(companyId);
                    channel.setPartyType(partyType);
                    channel.setPartyId(partyId);
                    channel.setCreatedAt(LocalDateTime.now());
                }
                channel.setContactType(
                        req.getContactType() == null ? PartyCommunicationType.GENEL : PartyCommunicationType.valueOf(req.getContactType()));
                channel.setEmail(req.getEmail());
                channel.setPhone(req.getPhone());
                channel.setPhoneExtension(req.getPhoneExtension());
                channel.setIsDefault(false);
                channel.setUpdatedAt(LocalDateTime.now());
                PartyCommunicationChannel saved = repository.save(channel);
                keptIds.add(saved.getId());
                if (Boolean.TRUE.equals(req.getIsDefault())) {
                    wantsDefaultId = saved.getId();
                }
            }
        }

        for (PartyCommunicationChannel old : existing) {
            if (!keptIds.contains(old.getId())) {
                old.setIsDeleted(true);
                old.setUpdatedAt(LocalDateTime.now());
                repository.save(old);
            }
        }

        PartyCommunicationChannel defaultChannel = null;
        if (wantsDefaultId != null) {
            Long targetId = wantsDefaultId;
            List<PartyCommunicationChannel> refreshed =
                    repository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, partyType, partyId);
            for (PartyCommunicationChannel c : refreshed) {
                if (c.getId().equals(targetId)) {
                    c.setIsDefault(true);
                    defaultChannel = repository.save(c);
                }
            }
        }
        return defaultChannel == null
                ? new DefaultChannel(null, null)
                : new DefaultChannel(defaultChannel.getEmail(), defaultChannel.getPhone());
    }
}
