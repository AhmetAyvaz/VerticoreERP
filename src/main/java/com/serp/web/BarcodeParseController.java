package com.serp.web;

import com.serp.domain.pos.BarcodePrefixRule;
import com.serp.repository.BarcodePrefixRuleRepository;
import com.serp.repository.ProductRepository;
import com.serp.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-POS-002]) - ağırlıklı barkod ayrıştırma. 28/29 ile başlayan
 * EAN-13 barkodunda ürün kodu + ağırlık (kg) veya fiyat (TL) gömülüdür.
 */
@RestController
@RequestMapping("/api/pos/barcode")
public class BarcodeParseController {

    private final BarcodePrefixRuleRepository ruleRepository;
    private final ProductRepository productRepository;

    public BarcodeParseController(BarcodePrefixRuleRepository ruleRepository, ProductRepository productRepository) {
        this.ruleRepository = ruleRepository;
        this.productRepository = productRepository;
    }

    @GetMapping("/rules")
    public List<BarcodePrefixRule> rules() {
        return ruleRepository.findByCompanyIdOrderByPrefixAsc(CurrentUser.get().companyId());
    }

    @PostMapping("/rules")
    @Transactional
    public BarcodePrefixRule saveRule(@RequestBody BarcodePrefixRule body) {
        body.setCompanyId(CurrentUser.get().companyId());
        return ruleRepository.save(body);
    }

    @GetMapping("/parse")
    public Map<String, Object> parse(@RequestParam String barcode) {
        Long companyId = CurrentUser.get().companyId();
        String bc = barcode.trim();
        for (BarcodePrefixRule r : ruleRepository.findByCompanyIdAndIsActiveTrue(companyId)) {
            if (!bc.startsWith(r.getPrefix()) || bc.length() < r.getValueStart() + r.getValueLen()) {
                continue;
            }
            String productCode = bc.substring(r.getProductCodeStart(), r.getProductCodeStart() + r.getProductCodeLen());
            String rawValue = bc.substring(r.getValueStart(), r.getValueStart() + r.getValueLen());
            BigDecimal value = new BigDecimal(rawValue).movePointLeft(r.getValueDecimals())
                    .setScale(r.getValueDecimals(), RoundingMode.HALF_UP);
            var product = productRepository.findByCompanyIdAndStockCodeAndIsDeletedFalse(companyId, productCode).orElse(null);
            Map<String, Object> m = new java.util.HashMap<>();
            m.put("matched", true);
            m.put("format", r.getFormat());
            m.put("productCode", productCode);
            m.put("productId", product == null ? null : product.getId());
            m.put("productName", product == null ? null : product.getProductName());
            if ("EMBEDDED_WEIGHT".equals(r.getFormat())) {
                m.put("weight", value);
                m.put("unitPrice", product == null ? null : product.getSalesPrice());
                m.put("lineAmount", product == null ? null
                        : value.multiply(nz(product.getSalesPrice())).setScale(2, RoundingMode.HALF_UP));
            } else {
                m.put("price", value);   // gömülü satır tutarı
                m.put("lineAmount", value);
            }
            return m;
        }
        return Map.of("matched", false, "barcode", bc);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
