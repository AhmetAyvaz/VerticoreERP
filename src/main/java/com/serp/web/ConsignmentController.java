package com.serp.web;

import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-SAT-010]) - konsinye stok takibi. Konsinye sevkiyat/mal kabul
 * bakiyeyi artırır; müşteri/biz sattıkça "tüketim" ile düşülür; kalan tüketim toplu faturaya
 * baz oluşturur (fatura mevcut Satış/Alış Faturası akışıyla kesilir).
 *
 * @deprecated bkz. PROGRESS madde 137 - konsinye artık Merkezi Stok Fişleri Konsolunda
 *     (fiş türü CONSIGNMENT, {@code /api/inventory/vouchers}). Bu uçlar geriye uyumluluk +
 *     test kararlılığı için korunur, yeni UI çağırmaz.
 */
@Deprecated
@RestController
@RequestMapping("/api/inventory/consignment")
public class ConsignmentController {

    private final ConsignmentBalanceRepository repository;

    public ConsignmentController(ConsignmentBalanceRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<ConsignmentBalance> list() {
        return repository.findByCompanyIdOrderByDirectionAscPartyIdAsc(CurrentUser.get().companyId());
    }

    /** Konsinye giriş (OUT: müşteriye gönderim / IN: tedarikçiden kabul). */
    @PostMapping("/receive")
    @Transactional
    public ConsignmentBalance receive(@RequestBody Map<String, Object> body) {
        return adjust(body, 1);
    }

    /** Konsinye tüketim (satış gerçekleşti - faturaya baz). */
    @PostMapping("/consume")
    @Transactional
    public ConsignmentBalance consume(@RequestBody Map<String, Object> body) {
        return adjust(body, -1);
    }

    private ConsignmentBalance adjust(Map<String, Object> body, int sign) {
        Long companyId = CurrentUser.get().companyId();
        String direction = String.valueOf(body.getOrDefault("direction", "OUT"));
        String partyType = String.valueOf(body.getOrDefault("partyType", "CUSTOMER"));
        Long partyId = Long.valueOf(String.valueOf(body.get("partyId")));
        Long productId = Long.valueOf(String.valueOf(body.get("productId")));
        BigDecimal qty = new BigDecimal(String.valueOf(body.get("quantity"))).multiply(BigDecimal.valueOf(sign));

        ConsignmentBalance b = repository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(companyId, direction, partyType, partyId, productId)
                .orElseGet(() -> {
                    ConsignmentBalance n = new ConsignmentBalance();
                    n.setCompanyId(companyId);
                    n.setDirection(direction);
                    n.setPartyType(partyType);
                    n.setPartyId(partyId);
                    n.setProductId(productId);
                    return n;
                });
        BigDecimal next = b.getQtyOnHand().add(qty);
        if (next.signum() < 0) {
            throw new BusinessRuleViolationException("Konsinye bakiye negatife düşemez (kalan: " + b.getQtyOnHand() + ")");
        }
        b.setQtyOnHand(next);
        b.setUpdatedAt(LocalDateTime.now());
        return repository.save(b);
    }
}
