package com.serp.service;

import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.vansales.ReconciliationStatus;
import com.serp.domain.vansales.Vehicle;
import com.serp.domain.vansales.VehicleReconciliation;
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

    public VehicleReconciliationService(
            VehicleRepository vehicleRepository,
            VehicleReconciliationRepository vehicleReconciliationRepository,
            StockMovementService stockMovementService) {
        this.vehicleRepository = vehicleRepository;
        this.vehicleReconciliationRepository = vehicleReconciliationRepository;
        this.stockMovementService = stockMovementService;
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
                .orElseThrow(() -> new IllegalArgumentException("Arac bulunamadi: id=" + vehicleId));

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

        if (discrepancy.signum() > 0) {
            // Yuklenen, satilan+iade edilenden fazla: kayitlarda gorunmeyen eksik -> stoktan dusulur.
            stockMovementService.recordOut(
                    companyId, productId, vehicle.getWarehouseId(), StockMovementType.ARAC_MUTABAKAT_DUZELTME,
                    saved.getId(), discrepancy.abs(), null);
        } else if (discrepancy.signum() < 0) {
            // Satilan+iade edilen, yuklenenden fazla gorunuyor: stok yukari duzeltilir.
            stockMovementService.recordIn(
                    companyId, productId, vehicle.getWarehouseId(), StockMovementType.ARAC_MUTABAKAT_DUZELTME,
                    saved.getId(), discrepancy.abs(), null);
        }

        return saved;
    }
}
