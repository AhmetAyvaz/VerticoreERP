package com.serp.service;

import com.serp.domain.common.PartyGroup;
import com.serp.domain.common.PartyType;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.PartyGroupRepository;
import com.serp.web.dto.PartyGroupDto;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. GÖREV bölüm 2.B (Musteri/Tedarikci Grup Yonetimi - Is Kurallari).
 * {@link PartyType} ile Musteri/Tedarikci'ye polimorfik olarak baglanir
 * ({@link com.serp.domain.common.PartyAddress} ile ayni desen) - iki modulun
 * de BIREBIR ayni "en fazla 2 seviye" ve "yetim-onleyici silme" kurallarini
 * tek yerde tutar.
 *
 * <p>2-Seviye Katı Kısıtı: bir grubun parent_id'si YALNIZCA NULL (Ana Grup)
 * ya da parent_id'si kendisi NULL olan baska bir grubun id'si (bir Ana Grup)
 * olabilir - bu, 3. bir seviyenin (Alt Grubun Alt Grubu) hic olusamamasini
 * yapisal olarak garanti eder. Ayrica alt grubu olan bir Ana Grup Alt Gruba
 * cevrilemez (bkz. update()).
 */
@Service
public class PartyGroupService {

    private final PartyGroupRepository partyGroupRepository;
    private final DocumentNumberGenerator documentNumberGenerator;

    public PartyGroupService(PartyGroupRepository partyGroupRepository, DocumentNumberGenerator documentNumberGenerator) {
        this.partyGroupRepository = partyGroupRepository;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    public List<PartyGroupDto> list(Long companyId, PartyType partyType) {
        List<PartyGroup> all = partyGroupRepository.findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(
                companyId, partyType);
        Map<Long, String> nameById = new HashMap<>();
        for (PartyGroup g : all) {
            nameById.put(g.getId(), g.getName());
        }
        return all.stream().map(g -> toDto(g, nameById)).toList();
    }

    /** Ana Grup secimi dropdown'u icin - yalnizca Ana Gruplar (parent_id IS NULL). */
    public List<PartyGroupDto> listMainGroups(Long companyId, PartyType partyType) {
        Map<Long, String> nameById = new HashMap<>();
        return partyGroupRepository
                .findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(companyId, partyType)
                .stream()
                .filter(g -> g.getParentId() == null)
                .map(g -> toDto(g, nameById))
                .toList();
    }

    @Transactional
    public PartyGroupDto create(Long companyId, PartyType partyType, PartyGroupDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Grup Adi zorunludur");
        }
        Long parentId = resolveParentId(companyId, partyType, request, null);

        PartyGroup group = new PartyGroup();
        group.setCompanyId(companyId);
        group.setPartyType(partyType);
        boolean customer = partyType == PartyType.CUSTOMER;
        group.setGroupNo(documentNumberGenerator.generate(
                companyId,
                customer ? NumeratorObjectType.CUSTOMER_GROUP_CODE : NumeratorObjectType.SUPPLIER_GROUP_CODE,
                null,
                customer ? "MG" : "TG",
                customer ? "CUSTOMER_GROUP_CODE" : "SUPPLIER_GROUP_CODE"));
        group.setName(request.getName().trim());
        group.setParentId(parentId);
        group.setCreatedAt(LocalDateTime.now());
        group.setUpdatedAt(LocalDateTime.now());
        return toDtoWithParentName(companyId, partyType, partyGroupRepository.save(group));
    }

    @Transactional
    public PartyGroupDto update(Long companyId, PartyType partyType, Long id, PartyGroupDto request) {
        PartyGroup group = partyGroupRepository
                .findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(id, companyId, partyType)
                .orElseThrow(() -> new IllegalArgumentException("Grup bulunamadı: id=" + id));

        Long targetParentId = resolveParentId(companyId, partyType, request, id);

        // bkz. GÖREV bölüm 2.B.2 - icinde alt grup barindiran bir Ana Grubun bayragi FALSE'a cekilemez
        // (3. seviyenin olusmasini onler).
        boolean currentlyMainGroup = group.getParentId() == null;
        boolean hasChildren = partyGroupRepository.existsByCompanyIdAndPartyTypeAndParentIdAndIsDeletedFalse(
                companyId, partyType, id);
        if (currentlyMainGroup && hasChildren && targetParentId != null) {
            throw new BusinessRuleViolationException(
                    "Bu grubun alt gruplari olduğu için 'Ana Grup Mu?' isaretlemesi kaldirilamaz. "
                            + "Once alt gruplari baska bir ana gruba tasiyin ya da silin.");
        }

        if (request.getName() != null && !request.getName().isBlank()) {
            group.setName(request.getName().trim());
        }
        group.setParentId(targetParentId);
        group.setUpdatedAt(LocalDateTime.now());
        return toDtoWithParentName(companyId, partyType, partyGroupRepository.save(group));
    }

    private PartyGroupDto toDtoWithParentName(Long companyId, PartyType partyType, PartyGroup group) {
        Map<Long, String> nameById = new HashMap<>();
        if (group.getParentId() != null) {
            partyGroupRepository
                    .findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(group.getParentId(), companyId, partyType)
                    .ifPresent(p -> nameById.put(p.getId(), p.getName()));
        }
        return toDto(group, nameById);
    }

    @Transactional
    public void delete(Long companyId, PartyType partyType, Long id) {
        PartyGroup group = partyGroupRepository
                .findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(id, companyId, partyType)
                .orElseThrow(() -> new IllegalArgumentException("Grup bulunamadı: id=" + id));

        // bkz. GÖREV bölüm 2.B.3 - Silme Kurali (Orphan Prevention). Cascade Delete UYGULANMAZ.
        boolean hasChildren = partyGroupRepository.existsByCompanyIdAndPartyTypeAndParentIdAndIsDeletedFalse(
                companyId, partyType, id);
        if (hasChildren) {
            throw new DeleteBlockedException(
                    "Bu gruba bagli alt gruplar bulunmaktadir. Once alt gruplari siliniz veya baska bir ana gruba tasiyiniz.");
        }
        group.setIsDeleted(true);
        group.setUpdatedAt(LocalDateTime.now());
        partyGroupRepository.save(group);
    }

    /**
     * request.isMainGroup==TRUE (ya da parentId hic gonderilmemisse varsayilan Ana Grup) -> NULL.
     * Aksi halde secilen Ana Grubun gercekten var, ayni sirket/partyType'a ait VE kendisi bir
     * Ana Grup (parent_id IS NULL) oldugu dogrulanir (bkz. GÖREV bölüm 2.B.2 - "Bir Alt Grup
     * baska bir Alt Gruba ebeveyn olarak atanamaz").
     */
    private Long resolveParentId(Long companyId, PartyType partyType, PartyGroupDto request, Long selfId) {
        boolean isMainGroup = request.getIsMainGroup() == null || Boolean.TRUE.equals(request.getIsMainGroup());
        if (isMainGroup) {
            return null;
        }
        Long parentId = request.getParentId();
        if (parentId == null) {
            throw new IllegalArgumentException("Alt Grup için Ana Grup Secimi zorunludur");
        }
        if (parentId.equals(selfId)) {
            throw new IllegalArgumentException("Bir grup kendi kendinin ust grubu olamaz");
        }
        PartyGroup parent = partyGroupRepository
                .findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(parentId, companyId, partyType)
                .orElseThrow(() -> new IllegalArgumentException("Seçilen Ana Grup bulunamadı"));
        if (parent.getParentId() != null) {
            throw new BusinessRuleViolationException(
                    "Bir Alt Grup baska bir Alt Gruba ebeveyn olarak atanamaz - yalnızca Ana Gruplar seçilebilir.");
        }
        return parentId;
    }

    private PartyGroupDto toDto(PartyGroup group, Map<Long, String> nameById) {
        PartyGroupDto dto = new PartyGroupDto();
        dto.setId(group.getId());
        dto.setGroupNo(group.getGroupNo());
        dto.setName(group.getName());
        dto.setParentId(group.getParentId());
        dto.setIsMainGroup(group.getParentId() == null);
        dto.setParentName(group.getParentId() == null ? null : nameById.get(group.getParentId()));
        return dto;
    }
}
