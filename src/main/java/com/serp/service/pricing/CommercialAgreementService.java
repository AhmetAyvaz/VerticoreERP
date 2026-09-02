package com.serp.service.pricing;

import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.pricing.PricingEnums.TierEvaluationScope;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CommercialAgreementRuleRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.SupplierRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.pricing.PricingResolutionException.Code;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementDto;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementRuleDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 4 - Cari Anlaşma CRUD + durum makinesi + versiyonlama +
 * <b>yazma-anı çakışma kontrolü</b> (spec §4.1 CONFLICTING_PRICING_RULE): birebir aynı kapsam
 * ({@code scope_type} + {@code scope_id}), aynı cari, aynı {@code rule_type} ve TARİH ARALIĞI
 * ÖRTÜŞEN başka bir AKTIF/ONAY-BEKLEYEN sözleşmede kural varsa kayıt reddedilir.
 */
@Service
public class CommercialAgreementService {

    private final CommercialAgreementRepository agreementRepository;
    private final CommercialAgreementRuleRepository ruleRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;

    public CommercialAgreementService(
            CommercialAgreementRepository agreementRepository,
            CommercialAgreementRuleRepository ruleRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository) {
        this.agreementRepository = agreementRepository;
        this.ruleRepository = ruleRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
    }

    @Transactional(readOnly = true)
    public List<AgreementDto> list(Long companyId) {
        return agreementRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .map(a -> toDto(a, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public AgreementDto get(Long companyId, Long id) {
        return toDto(load(companyId, id), true);
    }

    @Transactional
    public AgreementDto create(Long companyId, AgreementDto dto) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(companyId);
        a.setAgreementNo(requireNo(dto));
        a.setVersion(dto.getVersion() != null && dto.getVersion() > 0 ? dto.getVersion() : 1);
        applyHeader(a, dto);
        a.setStatus(AgreementStatus.DRAFT);
        if (agreementRepository.existsByCompanyIdAndAgreementNoAndVersionAndIsDeletedFalse(
                companyId, a.getAgreementNo(), a.getVersion())) {
            throw new BusinessRuleViolationException(
                    "Bu sözleşme no + versiyon zaten mevcut: " + a.getAgreementNo() + " v" + a.getVersion());
        }
        replaceRules(a, dto.getRules());
        checkConflicts(companyId, a);
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        return toDto(agreementRepository.save(a), true);
    }

    @Transactional
    public AgreementDto update(Long companyId, Long id, AgreementDto dto) {
        CommercialAgreement a = load(companyId, id);
        if (a.getStatus() != AgreementStatus.DRAFT && a.getStatus() != AgreementStatus.PENDING_APPROVAL) {
            throw new BusinessRuleViolationException(
                    "Yalnızca TASLAK veya ONAY BEKLEYEN sözleşme düzenlenebilir (mevcut: " + a.getStatus() + ").");
        }
        applyHeader(a, dto);
        if (dto.getRules() != null) {
            replaceRules(a, dto.getRules());
        }
        checkConflicts(companyId, a);
        a.setUpdatedAt(LocalDateTime.now());
        return toDto(agreementRepository.save(a), true);
    }

    @Transactional
    public AgreementDto transition(Long companyId, Long id, String action, Long userId) {
        CommercialAgreement a = load(companyId, id);
        AgreementStatus from = a.getStatus();
        AgreementStatus to = switch (action.trim().toLowerCase()) {
            case "submit" -> require(from, AgreementStatus.DRAFT, AgreementStatus.PENDING_APPROVAL);
            case "approve" -> {
                require(from, AgreementStatus.PENDING_APPROVAL, AgreementStatus.ACTIVE);
                checkConflicts(companyId, a); // onay anında da doğrula
                a.setApprovedBy(userId);
                a.setApprovedAt(LocalDateTime.now());
                yield AgreementStatus.ACTIVE;
            }
            case "reject" -> require(from, AgreementStatus.PENDING_APPROVAL, AgreementStatus.DRAFT);
            case "suspend" -> require(from, AgreementStatus.ACTIVE, AgreementStatus.SUSPENDED);
            case "resume" -> require(from, AgreementStatus.SUSPENDED, AgreementStatus.ACTIVE);
            case "cancel" -> {
                if (from == AgreementStatus.CANCELLED) {
                    throw new BusinessRuleViolationException("Sözleşme zaten iptal.");
                }
                yield AgreementStatus.CANCELLED;
            }
            default -> throw new BusinessRuleViolationException("Geçersiz aksiyon: " + action);
        };
        a.setStatus(to);
        a.setUpdatedAt(LocalDateTime.now());
        return toDto(agreementRepository.save(a), true);
    }

    /** spec §3.3 versiyonlama - mevcut sözleşmeyi klonlayıp version+1, status DRAFT. */
    @Transactional
    public AgreementDto createNewVersion(Long companyId, Long id) {
        CommercialAgreement src = load(companyId, id);
        int nextVersion = agreementRepository
                .findFirstByCompanyIdAndAgreementNoAndIsDeletedFalseOrderByVersionDesc(companyId, src.getAgreementNo())
                .map(CommercialAgreement::getVersion).orElse(src.getVersion()) + 1;

        CommercialAgreement copy = new CommercialAgreement();
        copy.setCompanyId(companyId);
        copy.setAgreementNo(src.getAgreementNo());
        copy.setVersion(nextVersion);
        copy.setPartyType(src.getPartyType());
        copy.setPartyId(src.getPartyId());
        copy.setPriceListId(src.getPriceListId());
        copy.setCurrency(src.getCurrency());
        copy.setValidFrom(src.getValidFrom());
        copy.setValidTo(src.getValidTo());
        copy.setPriority(src.getPriority());
        copy.setNotes(src.getNotes());
        copy.setStatus(AgreementStatus.DRAFT);
        copy.setCreatedAt(LocalDateTime.now());
        copy.setUpdatedAt(LocalDateTime.now());
        for (CommercialAgreementRule r : src.getRules()) {
            CommercialAgreementRule nr = new CommercialAgreementRule();
            nr.setScopeType(r.getScopeType());
            nr.setScopeId(r.getScopeId());
            nr.setRuleType(r.getRuleType());
            nr.setMinimumQuantity(r.getMinimumQuantity());
            nr.setMaximumQuantity(r.getMaximumQuantity());
            nr.setTierEvaluationScope(r.getTierEvaluationScope());
            nr.setValue(r.getValue());
            nr.setCurrency(r.getCurrency());
            nr.setCalculationOrder(r.getCalculationOrder());
            nr.setIsActive(r.getIsActive());
            copy.addRule(nr);
        }
        return toDto(agreementRepository.save(copy), true);
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        CommercialAgreement a = load(companyId, id);
        if (a.getStatus() != AgreementStatus.DRAFT && a.getStatus() != AgreementStatus.CANCELLED) {
            throw new BusinessRuleViolationException("Yalnızca TASLAK veya İPTAL sözleşme silinebilir.");
        }
        a.setIsDeleted(true);
        a.setUpdatedAt(LocalDateTime.now());
        agreementRepository.save(a);
    }

    // ── conflict detection (spec §4.1) ──────────────────────────────────────

    private void checkConflicts(Long companyId, CommercialAgreement a) {
        List<CommercialAgreement> peers = agreementRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndStatusAndIsDeletedFalse(
                        companyId, a.getPartyType(), a.getPartyId(), AgreementStatus.ACTIVE);
        peers.addAll(agreementRepository.findByCompanyIdAndPartyTypeAndPartyIdAndStatusAndIsDeletedFalse(
                companyId, a.getPartyType(), a.getPartyId(), AgreementStatus.PENDING_APPROVAL));

        for (CommercialAgreement peer : peers) {
            if (a.getId() != null && a.getId().equals(peer.getId())) {
                continue;
            }
            if (!datesOverlap(a, peer)) {
                continue;
            }
            List<CommercialAgreementRule> peerRules = peer.getRules().isEmpty()
                    ? ruleRepository.findByAgreementId(peer.getId()) : peer.getRules();
            for (CommercialAgreementRule mine : a.getRules()) {
                if (!Boolean.TRUE.equals(mine.getIsActive())) {
                    continue;
                }
                for (CommercialAgreementRule other : peerRules) {
                    if (Boolean.TRUE.equals(other.getIsActive())
                            && mine.getScopeType() == other.getScopeType()
                            && Objects.equals(mine.getScopeId(), other.getScopeId())
                            && mine.getRuleType() == other.getRuleType()) {
                        throw new PricingResolutionException(Code.CONFLICTING_PRICING_RULE, String.format(
                                "Çakışan fiyat kuralı: '%s' sözleşmesinde aynı cari + aynı kapsam (%s%s) + aynı kural tipi (%s) + örtüşen tarih aralığı için zaten bir kural var.",
                                peer.getAgreementNo(), mine.getScopeType(),
                                mine.getScopeId() != null ? " #" + mine.getScopeId() : "", mine.getRuleType()));
                    }
                }
            }
        }
    }

    private static boolean datesOverlap(CommercialAgreement x, CommercialAgreement y) {
        return !x.getValidFrom().isAfter(y.getValidTo()) && !y.getValidFrom().isAfter(x.getValidTo());
    }

    // ── internal ────────────────────────────────────────────────────────────

    private CommercialAgreement load(Long companyId, Long id) {
        return agreementRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Sözleşme bulunamadı: " + id));
    }

    private void applyHeader(CommercialAgreement a, AgreementDto dto) {
        if (dto.getPartyType() != null) {
            a.setPartyType(AgreementPartyType.valueOf(dto.getPartyType().trim().toUpperCase()));
        }
        if (dto.getPartyId() != null) {
            a.setPartyId(dto.getPartyId());
        }
        if (a.getPartyType() == null || a.getPartyId() == null) {
            throw new BusinessRuleViolationException("Cari tipi ve cari zorunludur.");
        }
        // cari gerçekten var mı?
        boolean exists = a.getPartyType() == AgreementPartyType.CUSTOMER
                ? customerRepository.findById(a.getPartyId()).filter(c -> a.getCompanyId().equals(c.getCompanyId())).isPresent()
                : supplierRepository.findById(a.getPartyId()).filter(s -> a.getCompanyId().equals(s.getCompanyId())).isPresent();
        if (!exists) {
            throw new BusinessRuleViolationException("Seçilen cari bulunamadı: id=" + a.getPartyId());
        }
        a.setPriceListId(dto.getPriceListId());
        a.setCurrency(dto.getCurrency() == null || dto.getCurrency().isBlank() ? "TRY" : dto.getCurrency().trim().toUpperCase());
        a.setValidFrom(dto.getValidFrom() != null ? dto.getValidFrom() : LocalDateTime.now());
        a.setValidTo(dto.getValidTo() != null ? dto.getValidTo() : LocalDateTime.now().plusYears(1));
        if (a.getValidTo().isBefore(a.getValidFrom())) {
            throw new BusinessRuleViolationException("Bitiş tarihi başlangıçtan önce olamaz.");
        }
        if (dto.getPriority() != null) {
            a.setPriority(dto.getPriority());
        }
        if (dto.getNotes() != null) {
            a.setNotes(dto.getNotes());
        }
    }

    private void replaceRules(CommercialAgreement a, List<AgreementRuleDto> rules) {
        a.getRules().clear();
        if (rules == null) {
            return;
        }
        for (AgreementRuleDto d : rules) {
            RuleScopeType scope = RuleScopeType.valueOf(req(d.getScopeType(), "scopeType").toUpperCase());
            PricingRuleType type = PricingRuleType.valueOf(req(d.getRuleType(), "ruleType").toUpperCase());
            if (scope != RuleScopeType.ALL_PRODUCTS && d.getScopeId() == null) {
                throw new BusinessRuleViolationException("Kapsam " + scope + " için kapsam id zorunlu.");
            }
            if ((type == PricingRuleType.FIXED_PRICE || type == PricingRuleType.DISCOUNT_PERCENT
                    || type == PricingRuleType.DISCOUNT_AMOUNT || type == PricingRuleType.QUANTITY_TIER)
                    && (d.getValue() == null || d.getValue().signum() < 0)) {
                throw new BusinessRuleViolationException(type + " kuralı için pozitif bir değer zorunlu.");
            }
            CommercialAgreementRule r = new CommercialAgreementRule();
            r.setScopeType(scope);
            r.setScopeId(scope == RuleScopeType.ALL_PRODUCTS ? null : d.getScopeId());
            r.setRuleType(type);
            r.setMinimumQuantity(d.getMinimumQuantity() == null ? BigDecimal.ZERO : d.getMinimumQuantity());
            r.setMaximumQuantity(d.getMaximumQuantity());
            r.setTierEvaluationScope(d.getTierEvaluationScope() == null
                    ? TierEvaluationScope.LINE_LEVEL
                    : TierEvaluationScope.valueOf(d.getTierEvaluationScope().trim().toUpperCase()));
            r.setValue(d.getValue() == null ? BigDecimal.ZERO : d.getValue());
            r.setCurrency(d.getCurrency() == null || d.getCurrency().isBlank() ? null : d.getCurrency().trim().toUpperCase());
            r.setCalculationOrder(d.getCalculationOrder() == null ? 1 : d.getCalculationOrder());
            r.setIsActive(d.getIsActive() == null || d.getIsActive());
            a.addRule(r);
        }
    }

    private AgreementDto toDto(CommercialAgreement a, boolean withRules) {
        AgreementDto d = new AgreementDto();
        d.setId(a.getId());
        d.setAgreementNo(a.getAgreementNo());
        d.setVersion(a.getVersion());
        d.setPartyType(a.getPartyType().name());
        d.setPartyId(a.getPartyId());
        d.setPartyName(resolvePartyName(a));
        d.setPriceListId(a.getPriceListId());
        d.setCurrency(a.getCurrency());
        d.setValidFrom(a.getValidFrom());
        d.setValidTo(a.getValidTo());
        d.setPriority(a.getPriority());
        d.setStatus(effectiveStatus(a).name());
        d.setNotes(a.getNotes());
        d.setApprovedBy(a.getApprovedBy());
        d.setApprovedAt(a.getApprovedAt());
        if (withRules) {
            d.setRules(new java.util.ArrayList<>(a.getRules().stream().map(r -> {
                AgreementRuleDto x = new AgreementRuleDto();
                x.setId(r.getId());
                x.setScopeType(r.getScopeType().name());
                x.setScopeId(r.getScopeId());
                x.setRuleType(r.getRuleType().name());
                x.setMinimumQuantity(r.getMinimumQuantity());
                x.setMaximumQuantity(r.getMaximumQuantity());
                x.setTierEvaluationScope(r.getTierEvaluationScope().name());
                x.setValue(r.getValue());
                x.setCurrency(r.getCurrency());
                x.setCalculationOrder(r.getCalculationOrder());
                x.setIsActive(r.getIsActive());
                return x;
            }).toList()));
        }
        return d;
    }

    private AgreementStatus effectiveStatus(CommercialAgreement a) {
        if (a.getStatus() == AgreementStatus.ACTIVE && a.getValidTo() != null
                && a.getValidTo().isBefore(LocalDateTime.now())) {
            return AgreementStatus.EXPIRED;
        }
        return a.getStatus();
    }

    private String resolvePartyName(CommercialAgreement a) {
        return a.getPartyType() == AgreementPartyType.CUSTOMER
                ? customerRepository.findById(a.getPartyId()).map(c -> c.getCompanyName()).orElse(null)
                : supplierRepository.findById(a.getPartyId()).map(s -> s.getCompanyName()).orElse(null);
    }

    private static AgreementStatus require(AgreementStatus from, AgreementStatus expected, AgreementStatus to) {
        if (from != expected) {
            throw new BusinessRuleViolationException(
                    "Geçersiz durum geçişi: " + from + " -> " + to + " (beklenen mevcut durum: " + expected + ").");
        }
        return to;
    }

    private static String requireNo(AgreementDto dto) {
        if (dto.getAgreementNo() == null || dto.getAgreementNo().isBlank()) {
            throw new BusinessRuleViolationException("Sözleşme no zorunludur.");
        }
        return dto.getAgreementNo().trim();
    }

    private static String req(String v, String field) {
        if (v == null || v.isBlank()) {
            throw new BusinessRuleViolationException(field + " zorunludur.");
        }
        return v.trim();
    }
}
