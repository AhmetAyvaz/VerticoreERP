package com.serp.web;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductBarcode;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.ProductBarcodeRepository;
import com.serp.repository.ProductRepository;
import com.serp.security.CurrentUser;
import com.serp.service.NumeratorService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. GÖREV bölüm 2-3 (madde 45) - Ürün Kartı'ndaki Sistem Barkodu üretimi
 * (asenkron, Kategori seçilince tetiklenir) ve gerçek-zamanlı çakışma
 * kontrolü (`onBlur`). {@link #generate} ürünle İLİŞKİLENDİRMEDEN salt bir
 * kod üretir (numaratör sayacı ATOMİK olarak artırılır - bkz.
 * {@link NumeratorService#generate}) - henüz kaydedilmemiş bir üründe form
 * state'inde tutulur, gerçek `product_barcodes` satırı ancak ürün
 * Kaydet'e basılınca (`ProductBarcodeUpsertService`) yazılır. Bu, sayaçta
 * ara sıra "atlanan" değerler (kullanıcı kategori seçip formu terk ederse)
 * bırakabilir - numaralandırma sistemlerinde KABUL EDİLEN, belgelenmiş bir
 * durumdur (garanti tekillik + monoton artış, boşluksuzluk DEĞİL).
 */
@RestController
@RequestMapping("/api/inventory/products/barcodes")
public class ProductBarcodeController {

    private final NumeratorService numeratorService;
    private final ProductBarcodeRepository productBarcodeRepository;
    private final ProductRepository productRepository;

    public ProductBarcodeController(
            NumeratorService numeratorService, ProductBarcodeRepository productBarcodeRepository, ProductRepository productRepository) {
        this.numeratorService = numeratorService;
        this.productBarcodeRepository = productBarcodeRepository;
        this.productRepository = productRepository;
    }

    @PostMapping("/generate")
    public Map<String, String> generate(@RequestBody Map<String, Long> request) {
        Long companyId = CurrentUser.get().companyId();
        Long categoryId = request.get("categoryId");
        String barcode = numeratorService.generate(companyId, NumeratorObjectType.PRODUCT_BARCODE, categoryId);
        return Map.of("barcode", barcode);
    }

    @GetMapping("/check")
    public Map<String, Object> check(@RequestParam String barcode, @RequestParam(required = false) Long excludeProductId) {
        Long companyId = CurrentUser.get().companyId();
        var match = excludeProductId != null
                ? productBarcodeRepository.findFirstByCompanyIdAndBarcodeAndIsDeletedFalseAndProductIdNot(companyId, barcode, excludeProductId)
                : productBarcodeRepository.findFirstByCompanyIdAndBarcodeAndIsDeletedFalse(companyId, barcode);
        if (match.isEmpty()) {
            return Map.of("conflict", false);
        }
        ProductBarcode conflict = match.get();
        String productName = productRepository.findById(conflict.getProductId()).map(Product::getProductName).orElse("bilinmeyen urun");
        return Map.of("conflict", true, "conflictingProductName", productName);
    }
}
