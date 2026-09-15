package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockLot;
import com.serp.repository.StockLotRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001/002/003]) - Seri No / Lot-Parti / SKT takibi.
 * {@code product.trackingType} NONE dışındaysa stok giriş/çıkışları burada da lot bazında
 * işlenir; çıkışta lot verilmezse {@code INV_FEFO_ENFORCE} ile FEFO (ilk biten ilk çıkar)
 * uygulanır, {@code INV_BLOCK_EXPIRED_SALE} ile SKT'si geçmiş parti çıkışı engellenir - bkz.
 * PROGRESS madde 208: bu engel yalnızca AÇIKÇA seçilmiş (explicitLotNo/explicitSerialNo) bir
 * partide sert biçimde uygulanır; OTOMATİK FEFO seçiminde süresi geçmiş bir parti sırayla
 * karşılaşılsa bile İŞLEM İPTAL EDİLMEZ, o parti ATLANIR - sonraki geçerli partiler talep
 * edilen miktarı karşılıyorsa çıkış normal devam eder.
 *
 * <p>Bu servis {@code currentStock}/{@code WarehouseStock} toplamlarını YÖNETMEZ (onu {@link
 * StockMovementService} yapar) - yalnızca aynı miktarın lot kırılımını tutar; iki toplam
 * birbirine eşit kalır.
 */
@Service
public class StockLotService {

    private final StockLotRepository stockLotRepository;
    private final SystemParameterService systemParameterService;

    public StockLotService(StockLotRepository stockLotRepository, SystemParameterService systemParameterService) {
        this.stockLotRepository = stockLotRepository;
        this.systemParameterService = systemParameterService;
    }

    public boolean isTracked(Product product) {
        return product != null && product.getTrackingType() != null && !"NONE".equals(product.getTrackingType());
    }

    private boolean expiryRequired(Product product) {
        return product != null && "LOT_EXPIRY".equals(product.getTrackingType());
    }

    /** Mal girişinde lotu oluşturur/artırır. */
    @Transactional
    public StockLot receive(Long companyId, Product product, Long warehouseId, BigDecimal qty,
            String lotNo, String serialNo, LocalDate productionDate, LocalDate expiryDate, String supplierBatchRef) {
        if (!isTracked(product) || qty == null || qty.signum() <= 0) {
            return null;
        }
        String type = product.getTrackingType();
        if (("LOT".equals(type) || "LOT_EXPIRY".equals(type)) && (lotNo == null || lotNo.isBlank())) {
            throw new BusinessRuleViolationException(
                    product.getProductName() + ": lot/parti takipli ürün - mal kabulünde Lot/Parti No zorunlu.");
        }
        if ("SERIAL".equals(type) && (serialNo == null || serialNo.isBlank())) {
            throw new BusinessRuleViolationException(
                    product.getProductName() + ": seri no takipli ürün - mal kabulünde Seri No zorunlu.");
        }
        if (expiryRequired(product) && expiryDate == null) {
            throw new BusinessRuleViolationException(
                    product.getProductName() + ": SKT takipli ürün - mal kabulünde Son Kullanma Tarihi zorunlu.");
        }
        // bkz. PROGRESS madde 182 - canlı bulgu (bug-hunting fork'u): seri no tek bir fiziksel
        // birimi temsil eder, LOT/LOT_EXPIRY'nin aksine "aynı satıra topla" davranışı burada
        // YANLIŞ - aynı seri no hâlâ stokta (qtyOnHand>0) iken tekrar mal kabulü mükerrer fiziksel
        // birim anlamına gelir ve reddedilir. Seri daha önce tüketilmişse (qtyOnHand=0, örn. satış
        // sonrası iade ile depoya dönüş) aynı seri no'ya tekrar giriş MEŞRUDUR.
        var existingLot = stockLotRepository
                .findIdentity(companyId, product.getId(), warehouseId, blankToNull(lotNo), blankToNull(serialNo));
        if ("SERIAL".equals(type) && existingLot.isPresent() && nz(existingLot.get().getQtyOnHand()).signum() > 0) {
            throw new BusinessRuleViolationException(
                    product.getProductName() + ": seri no '" + serialNo + "' zaten stokta - aynı seri no ile "
                            + "mükerrer mal kabulü yapılamaz.");
        }
        StockLot lot = existingLot
                .orElseGet(() -> {
                    StockLot l = new StockLot();
                    l.setCompanyId(companyId);
                    l.setProductId(product.getId());
                    l.setWarehouseId(warehouseId);
                    l.setLotNo(blankToNull(lotNo));
                    l.setSerialNo(blankToNull(serialNo));
                    l.setProductionDate(productionDate);
                    l.setExpiryDate(expiryDate);
                    l.setSupplierBatchRef(blankToNull(supplierBatchRef));
                    return l;
                });
        if (lot.getExpiryDate() == null && expiryDate != null) {
            lot.setExpiryDate(expiryDate);
        }
        lot.setQtyOnHand(nz(lot.getQtyOnHand()).add(qty));
        lot.setStatus("ACTIVE");
        return stockLotRepository.save(lot);
    }

    /** Çıkışta lotları düşer. {@code explicitLotNo} verilmezse FEFO (yalnız LOT/LOT_EXPIRY).
     * Döndürülen liste (lotNo, miktar) kırılımı - yevmiye/izlenebilirlik için.
     * @deprecated bkz. {@link #issue(Long, Product, Long, BigDecimal, String, String)} - SERIAL
     * takipli ürünlerde seri no'suz çağrı artık FEFO ile rastgele bir birim seçip sessizce
     * yanlış birimi düşürüyordu (PROGRESS madde 183 - canlı bulgu). */
    @Deprecated
    @Transactional
    public List<Consumption> issue(Long companyId, Product product, Long warehouseId, BigDecimal qty, String explicitLotNo) {
        return issue(companyId, product, warehouseId, qty, explicitLotNo, null);
    }

    /** Çıkışta lotları düşer. LOT/LOT_EXPIRY'de {@code explicitLotNo} verilmezse FEFO uygulanır.
     * SERIAL'de {@code explicitSerialNo} HER ZAMAN zorunludur - bir seri no TEK bir fiziksel
     * birimi temsil eder, FEFO/rastgele seçim burada anlamsız ve yanıltıcıdır (bkz. PROGRESS
     * madde 183 - canlı bulgu: kullanıcının seçtiği seri no sessizce başka bir birimle
     * değiştiriliyordu). Döndürülen liste (lotNo, miktar) kırılımı - yevmiye/izlenebilirlik için. */
    @Transactional
    public List<Consumption> issue(Long companyId, Product product, Long warehouseId, BigDecimal qty,
            String explicitLotNo, String explicitSerialNo) {
        if (!isTracked(product) || qty == null || qty.signum() <= 0) {
            return List.of();
        }
        String type = product.getTrackingType();
        boolean blockExpired = systemParameterService.getBoolean(companyId, "INV_BLOCK_EXPIRED_SALE", true);
        boolean fefo = systemParameterService.getBoolean(companyId, "INV_FEFO_ENFORCE", true);
        LocalDate today = LocalDate.now();

        // bkz. PROGRESS madde 208 - canlı bulgu: aşağıdaki döngüde süresi geçmiş bir parti
        // ANCAK kullanıcı/çağıran o partiyi AÇIKÇA seçtiyse (explicitLotNo/explicitSerialNo)
        // sert biçimde engellenir - o zaman "başka bir partiyle devam et" anlamsızdır, kullanıcı
        // SPESİFİK olarak o süresi geçmiş partiyi istemiştir. Otomatik FEFO seçiminde (aşağıdaki
        // autoFefo=true) ise süresi geçmiş bir parti FEFO sırasında karşılaşılsa bile İŞLEMİ
        // İPTAL ETMEK yerine ATLANIR - sonraki (geçerli) partiler yetiyorsa satış/çıkış normal
        // devam eder.
        boolean autoFefo = !"SERIAL".equals(type) && (explicitLotNo == null || explicitLotNo.isBlank());
        List<StockLot> candidates;
        if ("SERIAL".equals(type)) {
            if (explicitSerialNo == null || explicitSerialNo.isBlank()) {
                throw new BusinessRuleViolationException(
                        product.getProductName() + ": seri no takipli ürün - çıkışta Seri No seçilmeli.");
            }
            candidates = stockLotRepository.findFefo(companyId, product.getId(), warehouseId).stream()
                    .filter(l -> explicitSerialNo.equals(l.getSerialNo()))
                    .toList();
            if (candidates.isEmpty()) {
                throw new BusinessRuleViolationException(
                        product.getProductName() + ": '" + explicitSerialNo + "' seri no'lu birim stokta bulunamadı.");
            }
        } else if (explicitLotNo != null && !explicitLotNo.isBlank()) {
            candidates = stockLotRepository.findFefo(companyId, product.getId(), warehouseId).stream()
                    .filter(l -> explicitLotNo.equals(l.getLotNo()))
                    .toList();
            if (candidates.isEmpty()) {
                throw new BusinessRuleViolationException(
                        product.getProductName() + ": '" + explicitLotNo + "' lotunda kullanılabilir stok yok.");
            }
        } else {
            if (!fefo) {
                throw new BusinessRuleViolationException(
                        product.getProductName() + ": lot/parti takipli ürün - çıkışta Lot/Parti No seçilmeli (FEFO kapalı).");
            }
            candidates = stockLotRepository.findFefo(companyId, product.getId(), warehouseId);
        }

        BigDecimal remaining = qty;
        java.util.List<Consumption> out = new java.util.ArrayList<>();
        boolean anyExpiredSkipped = false;
        for (StockLot lot : candidates) {
            if (remaining.signum() <= 0) {
                break;
            }
            boolean expired = lot.getExpiryDate() != null && lot.getExpiryDate().isBefore(today);
            if (blockExpired && expired) {
                if (autoFefo) {
                    anyExpiredSkipped = true;
                    continue;
                }
                throw new BusinessRuleViolationException(
                        product.getProductName() + ": '" + lot.getLotNo() + "' lotunun son kullanma tarihi geçmiş ("
                                + lot.getExpiryDate() + ") - çıkış engellendi.");
            }
            BigDecimal take = remaining.min(lot.getQtyOnHand());
            lot.setQtyOnHand(lot.getQtyOnHand().subtract(take));
            if (lot.getQtyOnHand().signum() <= 0) {
                lot.setStatus("DEPLETED");
            }
            stockLotRepository.save(lot);
            out.add(new Consumption(lot.getId(), lot.getLotNo(), lot.getSerialNo(), lot.getExpiryDate(), take));
            remaining = remaining.subtract(take);
        }
        if (remaining.signum() > 0) {
            throw new BusinessRuleViolationException(
                    product.getProductName() + ": lot bazlı kullanılabilir stok yetersiz (eksik: " + remaining + ")"
                            + (anyExpiredSkipped ? " - süresi geçmiş parti(ler) FEFO dışında bırakıldı, göz ardı edildi." : "")
                            + ".");
        }
        return out;
    }

    public List<StockLot> lotsForProduct(Long companyId, Long productId) {
        return stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(companyId, productId);
    }

    public List<StockLot> expiringStock(Long companyId, Integer days) {
        int d = days != null ? days : systemParameterService.getInteger(companyId, "INV_EXPIRY_WARN_DAYS", 60);
        return stockLotRepository.findExpiringOrExpired(companyId, LocalDate.now().plusDays(d));
    }

    public record Consumption(Long lotId, String lotNo, String serialNo, LocalDate expiryDate, BigDecimal quantity) {}

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
