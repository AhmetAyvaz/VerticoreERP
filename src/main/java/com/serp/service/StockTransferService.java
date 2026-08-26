package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.StockTransfer;
import com.serp.domain.inventory.StockTransferItem;
import com.serp.domain.inventory.StockTransferStatus;
import com.serp.domain.inventory.Warehouse;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockTransferRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.StockTransferDto;
import com.serp.web.dto.StockTransferItemDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "DEPO TRANSFER FİŞİ MİMARİSİ VE STOK BUTONLARI UI STANDARTLAŞTIRMASI" master promptu
 * bölüm 2/3/4 - Depolar Arası Transfer Fişi'nin iş mantığı. GÖREV'in 6 katı kuralı:
 * <ol>
 *   <li>Aynı Depo Engeli - {@link #create}'de doğrudan kontrol edilir.</li>
 *   <li>Eksi Stok Kontrolü (INV_ALLOW_NEGATIVE_STOCK) - AYRI bir kontrol YAZILMADI, bilinçli
 *       olarak {@link StockMovementService#recordOut}'a devredildi (o metod zaten BU parametreyi
 *       okuyup pessimistic lock altında uyguluyor - bkz. o sınıfın javadoc'u; aynı kuralı burada
 *       tekrar yazmak iki farklı yerde İKİ AYRI, potansiyel olarak SENKRONSUZ kopyaya yol açardı).</li>
 *   <li>Pozitif Miktar Kısıtı - {@link #create}'de doğrudan kontrol edilir.</li>
 *   <li>Atomik İşlem - {@link #create}/{@link #cancel} tek bir {@code @Transactional} metotta.</li>
 *   <li>Maliyet Eşitliği - çıkış VE giriş hareketine AYNI {@code item.getUnitCost()} değeri
 *       geçirilir (iki ayrı hesaplama YOK, tek bir kaynak).</li>
 *   <li>İptal Mantığı - {@link #cancel} iki bacağı da (TRANSFER_IPTAL, recordIn/recordOut ile
 *       ters yönde) geri alır.</li>
 * </ol>
 */
@Service
public class StockTransferService {

    private final StockTransferRepository stockTransferRepository;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final DocumentNumberingService documentNumberingService;

    public StockTransferService(
            StockTransferRepository stockTransferRepository,
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            StockMovementService stockMovementService,
            DocumentNumberingService documentNumberingService) {
        this.stockTransferRepository = stockTransferRepository;
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.documentNumberingService = documentNumberingService;
    }

    @Transactional
    public StockTransfer create(Long companyId, Long createdByUserId, StockTransferDto request) {
        if (request.getSourceWarehouseId() == null || request.getTargetWarehouseId() == null) {
            throw new BusinessRuleViolationException("Çıkış ve Giriş Deposu seçilmelidir.");
        }
        // Kural 1 - Aynı Depo Engeli.
        if (request.getSourceWarehouseId().equals(request.getTargetWarehouseId())) {
            throw new BusinessRuleViolationException("Çıkış Deposu ile Giriş Deposu aynı olamaz.");
        }
        Warehouse sourceWarehouse = warehouseRepository
                .findById(request.getSourceWarehouseId())
                .orElseThrow(() -> new BusinessRuleViolationException("Çıkış Deposu bulunamadı."));
        Warehouse targetWarehouse = warehouseRepository
                .findById(request.getTargetWarehouseId())
                .orElseThrow(() -> new BusinessRuleViolationException("Giriş Deposu bulunamadı."));
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessRuleViolationException("En az bir kalem eklenmelidir.");
        }

        StockTransfer transfer = new StockTransfer();
        transfer.setCompanyId(companyId);
        transfer.setTransferNumber(documentNumberingService.next("TRF", LocalDateTime.now().getYear(), stockTransferRepository.countByCompanyId(companyId) + 1));
        transfer.setTransferDate(request.getTransferDate() == null ? LocalDateTime.now() : request.getTransferDate());
        transfer.setSourceWarehouseId(sourceWarehouse.getId());
        transfer.setTargetWarehouseId(targetWarehouse.getId());
        transfer.setNotes(request.getNotes());
        transfer.setStatus(StockTransferStatus.COMPLETED);
        transfer.setCreatedBy(createdByUserId);
        transfer.setCreatedAt(LocalDateTime.now());

        List<StockTransferItem> items = new ArrayList<>();
        for (StockTransferItemDto itemDto : request.getItems()) {
            // Kural 3 - Pozitif Miktar Kısıtı.
            if (itemDto.getQuantity() == null || itemDto.getQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException("Transfer miktarı sıfırdan büyük olmalıdır.");
            }
            Product product = productRepository
                    .findById(itemDto.getProductId())
                    .orElseThrow(() -> new BusinessRuleViolationException("Ürün bulunamadı: id=" + itemDto.getProductId()));
            BigDecimal unitCost = itemDto.getUnitCost() != null ? itemDto.getUnitCost() : product.getPurchasePrice();

            StockTransferItem item = new StockTransferItem();
            item.setStockTransfer(transfer);
            item.setProductId(product.getId());
            item.setQuantity(itemDto.getQuantity());
            item.setUnitCost(unitCost);
            items.add(item);
        }
        transfer.getItems().addAll(items);
        StockTransfer saved = stockTransferRepository.save(transfer);

        // Kural 2/4/5 - stok hareketleri AYNI transaction içinde, AYNI unitCost ile işlenir.
        // Kural 2 (eksi stok BLOCK politikası) recordOut() içinde otomatik uygulanır - eğer
        // herhangi bir kalem yetersiz stok nedeniyle reddedilirse InsufficientStockException
        // fırlatılır ve @Transactional TÜM işlemi (daha önce işlenmiş kalemler dahil) rollback eder.
        for (StockTransferItem item : items) {
            stockMovementService.recordOut(
                    companyId, item.getProductId(), sourceWarehouse.getId(), StockMovementType.TRANSFER_OUT,
                    saved.getId(), item.getQuantity(), item.getUnitCost());
            stockMovementService.recordIn(
                    companyId, item.getProductId(), targetWarehouse.getId(), StockMovementType.TRANSFER_IN,
                    saved.getId(), item.getQuantity(), item.getUnitCost());
        }

        return saved;
    }

    /** Kural 6 - İptal: iki bacağın (TRANSFER_OUT/TRANSFER_IN) da ters kaydı işlenir (kaynak
     * depoya geri EKLENİR, hedef depodan geri ÇIKARILIR) - depoların bakiyeleri eski haline döner. */
    @Transactional
    public StockTransfer cancel(Long companyId, Long transferId) {
        StockTransfer transfer = stockTransferRepository
                .findById(transferId)
                .filter(t -> companyId.equals(t.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Transfer fişi bulunamadı: id=" + transferId));
        if (transfer.getStatus() != StockTransferStatus.COMPLETED) {
            throw new BusinessRuleViolationException("Bu transfer fişi zaten iptal edilmiş: id=" + transferId);
        }
        for (StockTransferItem item : transfer.getItems()) {
            // kaynak depoya geri ekle (çıkışın tersi).
            stockMovementService.recordIn(
                    companyId, item.getProductId(), transfer.getSourceWarehouseId(), StockMovementType.TRANSFER_IPTAL,
                    transfer.getId(), item.getQuantity(), item.getUnitCost());
            // hedef depodan geri çıkar (girişin tersi).
            stockMovementService.recordOut(
                    companyId, item.getProductId(), transfer.getTargetWarehouseId(), StockMovementType.TRANSFER_IPTAL,
                    transfer.getId(), item.getQuantity(), item.getUnitCost());
        }
        transfer.setStatus(StockTransferStatus.CANCELLED);
        return stockTransferRepository.save(transfer);
    }
}
