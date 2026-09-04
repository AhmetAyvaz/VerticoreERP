package com.serp.web;

import com.serp.domain.inventory.StockScrapDocument;
import com.serp.domain.inventory.StockScrapItem;
import com.serp.security.CurrentUser;
import com.serp.service.StockScrapService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 ([TC-DEPO-009]) - Fire / Zayi / İmha Fişi ekranı.
 *
 * @deprecated bkz. PROGRESS madde 137 - Fire/Zayi/İmha artık Merkezi Stok Fişleri Konsolunda
 *     (fiş türü SCRAP, {@code /api/inventory/vouchers}). Bu uç geriye uyumluluk + test
 *     kararlılığı için korunur, yeni UI çağırmaz.
 */
@Deprecated
@RestController
@RequestMapping("/api/inventory/scrap")
public class StockScrapController {

    private final StockScrapService service;

    public StockScrapController(StockScrapService service) {
        this.service = service;
    }

    @GetMapping
    public List<StockScrapDocument> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @GetMapping("/{id}/items")
    public List<StockScrapItem> items(@PathVariable Long id) {
        return service.itemsOf(id);
    }

    @PostMapping
    public StockScrapDocument create(@RequestBody CreateReq body) {
        return service.create(CurrentUser.get().companyId(), body.header(),
                body.items() == null ? List.of() : body.items(), CurrentUser.get().userId());
    }

    public record CreateReq(StockScrapDocument header, List<StockScrapItem> items) {}
}
