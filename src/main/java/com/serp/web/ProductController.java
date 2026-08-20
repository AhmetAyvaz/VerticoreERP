package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockMovementRepository;
import com.serp.security.CurrentUser;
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

        Product product = new Product();
        product.setCompanyId(companyId);
        product.setStockCode(
                request.getStockCode() != null
                        ? request.getStockCode()
                        : documentNumberingService.next("URN", java.time.LocalDate.now().getYear(), productRepository.count() + 1));
        product.setProductName(request.getProductName());
        product.setProductType(request.getProductType());
        product.setUnit(request.getUnit());
        product.setPurchasePrice(nz(request.getPurchasePrice()));
        product.setSalesPrice(nz(request.getSalesPrice()));
        if (request.getPurchaseVatRate() != null) {
            product.setPurchaseVatRate(request.getPurchaseVatRate());
        }
        if (request.getSalesVatRate() != null) {
            product.setSalesVatRate(request.getSalesVatRate());
        }
        product.setCriticalStockLevel(nz(request.getCriticalStockLevel()));
        product.setCurrentStock(BigDecimal.ZERO);
        product.setShelfLocationCode(request.getShelfLocationCode());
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
                    product.setProductName(request.getProductName());
                    product.setUnit(request.getUnit());
                    if (request.getPurchasePrice() != null) {
                        product.setPurchasePrice(request.getPurchasePrice());
                    }
                    if (request.getSalesPrice() != null) {
                        product.setSalesPrice(request.getSalesPrice());
                    }
                    if (request.getCriticalStockLevel() != null) {
                        product.setCriticalStockLevel(request.getCriticalStockLevel());
                    }
                    product.setShelfLocationCode(request.getShelfLocationCode());
                    if (request.getIsActive() != null) {
                        product.setIsActive(request.getIsActive());
                    }
                    return ResponseEntity.ok(toDto(productRepository.save(product)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** field_key -> istekteki deger eslemesi (bkz. FieldDefinitionValidationService). */
    private Map<String, Object> toFieldValues(ProductDto request) {
        return Map.of(
                "product_name", request.getProductName() == null ? "" : request.getProductName(),
                "product_type", request.getProductType() == null ? "" : request.getProductType(),
                "unit", request.getUnit() == null ? "" : request.getUnit(),
                "purchase_price", request.getPurchasePrice() == null ? "" : request.getPurchasePrice(),
                "sales_price", request.getSalesPrice() == null ? "" : request.getSalesPrice(),
                "purchase_vat_rate", request.getPurchaseVatRate() == null ? "" : request.getPurchaseVatRate(),
                "sales_vat_rate", request.getSalesVatRate() == null ? "" : request.getSalesVatRate(),
                "critical_stock_level", request.getCriticalStockLevel() == null ? "" : request.getCriticalStockLevel(),
                "raf_lokasyon_kodu", request.getShelfLocationCode() == null ? "" : request.getShelfLocationCode());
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

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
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
        return dto;
    }
}
