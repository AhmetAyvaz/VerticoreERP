package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockCostLayer;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockCostLayerRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009 / TC-DEPO-061]) - gerçek stok maliyet motoru.
 * {@code INV_VALUATION_METHOD} parametresine göre:
 * <ul>
 *   <li><b>WEIGHTED_AVERAGE</b> (varsayılan): her mal girişinde {@code product.movingAvgCost}
 *       yeniden hesaplanır; çıkış maliyeti = o anki hareketli ortalama.</li>
 *   <li><b>FIFO</b>: her giriş bir {@code stock_cost_layers} katmanı; çıkışta en eski katmandan
 *       tüketilir, çıkış maliyeti tüketilen katmanların ağırlıklı ortalaması.</li>
 *   <li><b>LAST_PURCHASE_PRICE</b>: geriye-uyum modu - çıkış maliyeti = {@code product.lastCost}
 *       (eski davranış).</li>
 * </ul>
 * Bu servis {@code current_stock}/{@code WarehouseStock} miktarlarını YÖNETMEZ ({@link
 * StockMovementService}); yalnızca maliyeti izler.
 */
@Service
public class StockCostService {

    private static final int SCALE = 4;

    private final ProductRepository productRepository;
    private final StockCostLayerRepository layerRepository;
    private final SystemParameterService systemParameterService;
    private final com.serp.repository.WarehouseStockRepository warehouseStockRepository;

    public StockCostService(ProductRepository productRepository, StockCostLayerRepository layerRepository,
            SystemParameterService systemParameterService,
            com.serp.repository.WarehouseStockRepository warehouseStockRepository) {
        this.productRepository = productRepository;
        this.layerRepository = layerRepository;
        this.systemParameterService = systemParameterService;
        this.warehouseStockRepository = warehouseStockRepository;
    }

    public String method(Long companyId) {
        return systemParameterService.getString(companyId, "INV_VALUATION_METHOD", "WEIGHTED_AVERAGE");
    }

    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - depo-bazlı maliyet açık mı. */
    public boolean perWarehouse(Long companyId) {
        return systemParameterService.getBoolean(companyId, "INV_COST_PER_WAREHOUSE", false);
    }

    /** Mal girişi: hareketli ortalama + son maliyet güncellenir; FIFO ise katman açılır.
     * {@code unitCost} verilmezse mevcut ortalama kullanılır. Döndürülen değer güncel ortalama. */
    @Transactional
    public BigDecimal recordInbound(Long companyId, Long productId, Long warehouseId, Long movementId,
            BigDecimal qty, BigDecimal unitCost, BigDecimal qtyBeforeMovement) {
        if (productId == null || qty == null || qty.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        Product p = productRepository.findByIdForUpdate(productId).orElse(null);
        if (p == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal inCost = (unitCost != null && unitCost.signum() > 0) ? unitCost : nz(p.getMovingAvgCost());
        BigDecimal oldQty = nz(qtyBeforeMovement).max(BigDecimal.ZERO);
        BigDecimal oldAvg = nz(p.getMovingAvgCost());
        BigDecimal newAvg = oldQty.add(qty).signum() == 0
                ? inCost
                : oldQty.multiply(oldAvg).add(qty.multiply(inCost)).divide(oldQty.add(qty), SCALE, RoundingMode.HALF_UP);
        p.setMovingAvgCost(newAvg);
        p.setLastCost(inCost);
        productRepository.save(p);

        // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - depo-bazlı hareketli ortalama.
        // bkz. PROGRESS madde 202 - canlı bulgu: eskiden find()+entity+save() kalıbı kullanılırdı
        // - aynı transaction içinde aynı ürün/depo için birden fazla mal girişi (ör. aynı ürünün
        // iki kalemi tek faturada) olduğunda, save() önceki (bayat) entity'nin quantity alanını
        // geri yazarak applyQuantityDelta'nın (StockMovementService, bu çağrıdan HEMEN ÖNCE
        // adjustProductStock ile) artırdığı miktarı SİLİYORDU (kalıcı stok kaybı). Artık skaler
        // projeksiyonla okunur, yalnızca maliyet kolonlarını hedefleyen dar bir UPDATE ile
        // yazılır - quantity'ye HİÇ dokunulmaz (bkz. WarehouseStockRepository#updateCost javadoc).
        if (perWarehouse(companyId) && warehouseId != null) {
            warehouseStockRepository.findCurrentQuantity(companyId, productId, warehouseId).ifPresent(currentQty -> {
                BigDecimal wOld = nz(currentQty).subtract(qty).max(BigDecimal.ZERO); // giriş SONRASI qty kaydedilmiş olabilir
                BigDecimal priorAvg = warehouseStockRepository.findCurrentMovingAvgCost(companyId, productId, warehouseId).orElse(BigDecimal.ZERO);
                BigDecimal wAvg = wOld.add(qty).signum() == 0 ? inCost
                        : wOld.multiply(nz(priorAvg)).add(qty.multiply(inCost))
                                .divide(wOld.add(qty), SCALE, RoundingMode.HALF_UP);
                warehouseStockRepository.updateCost(companyId, productId, warehouseId, wAvg, inCost);
            });
        }

        if ("FIFO".equalsIgnoreCase(method(companyId))) {
            StockCostLayer layer = new StockCostLayer();
            layer.setCompanyId(companyId);
            layer.setProductId(productId);
            layer.setWarehouseId(warehouseId);
            layer.setSourceMovementId(movementId);
            layer.setQtyInitial(qty);
            layer.setQtyRemaining(qty);
            layer.setUnitCost(inCost);
            layerRepository.save(layer);
        }
        return newAvg;
    }

    /** {@link #consumeOutbound(Long, Long, Long, BigDecimal)} - depo bilgisi olmadan (şirket geneli). */
    @Transactional
    public BigDecimal consumeOutbound(Long companyId, Long productId, BigDecimal qty) {
        return consumeOutbound(companyId, productId, null, qty);
    }

    /** Mal çıkışı: yönteme göre birim maliyet döndürür; FIFO ise katmanlar tüketilir. */
    @Transactional
    public BigDecimal consumeOutbound(Long companyId, Long productId, Long warehouseId, BigDecimal qty) {
        if (productId == null || qty == null || qty.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        Product p = productRepository.findById(productId).orElse(null);
        if (p == null) {
            return BigDecimal.ZERO;
        }
        String m = method(companyId);
        boolean pw = perWarehouse(companyId) && warehouseId != null;
        if ("LAST_PURCHASE_PRICE".equalsIgnoreCase(m)) {
            if (pw) {
                // bkz. PROGRESS madde 202 - skaler projeksiyon (bkz. recordInbound yorumu) -
                // entity find() kullanılmaz, aynı transaction içindeki native maliyet
                // yazımlarından (updateCost) hemen sonra bile her zaman GÜNCEL değeri okur.
                BigDecimal lastCost = warehouseStockRepository.findCurrentLastCost(companyId, productId, warehouseId).orElse(null);
                if (lastCost != null && lastCost.signum() > 0) {
                    return lastCost;
                }
            }
            return positiveOr(nz(p.getLastCost()), nz(p.getPurchasePrice()));
        }
        if ("FIFO".equalsIgnoreCase(m)) {
            BigDecimal remaining = qty;
            BigDecimal totalCost = BigDecimal.ZERO;
            BigDecimal consumed = BigDecimal.ZERO;
            List<StockCostLayer> layers = pw
                    ? layerRepository.findOpenFifo(companyId, productId).stream()
                            .filter(l -> warehouseId.equals(l.getWarehouseId())).toList()
                    : layerRepository.findOpenFifo(companyId, productId);
            for (StockCostLayer l : layers) {
                if (remaining.signum() <= 0) {
                    break;
                }
                BigDecimal take = remaining.min(l.getQtyRemaining());
                l.setQtyRemaining(l.getQtyRemaining().subtract(take));
                layerRepository.save(l);
                totalCost = totalCost.add(take.multiply(l.getUnitCost()));
                consumed = consumed.add(take);
                remaining = remaining.subtract(take);
            }
            if (remaining.signum() > 0) {
                // katman yetersiz (eksi stok / geçmiş veri) - kalanı ortalama maliyetle
                totalCost = totalCost.add(remaining.multiply(positiveOr(nz(p.getMovingAvgCost()), nz(p.getPurchasePrice()))));
                consumed = consumed.add(remaining);
            }
            return consumed.signum() == 0 ? BigDecimal.ZERO
                    : totalCost.divide(consumed, SCALE, RoundingMode.HALF_UP);
        }
        // WEIGHTED_AVERAGE
        if (pw) {
            // bkz. PROGRESS madde 202 - skaler projeksiyon (bkz. recordInbound yorumu).
            BigDecimal wAvg = warehouseStockRepository.findCurrentMovingAvgCost(companyId, productId, warehouseId).orElse(null);
            if (wAvg != null && wAvg.signum() > 0) {
                return wAvg;
            }
        }
        return positiveOr(nz(p.getMovingAvgCost()), nz(p.getPurchasePrice()));
    }

    /** bkz. PROGRESS madde 170 - canlı bulgu: WMS staging'e ertelenen bir çıkışta ({@code
     * SalesInvoiceService#approve}), gerçek {@link #consumeOutbound} bu anda ÇAĞRILMADIĞINDAN
     * (fiziki çıkış Sevkiyat tamamlanınca olacak) kalemin {@code unitCost}'unu ONAY ANINDA en
     * isabetli tahminle doldurmak için salt-okunur bir "şu an bu ürün/depo için maliyet ne olurdu"
     * anlık görüntüsü döner - {@link #consumeOutbound}'un aksine FIFO katmanlarını TÜKETMEZ (gerçek
     * tüketimi WMS tamamlandığında {@code consumeOutbound} zaten yapacak); FIFO yönteminde bu
     * yüzden şirket-geneli ortalamaya düşülür (belgelenmiş yaklaşıklık - aynı madde 168 kısıtı:
     * WMS'in faturaya geri dönüp bu alanı sonradan düzeltecek bir yolu yok). */
    public BigDecimal peekOutboundCost(Long companyId, Long productId, Long warehouseId) {
        Product p = productRepository.findById(productId).orElse(null);
        if (p == null) {
            return BigDecimal.ZERO;
        }
        String m = method(companyId);
        boolean pw = perWarehouse(companyId) && warehouseId != null;
        if (pw) {
            // bkz. PROGRESS madde 202 - skaler projeksiyon (bkz. recordInbound yorumu).
            if ("LAST_PURCHASE_PRICE".equalsIgnoreCase(m)) {
                BigDecimal lastCost = warehouseStockRepository.findCurrentLastCost(companyId, productId, warehouseId).orElse(null);
                if (lastCost != null && lastCost.signum() > 0) {
                    return lastCost;
                }
            }
            if (!"FIFO".equalsIgnoreCase(m)) {
                BigDecimal wAvg = warehouseStockRepository.findCurrentMovingAvgCost(companyId, productId, warehouseId).orElse(null);
                if (wAvg != null && wAvg.signum() > 0) {
                    return wAvg;
                }
            }
        }
        if ("LAST_PURCHASE_PRICE".equalsIgnoreCase(m)) {
            return positiveOr(nz(p.getLastCost()), nz(p.getPurchasePrice()));
        }
        return positiveOr(nz(p.getMovingAvgCost()), nz(p.getPurchasePrice()));
    }

    /** Dönem-sonu / anlık stok değerleme (yöntem bazlı). */
    public List<ValuationRow> valuation(Long companyId) {
        String m = method(companyId);
        List<ValuationRow> rows = new ArrayList<>();
        for (Product p : productRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            BigDecimal qty = nz(p.getCurrentStock());
            if (qty.signum() == 0) {
                continue;
            }
            BigDecimal unitCost;
            if ("FIFO".equalsIgnoreCase(m)) {
                BigDecimal tot = BigDecimal.ZERO;
                BigDecimal q = BigDecimal.ZERO;
                for (StockCostLayer l : layerRepository.findOpenFifo(companyId, p.getId())) {
                    tot = tot.add(l.getQtyRemaining().multiply(l.getUnitCost()));
                    q = q.add(l.getQtyRemaining());
                }
                unitCost = q.signum() == 0 ? positiveOr(nz(p.getMovingAvgCost()), nz(p.getPurchasePrice()))
                        : tot.divide(q, SCALE, RoundingMode.HALF_UP);
            } else if ("LAST_PURCHASE_PRICE".equalsIgnoreCase(m)) {
                unitCost = positiveOr(nz(p.getLastCost()), nz(p.getPurchasePrice()));
            } else {
                unitCost = positiveOr(nz(p.getMovingAvgCost()), nz(p.getPurchasePrice()));
            }
            rows.add(new ValuationRow(p.getId(), p.getStockCode(), p.getProductName(), qty, unitCost,
                    qty.multiply(unitCost).setScale(2, RoundingMode.HALF_UP)));
        }
        return rows;
    }

    public record ValuationRow(Long productId, String stockCode, String productName,
            BigDecimal quantity, BigDecimal unitCost, BigDecimal totalValue) {}

    private static BigDecimal positiveOr(BigDecimal primary, BigDecimal fallback) {
        return primary != null && primary.signum() > 0 ? primary : nz(fallback);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
