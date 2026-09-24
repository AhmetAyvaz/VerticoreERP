package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.vansales.ReconciliationStatus;
import com.serp.domain.vansales.Vehicle;
import com.serp.domain.vansales.VehicleReconciliation;
import com.serp.repository.ProductRepository;
import com.serp.repository.VehicleReconciliationRepository;
import com.serp.repository.VehicleRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gun sonu arac mutabakati ve fark tespitinde otomatik stok duzeltmesi
 * (bkz. serp-spec.md SS1.12 ve SS15 madde 4c). vehicle_reconciliations
 * tablosu urun kirilimi tasimadigindan (bkz. SS13), duzeltme hareketinin
 * hangi urune ait oldugu bu servise ayri bir parametre (productId) olarak
 * verilir; tek-urunlu rota/arac senaryolarinda dogrudan, coklu urunlu
 * senaryolarda urun basina bir cagriyla kullanilir.
 */
@Service
public class VehicleReconciliationService {

    private final VehicleRepository vehicleRepository;
    private final VehicleReconciliationRepository vehicleReconciliationRepository;
    private final StockMovementService stockMovementService;
    private final ProductRepository productRepository;
    private final StockLotService stockLotService;
    private final WarehouseLocationService warehouseLocationService;

    public VehicleReconciliationService(
            VehicleRepository vehicleRepository,
            VehicleReconciliationRepository vehicleReconciliationRepository,
            StockMovementService stockMovementService,
            ProductRepository productRepository,
            StockLotService stockLotService,
            WarehouseLocationService warehouseLocationService) {
        this.vehicleRepository = vehicleRepository;
        this.vehicleReconciliationRepository = vehicleReconciliationRepository;
        this.stockMovementService = stockMovementService;
        this.productRepository = productRepository;
        this.stockLotService = stockLotService;
        this.warehouseLocationService = warehouseLocationService;
    }

    @Transactional
    public VehicleReconciliation reconcile(
            Long companyId,
            Long vehicleId,
            Long productId,
            LocalDate reconciliationDate,
            BigDecimal loadedQuantity,
            BigDecimal soldQuantity,
            BigDecimal returnedQuantity,
            Long createdByUserId) {
        Vehicle vehicle = vehicleRepository
                .findById(vehicleId)
                .orElseThrow(() -> new IllegalArgumentException("Arac bulunamadı: id=" + vehicleId));

        BigDecimal accounted = soldQuantity.add(returnedQuantity);
        BigDecimal discrepancy = loadedQuantity.subtract(accounted);

        VehicleReconciliation reconciliation = new VehicleReconciliation();
        reconciliation.setCompanyId(companyId);
        reconciliation.setVehicleId(vehicleId);
        reconciliation.setReconciliationDate(reconciliationDate);
        reconciliation.setLoadedQuantity(loadedQuantity);
        reconciliation.setSoldQuantity(soldQuantity);
        reconciliation.setReturnedQuantity(returnedQuantity);
        reconciliation.setDiscrepancyQuantity(discrepancy);
        reconciliation.setCreatedBy(createdByUserId);
        reconciliation.setCreatedAt(LocalDateTime.now());
        reconciliation.setStatus(
                discrepancy.signum() == 0 ? ReconciliationStatus.RECONCILED : ReconciliationStatus.DISCREPANCY_CORRECTED);

        VehicleReconciliation saved = vehicleReconciliationRepository.save(reconciliation);

        // bkz. PROGRESS madde 191 - canlı bulgu (bug-hunting fork'u, 21. tur): bu servis lot/seri
        // takipli üründe stock_lots'a hiç dokunmuyordu - company-wide toplam doğru düzeltilse de
        // parti defteri kalıcı olarak yanlış kalıyordu.
        Product product = productRepository.findById(productId).orElse(null);
        if (discrepancy.signum() > 0) {
            // Yuklenen, satilan+iade edilenden fazla: kayitlarda gorunmeyen eksik -> stoktan dusulur.
            stockMovementService.recordOut(
                    companyId, productId, vehicle.getWarehouseId(), StockMovementType.ARAC_MUTABAKAT_DUZELTME,
                    saved.getId(), discrepancy.abs(), null);
            // bkz. PROGRESS madde 201 - canlı bulgu (bug-hunting fork'u, 29. tur): madde 171'in
            // deseni bu serviste de hiç uygulanmamıştı - lokasyon takipli araç deposunda mutabakat
            // düzeltmesi sonrası GENEL lokasyon bakiyesi kalıcı şekilde senkron dışı kalıyordu.
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, vehicle.getWarehouseId(), productId, discrepancy.abs().negate());
            // Eksik miktarın HANGİ partiden kaynaklandığı bilinmiyor (mutabakat üründen belirli bir
            // parti izlemez) - FEFO ile düşülür, İrsaliye/Fatura'daki AYNI "seçilmezse FEFO" ilkesi.
            if (stockLotService.isTracked(product)) {
                stockLotService.issue(companyId, product, vehicle.getWarehouseId(), discrepancy.abs(), null);
            }
        } else if (discrepancy.signum() < 0) {
            // Satilan+iade edilen, yuklenenden fazla gorunuyor: stok yukari duzeltilir.
            if (stockLotService.isTracked(product)) {
                // Fazla miktarın HANGİ partiye/seriye ait olduğu bilinmiyor - lot/seri takipli
                // üründe kaynaksız bir "hayalet" parti/seri OLUŞTURULMAZ (madde 183/185'in "rastgele
                // seçim yerine açık hata" ilkesiyle tutarlı); düzeltme Stok Fişi (OPENING/COUNT_DIFF)
                // üzerinden GERÇEK bir lot/seri belirtilerek yapılmalıdır.
                throw new BusinessRuleViolationException(
                        (product != null ? product.getProductName() : ("Urun #" + productId))
                                + " lot/seri takipli - arac mutabakati POZİTİF fazla (stok artışı) için"
                                + " otomatik parti/seri atanamaz. Bu duzeltmeyi Stok Fişi (Sayım Fazlası)"
                                + " ekranindan GERÇEK lot/seri no belirterek yapin.");
            }
            stockMovementService.recordIn(
                    companyId, productId, vehicle.getWarehouseId(), StockMovementType.ARAC_MUTABAKAT_DUZELTME,
                    saved.getId(), discrepancy.abs(), null);
            // bkz. PROGRESS madde 201 - yukarıdaki recordOut dalıyla simetrik.
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, vehicle.getWarehouseId(), productId, discrepancy.abs());
        }

        return saved;
    }
}
