package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.purchase.PurchaseRequisition;
import com.serp.domain.purchase.PurchaseRequisitionItem;
import com.serp.domain.purchase.PurchaseRequisitionStatus;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.PurchaseRequisitionItemRepository;
import com.serp.repository.PurchaseRequisitionRepository;
import com.serp.repository.UserRepository;
import com.serp.web.dto.PurchaseRequisitionDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 157 - Satınalma Talebi (İç Talep). Mali verisiz; tek adımlı onay
 * (yönetici "Onayla / Reddet"). RFQ / Tedarikçi Teklifi / Kıyaslama Matrisi KALDIRILDI.
 * Onaylı talep → Satın Alma Siparişi'ne dönüştürülür (ertelenmiş + kısmi, bkz.
 * {@link RequisitionOrderLinkService}).
 */
@Service
public class PurchaseRequisitionService {

    private final PurchaseRequisitionRepository requisitionRepository;
    private final PurchaseRequisitionItemRepository itemRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final ProductRepository productRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final UserRepository userRepository;

    public PurchaseRequisitionService(PurchaseRequisitionRepository requisitionRepository,
            PurchaseRequisitionItemRepository itemRepository, DocumentNumberGenerator documentNumberGenerator,
            ProductRepository productRepository, PurchaseOrderRepository purchaseOrderRepository,
            UserRepository userRepository) {
        this.requisitionRepository = requisitionRepository;
        this.itemRepository = itemRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.productRepository = productRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.userRepository = userRepository;
    }

    // ─────────────────────────────── sorgular ───────────────────────────────

    @Transactional(readOnly = true)
    public List<PurchaseRequisitionDto> list(Long companyId) {
        List<PurchaseRequisition> rows = requisitionRepository.findByCompanyIdOrderByRequestDateDescIdDesc(companyId);
        rows.forEach(r -> org.hibernate.Hibernate.initialize(r.getItems()));
        return rows.stream().map(r -> toDto(companyId, r, false)).toList();
    }

    @Transactional(readOnly = true)
    public PurchaseRequisitionDto get(Long companyId, Long id) {
        return toDto(companyId, load(companyId, id), true);
    }

    /** Onaylı + kalan sipariş miktarı > 0 talepler (Belge Çağır / Siparişe Dönüştür kaynakları). */
    @Transactional(readOnly = true)
    public List<PurchaseRequisitionDto> approvedForOrder(Long companyId) {
        return requisitionRepository.findByCompanyIdOrderByRequestDateDescIdDesc(companyId).stream()
                .filter(r -> r.getStatus() == PurchaseRequisitionStatus.APPROVED)
                .filter(r -> {
                    org.hibernate.Hibernate.initialize(r.getItems());
                    return r.getItems().stream().anyMatch(it -> it.getRemainingOrderQuantity().signum() > 0);
                })
                .map(r -> toDto(companyId, r, true))
                .toList();
    }

    // ─────────────────────────────── CRUD ───────────────────────────────

    @Transactional
    public PurchaseRequisitionDto create(Long companyId, PurchaseRequisitionDto dto, Long userId) {
        PurchaseRequisition r = new PurchaseRequisition();
        r.setCompanyId(companyId);
        r.setCreatedBy(userId);
        r.setRequesterUserId(userId);
        r.setStatus(PurchaseRequisitionStatus.DRAFT);
        r.setRequisitionNo(documentNumberGenerator.generate(companyId, NumeratorObjectType.PURCHASE_REQUISITION,
                "PURCH_REQ_NUMBERING_FORMAT", "STL", NumeratorObjectType.PURCHASE_REQUISITION.name()));
        applyHeader(r, dto);
        applyItems(r, dto);
        return toDto(companyId, requisitionRepository.save(r), true);
    }

    @Transactional
    public PurchaseRequisitionDto update(Long companyId, Long id, PurchaseRequisitionDto dto) {
        PurchaseRequisition r = load(companyId, id);
        if (r.getStatus() != PurchaseRequisitionStatus.DRAFT) {
            throw new BusinessRuleViolationException("Yalnızca TASLAK durumundaki talep düzenlenebilir.");
        }
        applyHeader(r, dto);
        r.getItems().clear();
        applyItems(r, dto);
        r.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, requisitionRepository.save(r), true);
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        PurchaseRequisition r = load(companyId, id);
        if (r.getStatus() != PurchaseRequisitionStatus.DRAFT) {
            throw new BusinessRuleViolationException("Yalnızca TASLAK durumundaki talep silinebilir.");
        }
        requisitionRepository.delete(r);
    }

    // ─────────────────────────────── statü akışı ───────────────────────────────

    @Transactional
    public PurchaseRequisitionDto submit(Long companyId, Long id) {
        PurchaseRequisition r = load(companyId, id);
        if (r.getStatus() != PurchaseRequisitionStatus.DRAFT) {
            throw new BusinessRuleViolationException("Yalnızca TASLAK talep onaya gönderilebilir.");
        }
        if (r.getItems().isEmpty()) {
            throw new BusinessRuleViolationException("En az bir kalem olmadan talep onaya gönderilemez.");
        }
        r.setStatus(PurchaseRequisitionStatus.PENDING_APPROVAL);
        return toDto(companyId, requisitionRepository.save(r), true);
    }

    @Transactional
    public PurchaseRequisitionDto approve(Long companyId, Long id) {
        PurchaseRequisition r = load(companyId, id);
        if (r.getStatus() != PurchaseRequisitionStatus.PENDING_APPROVAL) {
            throw new BusinessRuleViolationException("Yalnızca ONAYA GÖNDERİLDİ durumundaki talep onaylanabilir.");
        }
        r.setStatus(PurchaseRequisitionStatus.APPROVED);
        r.setRejectReason(null);
        return toDto(companyId, requisitionRepository.save(r), true);
    }

    @Transactional
    public PurchaseRequisitionDto reject(Long companyId, Long id, String reason) {
        PurchaseRequisition r = load(companyId, id);
        if (r.getStatus() != PurchaseRequisitionStatus.PENDING_APPROVAL) {
            throw new BusinessRuleViolationException("Yalnızca ONAYA GÖNDERİLDİ durumundaki talep reddedilebilir.");
        }
        r.setStatus(PurchaseRequisitionStatus.REJECTED);
        r.setRejectReason(reason);
        return toDto(companyId, requisitionRepository.save(r), true);
    }

    @Transactional
    public PurchaseRequisitionDto revertToDraft(Long companyId, Long id) {
        PurchaseRequisition r = load(companyId, id);
        if (r.getStatus() != PurchaseRequisitionStatus.PENDING_APPROVAL
                && r.getStatus() != PurchaseRequisitionStatus.REJECTED) {
            throw new BusinessRuleViolationException("Bu talep taslağa geri alınamaz.");
        }
        r.setStatus(PurchaseRequisitionStatus.DRAFT);
        r.setRejectReason(null);
        return toDto(companyId, requisitionRepository.save(r), true);
    }

    // ─────────────────────────────── iç yardımcılar ───────────────────────────────

    private void applyHeader(PurchaseRequisition r, PurchaseRequisitionDto dto) {
        r.setRequestDate(dto.getRequestDate() != null ? dto.getRequestDate() : LocalDate.now());
        r.setRequesterDept(blankNull(dto.getRequesterDept()));
        r.setWarehouseId(dto.getWarehouseId());
        r.setNeededByDate(dto.getNeededByDate());
        r.setPriority(dto.getPriority() == null || dto.getPriority().isBlank() ? "NORMAL" : dto.getPriority());
        r.setNotes(blankNull(dto.getNotes()));
        if (r.getWarehouseId() == null) {
            throw new BusinessRuleViolationException("Giriş / Hedef Depo zorunludur.");
        }
        if (r.getNeededByDate() == null) {
            throw new BusinessRuleViolationException("İhtiyaç Duyulan Tarih zorunludur.");
        }
    }

    private void applyItems(PurchaseRequisition r, PurchaseRequisitionDto dto) {
        if (dto.getItems() == null || dto.getItems().isEmpty()) {
            return;
        }
        for (PurchaseRequisitionDto.Line l : dto.getItems()) {
            if (l.getQuantity() == null || l.getQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException("Kalem miktarı pozitif olmalıdır.");
            }
            PurchaseRequisitionItem it = new PurchaseRequisitionItem();
            it.setProductId(l.getProductId());
            it.setDescription(blankNull(l.getDescription()));
            it.setQuantity(l.getQuantity());
            it.setUnit(blankNull(l.getUnit()));
            r.addItem(it);
        }
    }

    private PurchaseRequisition load(Long companyId, Long id) {
        PurchaseRequisition r = requisitionRepository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Satınalma talebi bulunamadı: id=" + id));
        org.hibernate.Hibernate.initialize(r.getItems());
        return r;
    }

    private PurchaseRequisitionDto toDto(Long companyId, PurchaseRequisition r, boolean withItems) {
        PurchaseRequisitionDto d = new PurchaseRequisitionDto();
        d.setId(r.getId());
        d.setRequisitionNo(r.getRequisitionNo());
        d.setRequestDate(r.getRequestDate());
        d.setRequesterUserId(r.getRequesterUserId());
        d.setRequesterUserName(r.getRequesterUserId() == null ? null
                : userRepository.findById(r.getRequesterUserId())
                        .map(u -> u.getFullName() != null && !u.getFullName().isBlank()
                                ? u.getFullName() : u.getUsername())
                        .orElse(null));
        d.setRequesterDept(r.getRequesterDept());
        d.setWarehouseId(r.getWarehouseId());
        d.setNeededByDate(r.getNeededByDate());
        d.setPriority(r.getPriority());
        d.setStatus(r.getStatus().name());
        d.setNotes(r.getNotes());
        d.setRejectReason(r.getRejectReason());
        d.setConvertedOrderId(r.getConvertedOrderId());
        d.setConvertedOrderNo(r.getConvertedOrderId() == null ? null
                : purchaseOrderRepository.findById(r.getConvertedOrderId())
                        .map(o -> o.getOrderNumber()).orElse(null));
        d.setCreatedAt(r.getCreatedAt());

        if (withItems) {
            List<PurchaseRequisitionItem> items = new ArrayList<>(r.getItems());
            Map<Long, Product> products = productRepository
                    .findAllById(items.stream().map(PurchaseRequisitionItem::getProductId)
                            .filter(java.util.Objects::nonNull).collect(Collectors.toSet()))
                    .stream().collect(HashMap::new, (m, p) -> m.put(p.getId(), p), HashMap::putAll);
            for (PurchaseRequisitionItem it : items) {
                PurchaseRequisitionDto.Line l = new PurchaseRequisitionDto.Line();
                l.setId(it.getId());
                l.setProductId(it.getProductId());
                Product p = it.getProductId() == null ? null : products.get(it.getProductId());
                l.setProductName(p != null ? p.getProductName() : it.getDescription());
                l.setStockCode(p != null ? p.getStockCode() : null);
                l.setDescription(it.getDescription());
                l.setQuantity(it.getQuantity());
                l.setUnit(it.getUnit() != null ? it.getUnit() : (p != null ? p.getUnit() : null));
                if (p != null) {
                    l.setCurrentStock(p.getCurrentStock());
                    l.setAvailableStock(nz(p.getCurrentStock()).subtract(nz(p.getQtyReserved())));
                }
                l.setOrderedQuantity(it.getOrderedQuantity());
                l.setRemainingOrderQuantity(it.getRemainingOrderQuantity());
                l.setShortClosed(it.isShortClosed());
                d.getItems().add(l);
            }
        }
        return d;
    }

    private static String blankNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
