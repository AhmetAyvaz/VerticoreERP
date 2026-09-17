package com.serp.service.pricing;

import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.PriceList;
import com.serp.domain.pricing.PriceListItem;
import com.serp.domain.pricing.PricingEnums.PriceListStatus;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.repository.PriceListItemRepository;
import com.serp.repository.PriceListRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.web.dto.pricing.PricingAdminDtos.BatchUpdateRequest;
import com.serp.web.dto.pricing.PricingAdminDtos.BatchUpdateResult;
import com.serp.web.dto.pricing.PricingAdminDtos.PriceListDto;
import com.serp.web.dto.pricing.PricingAdminDtos.PriceListItemDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 126 FAZ 4 - Fiyat Listesi CRUD + kademeli satırlar + toplu güncelleme. */
@Service
public class PriceListService {

    private final PriceListRepository priceListRepository;
    private final PriceListItemRepository itemRepository;
    private final ProductRepository productRepository;
    private final PricingCurrencyService currencyService;

    public PriceListService(
            PriceListRepository priceListRepository,
            PriceListItemRepository itemRepository,
            ProductRepository productRepository,
            PricingCurrencyService currencyService) {
        this.priceListRepository = priceListRepository;
        this.itemRepository = itemRepository;
        this.productRepository = productRepository;
        this.currencyService = currencyService;
    }

    @Transactional(readOnly = true)
    public List<PriceListDto> list(Long companyId) {
        return priceListRepository.findByCompanyIdAndIsDeletedFalseOrderByPriorityDescIdDesc(companyId).stream()
                .map(pl -> toDto(pl, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public PriceListDto get(Long companyId, Long id) {
        PriceList pl = priceListRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Fiyat listesi bulunamadı: " + id));
        return toDto(pl, true);
    }

    @Transactional
    public PriceListDto create(Long companyId, PriceListDto dto) {
        String code = resolveCode(companyId, dto);
        if (priceListRepository.existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(companyId, code)) {
            throw new BusinessRuleViolationException("Bu kod ile bir fiyat listesi zaten var: " + code);
        }
        PriceList pl = new PriceList();
        pl.setCompanyId(companyId);
        apply(pl, dto);
        pl.setCode(code);
        pl.setCreatedAt(LocalDateTime.now());
        pl.setUpdatedAt(LocalDateTime.now());
        PriceList saved = priceListRepository.save(pl);
        replaceItems(companyId, saved.getId(), dto.getItems());
        return get(companyId, saved.getId());
    }

    @Transactional
    public PriceListDto update(Long companyId, Long id, PriceListDto dto) {
        PriceList pl = priceListRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Fiyat listesi bulunamadı: " + id));
        apply(pl, dto);
        pl.setUpdatedAt(LocalDateTime.now());
        priceListRepository.save(pl);
        if (dto.getItems() != null) {
            replaceItems(companyId, id, dto.getItems());
        }
        return get(companyId, id);
    }

    @Transactional
    public PriceListDto setStatus(Long companyId, Long id, String status) {
        PriceList pl = priceListRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Fiyat listesi bulunamadı: " + id));
        PriceListStatus target = PriceListStatus.valueOf(status.trim().toUpperCase());
        if (target == PriceListStatus.EXPIRED) {
            throw new BusinessRuleViolationException("EXPIRED durumu elle atanamaz (valid_to geçmişte ise otomatik).");
        }
        pl.setStatus(target);
        pl.setUpdatedAt(LocalDateTime.now());
        return toDto(priceListRepository.save(pl), false);
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        PriceList pl = priceListRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Fiyat listesi bulunamadı: " + id));
        pl.setIsDeleted(true);
        pl.setUpdatedAt(LocalDateTime.now());
        priceListRepository.save(pl);
    }

    /** spec §9 - toplu zam/iskonto/kur. */
    @Transactional
    public BatchUpdateResult batchUpdate(Long companyId, BatchUpdateRequest req) {
        PriceList pl = priceListRepository.findByIdAndCompanyIdAndIsDeletedFalse(req.getPriceListId(), companyId)
                .orElseThrow(() -> new IllegalArgumentException("Fiyat listesi bulunamadı: " + req.getPriceListId()));
        Set<Long> filter = (req.getProductIds() == null || req.getProductIds().isEmpty())
                ? null : Set.copyOf(req.getProductIds());
        List<PriceListItem> items = itemRepository.findByPriceListId(pl.getId()).stream()
                .filter(it -> filter == null || filter.contains(it.getProductId()))
                .toList();
        String op = req.getOperation() == null ? "" : req.getOperation().trim().toUpperCase();
        LocalDate today = LocalDate.now();
        int n = 0;
        for (PriceListItem it : items) {
            switch (op) {
                case "INCREASE_PERCENT" -> it.setUnitPrice(scale(it.getUnitPrice().multiply(
                        BigDecimal.ONE.add(nz(req.getPercent()).divide(new BigDecimal("100"), 10, RoundingMode.HALF_UP)))));
                case "DECREASE_PERCENT" -> it.setUnitPrice(scale(it.getUnitPrice().multiply(
                        BigDecimal.ONE.subtract(nz(req.getPercent()).divide(new BigDecimal("100"), 10, RoundingMode.HALF_UP)))));
                case "SET_FROM_PRODUCT_CARD" -> {
                    Product p = productRepository.findById(it.getProductId()).orElse(null);
                    if (p != null) {
                        it.setUnitPrice(scale(nz(pl.getPriceType() == PriceType.SALES ? p.getSalesPrice() : p.getPurchasePrice())));
                    }
                }
                case "CONVERT_CURRENCY" -> {
                    String to = req.getTargetCurrency() == null ? pl.getCurrency() : req.getTargetCurrency().toUpperCase();
                    it.setUnitPrice(scale(currencyService.convert(companyId, it.getUnitPrice(), it.getCurrency(), to, today)));
                    it.setCurrency(to);
                }
                default -> throw new BusinessRuleViolationException("Geçersiz toplu işlem: " + req.getOperation());
            }
            n++;
        }
        itemRepository.saveAll(items);
        return new BatchUpdateResult(n, n + " satır güncellendi (" + op + ").");
    }

    // ── internal ────────────────────────────────────────────────────────────

    private void replaceItems(Long companyId, Long priceListId, List<PriceListItemDto> dtos) {
        itemRepository.deleteByPriceListId(priceListId);
        itemRepository.flush();
        if (dtos == null || dtos.isEmpty()) {
            return;
        }
        List<PriceListItem> built = new java.util.ArrayList<>();
        for (PriceListItemDto d : dtos) {
            if (d.getProductId() == null || d.getUnitPrice() == null) {
                throw new BusinessRuleViolationException("Fiyat listesi satırında ürün ve birim fiyat zorunludur.");
            }
            productRepository.findById(d.getProductId())
                    .filter(p -> companyId.equals(p.getCompanyId()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Ürün bulunamadı: id=" + d.getProductId()));
            BigDecimal min = d.getMinimumQuantity() == null ? BigDecimal.ONE : d.getMinimumQuantity();
            if (d.getMaximumQuantity() != null && d.getMaximumQuantity().compareTo(min) < 0) {
                throw new BusinessRuleViolationException("Maksimum miktar minimumdan küçük olamaz (ürün " + d.getProductId() + ").");
            }
            // bkz. PROGRESS madde 158 F6 (spec §3 S9) - açık 0.00 fiyat ancak "Bedelsiz (FOC)"
            // işaretliyken kabul edilir; aksi halde yanlışlıkla girilmiş sayılıp reddedilir.
            boolean foc = Boolean.TRUE.equals(d.getIsFoc());
            if (d.getUnitPrice().signum() < 0) {
                throw new BusinessRuleViolationException("Fiyat negatif olamaz (ürün " + d.getProductId() + ").");
            }
            if (d.getUnitPrice().signum() == 0 && !foc) {
                throw new BusinessRuleViolationException("Ürün " + d.getProductId() + " için 0,00 fiyat girildi. "
                        + "Bedelsiz (FOC) kalem ise 'Bedelsiz' kutusunu işaretleyin; değilse geçerli bir fiyat girin.");
            }
            PriceListItem it = new PriceListItem();
            it.setPriceListId(priceListId);
            it.setProductId(d.getProductId());
            it.setUnit(d.getUnit() == null || d.getUnit().isBlank() ? null : d.getUnit().trim());
            it.setMinimumQuantity(min);
            it.setMaximumQuantity(d.getMaximumQuantity());
            it.setUnitPrice(d.getUnitPrice());
            it.setCurrency(d.getCurrency() == null || d.getCurrency().isBlank() ? "TRY" : d.getCurrency().trim().toUpperCase());
            it.setIsFoc(foc);
            built.add(it);
        }
        validateNoTierOverlap(built);
        itemRepository.saveAll(built);
    }

    /**
     * bkz. PROGRESS madde 131 (test.md GAP-11) - aynı (ürün, birim) için kademe satırlarının
     * [minimumQuantity, maximumQuantity] aralıkları çakışamaz; açık üst-sınır (max = null)
     * yalnızca en yüksek min'e sahip son kademede olabilir. Çakışma → belirsiz kademe fiyatı.
     */
    private void validateNoTierOverlap(List<PriceListItem> items) {
        Map<String, List<PriceListItem>> byProductUnit = new java.util.LinkedHashMap<>();
        for (PriceListItem it : items) {
            String key = it.getProductId() + "|" + (it.getUnit() == null ? "" : it.getUnit().toLowerCase());
            byProductUnit.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(it);
        }
        for (List<PriceListItem> group : byProductUnit.values()) {
            if (group.size() < 2) {
                continue;
            }
            group.sort(java.util.Comparator.comparing(PriceListItem::getMinimumQuantity));
            for (int i = 0; i < group.size() - 1; i++) {
                PriceListItem cur = group.get(i);
                PriceListItem next = group.get(i + 1);
                BigDecimal curMax = cur.getMaximumQuantity();
                if (curMax == null || curMax.compareTo(next.getMinimumQuantity()) >= 0) {
                    throw new BusinessRuleViolationException(
                            "Ürün " + cur.getProductId() + " için kademe aralıkları çakışıyor: ["
                                    + cur.getMinimumQuantity() + "," + (curMax == null ? "∞" : curMax) + "] ile ["
                                    + next.getMinimumQuantity() + ",…]. Kademeler kesişmeyen aralıklar olmalı.");
                }
            }
        }
    }

    private void apply(PriceList pl, PriceListDto dto) {
        if (dto.getName() != null) {
            pl.setName(dto.getName().trim());
        }
        if (pl.getName() == null || pl.getName().isBlank()) {
            throw new BusinessRuleViolationException("Fiyat listesi adı zorunludur.");
        }
        if (dto.getPriceType() != null) {
            pl.setPriceType(PriceType.valueOf(dto.getPriceType().trim().toUpperCase()));
        }
        if (pl.getPriceType() == null) {
            throw new BusinessRuleViolationException("Fiyat tipi (SALES/PURCHASE) zorunludur.");
        }
        pl.setCurrency(dto.getCurrency() == null || dto.getCurrency().isBlank() ? "TRY" : dto.getCurrency().trim().toUpperCase());
        pl.setValidFrom(dto.getValidFrom() != null ? dto.getValidFrom() : LocalDateTime.now());
        pl.setValidTo(dto.getValidTo());
        if (dto.getStatus() != null) {
            PriceListStatus s = PriceListStatus.valueOf(dto.getStatus().trim().toUpperCase());
            if (s != PriceListStatus.EXPIRED) {
                pl.setStatus(s);
            }
        }
        if (dto.getPriority() != null) {
            pl.setPriority(dto.getPriority());
        }
        if (dto.getIsDefault() != null) {
            pl.setIsDefault(dto.getIsDefault());
        }
        // bkz. PROGRESS madde 158 F3 - sabit kur kilidi (null = temizle / günlük kur).
        if (dto.getFixedExchangeRate() != null && dto.getFixedExchangeRate().signum() <= 0) {
            throw new BusinessRuleViolationException("Sabit kur pozitif olmalıdır (boş bırakılırsa günlük kur kullanılır).");
        }
        pl.setFixedExchangeRate(dto.getFixedExchangeRate());
        if (dto.getVatIncluded() != null) {
            pl.setVatIncluded(dto.getVatIncluded());
        }
    }

    private PriceListDto toDto(PriceList pl, boolean withItems) {
        PriceListDto d = new PriceListDto();
        d.setId(pl.getId());
        d.setCode(pl.getCode());
        d.setName(pl.getName());
        d.setPriceType(pl.getPriceType().name());
        d.setCurrency(pl.getCurrency());
        d.setValidFrom(pl.getValidFrom());
        d.setValidTo(pl.getValidTo());
        d.setStatus(effectiveStatus(pl).name());
        d.setPriority(pl.getPriority());
        d.setIsDefault(pl.getIsDefault());
        d.setFixedExchangeRate(pl.getFixedExchangeRate());
        d.setVatIncluded(pl.getVatIncluded());
        d.setItemCount((int) itemRepository.countByPriceListId(pl.getId()));
        if (withItems) {
            List<PriceListItem> items = itemRepository.findByPriceListIdOrderByProductIdAscMinimumQuantityAsc(pl.getId());
            Map<Long, Product> pById = productRepository.findAllById(
                    items.stream().map(PriceListItem::getProductId).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(Product::getId, Function.identity()));
            d.setItems(items.stream().map(it -> {
                PriceListItemDto x = new PriceListItemDto();
                x.setId(it.getId());
                x.setProductId(it.getProductId());
                Product p = pById.get(it.getProductId());
                x.setProductName(p != null ? p.getProductName() : null);
                x.setStockCode(p != null ? p.getStockCode() : null);
                x.setUnit(it.getUnit());
                x.setMinimumQuantity(it.getMinimumQuantity());
                x.setMaximumQuantity(it.getMaximumQuantity());
                x.setUnitPrice(it.getUnitPrice());
                x.setCurrency(it.getCurrency());
                x.setIsFoc(it.getIsFoc());
                return x;
            }).collect(Collectors.toCollection(java.util.ArrayList::new)));
        }
        return d;
    }

    /** valid_to geçmişte ise (ve DRAFT değilse) EXPIRED göster - fiziksel status'a dokunmadan. */
    private PriceListStatus effectiveStatus(PriceList pl) {
        if (pl.getStatus() == PriceListStatus.DRAFT) {
            return PriceListStatus.DRAFT;
        }
        // bkz. test.md CODE-09 - gün-bazlı: valid_to bugünse GÜN SONUNA kadar hâlâ geçerli.
        if (com.serp.service.pricing.PricingValidityWindow.isExpiredAsOf(pl.getValidTo(), LocalDate.now())) {
            return PriceListStatus.EXPIRED;
        }
        return pl.getStatus();
    }

    /**
     * bkz. PROGRESS madde 158 (kullanıcı direktifi) — "Kod" elle girilmez; yeni kayıtta otomatik
     * benzersiz kod üretilir ({@code PRC-{yıl}-{6 hane}}). İstemci yine de bir kod gönderirse
     * (dış sistem / içe aktarma) o korunur.
     */
    private String resolveCode(Long companyId, PriceListDto dto) {
        if (dto.getCode() != null && !dto.getCode().isBlank()) {
            return dto.getCode().trim();
        }
        String prefix = "PRC-" + java.time.Year.now().getValue() + "-";
        long base = priceListRepository.countByCompanyIdAndCodeStartingWithIgnoreCase(companyId, prefix);
        for (int i = 1; i <= 100000; i++) {
            String candidate = prefix + String.format("%06d", base + i);
            if (!priceListRepository.existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(companyId, candidate)) {
                return candidate;
            }
        }
        throw new BusinessRuleViolationException("Fiyat listesi kodu üretilemedi.");
    }

    private static BigDecimal scale(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v.setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
