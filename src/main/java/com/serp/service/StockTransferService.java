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
    private final DocumentNumberGenerator documentNumberGenerator;
    private final StockLotService stockLotService;
    private final WarehouseLocationService warehouseLocationService;

    public StockTransferService(
            StockTransferRepository stockTransferRepository,
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            StockMovementService stockMovementService,
            DocumentNumberGenerator documentNumberGenerator,
            StockLotService stockLotService,
            WarehouseLocationService warehouseLocationService) {
        this.stockTransferRepository = stockTransferRepository;
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.stockLotService = stockLotService;
        this.warehouseLocationService = warehouseLocationService;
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
        transfer.setTransferNumber(documentNumberGenerator.generate(companyId, com.serp.domain.parameter.NumeratorObjectType.STOCK_TRANSFER, null, "TRF", "STOCK_TRANSFER"));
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
            item.setLotNo(itemDto.getLotNo());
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
            // bkz. PROGRESS madde 199 - canlı bulgu (bug-hunting fork'u, 28. tur): madde 171'in
            // kurduğu "her stok hareketinin yanında stock_by_location de güncellenir" deseni bu
            // serviste hiç uygulanmamıştı - lokasyon takipli bir depoda transfer sonrası GENEL
            // lokasyon kaynak depoda hep fazla, hedef depoda hiç oluşmamış görünüyordu (kalıcı,
            // kendi kendine düzelmeyen sapma - StockVoucherService'in TRANSFER tipinde zaten var
            // olan AYNI çağrı burada da uygulanır).
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, sourceWarehouse.getId(), item.getProductId(), item.getQuantity().negate());
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, targetWarehouse.getId(), item.getProductId(), item.getQuantity());
            // bkz. PROGRESS madde 190 - canlı bulgu (bug-hunting fork'u, 20. tur): bu servis lot
            // takipli üründe stock_lots'a hiç dokunmuyordu - şirket geneli toplam ve stok
            // hareketleri doğru olsa da hangi depoda hangi partinin olduğu asla güncellenmiyordu
            // (StockVoucherService'in TRANSFER tipinde madde 169/188'de zaten uygulanan deseni
            // burada da uygular - kaynaktan tüketilen parti hedefe AYNEN yazılır).
            Product transferredProduct = productRepository.findById(item.getProductId()).orElse(null);
            if (stockLotService.isTracked(transferredProduct)) {
                var consumed = stockLotService.issue(companyId, transferredProduct, sourceWarehouse.getId(),
                        item.getQuantity(), item.getLotNo());
                if (!consumed.isEmpty()) {
                    item.setLotNo(consumed.get(0).lotNo());
                    item.setExpiryDate(consumed.get(0).expiryDate());
                }
                stockLotService.receive(companyId, transferredProduct, targetWarehouse.getId(), item.getQuantity(),
                        item.getLotNo(), null, null, item.getExpiryDate(), null);
            }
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
            // bkz. PROGRESS madde 199 - create()'in AYNI eksikliği iptalde de vardı - simetrik geri alma.
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, transfer.getSourceWarehouseId(), item.getProductId(), item.getQuantity());
            warehouseLocationService.adjustBalanceIfLocationRequired(
                    companyId, transfer.getTargetWarehouseId(), item.getProductId(), item.getQuantity().negate());
            // bkz. PROGRESS madde 190 - canlı bulgu: create()'in AYNI eksikliği iptalde de vardı -
            // GERÇEKTEN taşınan parti (item.getLotNo()/getExpiryDate(), create() anında yazıldı)
            // hedeften geri çekilip kaynağa yazılır.
            Product transferredProduct = productRepository.findById(item.getProductId()).orElse(null);
            if (stockLotService.isTracked(transferredProduct)) {
                var movedBack = stockLotService.issue(companyId, transferredProduct, transfer.getTargetWarehouseId(),
                        item.getQuantity(), item.getLotNo());
                String restoredLotNo = !movedBack.isEmpty() ? movedBack.get(0).lotNo() : item.getLotNo();
                stockLotService.receive(companyId, transferredProduct, transfer.getSourceWarehouseId(), item.getQuantity(),
                        restoredLotNo, null, null, item.getExpiryDate(), null);
            }
        }
        transfer.setStatus(StockTransferStatus.CANCELLED);
        return stockTransferRepository.save(transfer);
    }
}
