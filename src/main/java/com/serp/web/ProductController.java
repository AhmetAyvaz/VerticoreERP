package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.DeletePolicyService;
import com.serp.service.DocumentNumberingService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.ProductDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS3.1/SS3.2 (Urun Karti Tanimlama ve Stok/Urun Listesi). */
@RestController
@RequestMapping("/api/inventory/products")
public class ProductController {

    private static final String SCREEN_KEY = "inventory.products.form";

    private final ProductRepository productRepository;
    private final DocumentNumberingService documentNumberingService;
    private final StockMovementRepository stockMovementRepository;
    private final DeletePolicyService deletePolicyService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;

    public ProductController(
            ProductRepository productRepository,
            DocumentNumberingService documentNumberingService,
            StockMovementRepository stockMovementRepository,
            DeletePolicyService deletePolicyService,
            FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.productRepository = productRepository;
        this.documentNumberingService = documentNumberingService;
        this.stockMovementRepository = stockMovementRepository;
        this.deletePolicyService = deletePolicyService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    @GetMapping
    public List<ProductDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return productRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductDto> get(@PathVariable Long id) {
        return productRepository.findById(id).map(p -> ResponseEntity.ok(toDto(p))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ProductDto create(@RequestBody ProductDto request) {
        Long companyId = CurrentUser.get().companyId();
        fieldDefinitionValidationService.validateCreate(companyId, SCREEN_KEY, toFieldValues(request));

        String stockCode = request.getStockCode() != null
                ? request.getStockCode()
                : documentNumberingService.next("URN", java.time.LocalDate.now().getYear(), productRepository.count() + 1);
        checkStockCodeUnique(companyId, stockCode, null);
        checkBarcodeUnique(companyId, request.getBarcode(), null);

        Product product = new Product();
        product.setCompanyId(companyId);
        product.setStockCode(stockCode);
        applyFields(product, request);
        product.setCurrentStock(BigDecimal.ZERO);
        product.setIsActive(true);
        return toDto(productRepository.save(product));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductDto> update(@PathVariable Long id, @RequestBody ProductDto request) {
        Long companyId = CurrentUser.get().companyId();
        fieldDefinitionValidationService.validateUpdate(companyId, SCREEN_KEY, toFieldValues(request));

        return productRepository
                .findById(id)
                .map(product -> {
                    if (request.getStockCode() != null) {
                        checkStockCodeUnique(companyId, request.getStockCode(), id);
                        product.setStockCode(request.getStockCode());
                    }
                    checkBarcodeUnique(companyId, request.getBarcode(), id);
                    applyFields(product, request);
                    if (request.getIsActive() != null) {
                        product.setIsActive(request.getIsActive());
                    }
                    return ResponseEntity.ok(toDto(productRepository.save(product)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** bkz. GÖREV bölüm 3.B.4 - ayni Stok Kodu/Barkod ile ikinci urun engellenir (servis katmani;
     * V19'daki kismi UNIQUE index veritabani seviyesinde ikinci bir savunma katmanidir). */
    private void checkStockCodeUnique(Long companyId, String stockCode, Long excludeId) {
        productRepository
                .findByCompanyIdAndStockCodeAndIsDeletedFalse(companyId, stockCode)
                .filter(p -> !p.getId().equals(excludeId))
                .ifPresent(p -> {
                    throw new BusinessRuleViolationException("Bu Stok Kodu (" + stockCode + ") baska bir urunde zaten kullaniliyor.");
                });
    }

    private void checkBarcodeUnique(Long companyId, String barcode, Long excludeId) {
        if (barcode == null || barcode.isBlank()) {
            return;
        }
        productRepository
                .findByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, barcode)
                .filter(p -> !p.getId().equals(excludeId))
                .ifPresent(p -> {
                    throw new BusinessRuleViolationException("Bu Barkod (" + barcode + ") baska bir urunde zaten kullaniliyor.");
                });
    }

    /** Olustur/Guncelle arasinda ORTAK alan atamalari (bkz. GÖREV bölüm 3.A - 4 sekmeli form). */
    private void applyFields(Product product, ProductDto request) {
        product.setProductName(request.getProductName());
        product.setProductType(request.getProductType());
        product.setUnit(request.getUnit());
        if (request.getBarcode() != null) {
            product.setBarcode(request.getBarcode().isBlank() ? null : request.getBarcode());
        }
        product.setCategoryCode(request.getCategoryCode());
        if (request.getPurchasePrice() != null) {
            product.setPurchasePrice(request.getPurchasePrice());
        }
        if (request.getSalesPrice() != null) {
            product.setSalesPrice(request.getSalesPrice());
        }
        if (request.getPurchaseVatRate() != null) {
            product.setPurchaseVatRate(request.getPurchaseVatRate());
        }
        if (request.getSalesVatRate() != null) {
            product.setSalesVatRate(request.getSalesVatRate());
        }
        if (request.getCriticalStockLevel() != null) {
            product.setCriticalStockLevel(request.getCriticalStockLevel());
        }
        product.setMaxStockLevel(request.getMaxStockLevel());
        // bkz. GÖREV bölüm 3.A.Stok - Urun Tipi=Hizmet ise depo zorunlulugu aranmaz.
        product.setDefaultWarehouseId("HIZMET".equals(request.getProductType()) ? null : request.getDefaultWarehouseId());
        product.setCurrency(request.getCurrency() == null ? "TRY" : request.getCurrency());
        product.setSecondaryUnit(request.getSecondaryUnit());
        product.setSecondaryUnitMultiplier(request.getSecondaryUnitMultiplier());
        product.setShelfLocationCode(request.getShelfLocationCode());
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(ProductDto request) {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("product_name", request.getProductName() == null ? "" : request.getProductName());
        values.put("product_type", request.getProductType() == null ? "" : request.getProductType());
        values.put("unit", request.getUnit() == null ? "" : request.getUnit());
        values.put("purchase_price", request.getPurchasePrice() == null ? "" : request.getPurchasePrice());
        values.put("sales_price", request.getSalesPrice() == null ? "" : request.getSalesPrice());
        values.put("purchase_vat_rate", request.getPurchaseVatRate() == null ? "" : request.getPurchaseVatRate());
        values.put("sales_vat_rate", request.getSalesVatRate() == null ? "" : request.getSalesVatRate());
        values.put("critical_stock_level", request.getCriticalStockLevel() == null ? "" : request.getCriticalStockLevel());
        values.put("raf_lokasyon_kodu", request.getShelfLocationCode() == null ? "" : request.getShelfLocationCode());
        values.put("barcode", request.getBarcode() == null ? "" : request.getBarcode());
        values.put("category_code", request.getCategoryCode() == null ? "" : request.getCategoryCode());
        values.put("max_stock_level", request.getMaxStockLevel() == null ? "" : request.getMaxStockLevel());
        values.put("default_warehouse_id", request.getDefaultWarehouseId() == null ? "" : request.getDefaultWarehouseId());
        values.put("currency", request.getCurrency() == null ? "" : request.getCurrency());
        values.put("secondary_unit", request.getSecondaryUnit() == null ? "" : request.getSecondaryUnit());
        values.put(
                "secondary_unit_multiplier",
                request.getSecondaryUnitMultiplier() == null ? "" : request.getSecondaryUnitMultiplier());
        return values;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean force) {
        return productRepository
                .findById(id)
                .map(product -> {
                    boolean hasRelatedRecords = stockMovementRepository.existsByProductId(id);
                    deletePolicyService.checkDeletable(
                            product.getCompanyId(), "INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION", hasRelatedRecords, force);
                    product.setIsDeleted(true);
                    productRepository.save(product);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private ProductDto toDto(Product product) {
        ProductDto dto = new ProductDto();
        dto.setId(product.getId());
        dto.setCompanyId(product.getCompanyId());
        dto.setStockCode(product.getStockCode());
        dto.setProductName(product.getProductName());
        dto.setProductType(product.getProductType());
        dto.setUnit(product.getUnit());
        dto.setPurchasePrice(product.getPurchasePrice());
        dto.setSalesPrice(product.getSalesPrice());
        dto.setPurchaseVatRate(product.getPurchaseVatRate());
        dto.setSalesVatRate(product.getSalesVatRate());
        dto.setCriticalStockLevel(product.getCriticalStockLevel());
        dto.setCurrentStock(product.getCurrentStock());
        dto.setShelfLocationCode(product.getShelfLocationCode());
        dto.setIsActive(product.getIsActive());
        dto.setBarcode(product.getBarcode());
        dto.setCategoryCode(product.getCategoryCode());
        dto.setMaxStockLevel(product.getMaxStockLevel());
        dto.setDefaultWarehouseId(product.getDefaultWarehouseId());
        dto.setCurrency(product.getCurrency());
        dto.setSecondaryUnit(product.getSecondaryUnit());
        dto.setSecondaryUnitMultiplier(product.getSecondaryUnitMultiplier());
        return dto;
    }
}
