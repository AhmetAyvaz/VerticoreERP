package com.serp.web;

import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.security.CurrentUser;
import com.serp.service.StockVoucherService;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu API. TASLAK CRUD + Onayla + İptal.
 */
@RestController
@RequestMapping("/api/inventory/vouchers")
public class StockVoucherController {

    private final StockVoucherService service;

    public StockVoucherController(StockVoucherService service) {
        this.service = service;
    }

    public record VoucherRequest(StockVoucher header, List<StockVoucherItem> items) {}

    @GetMapping
    public List<StockVoucher> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @GetMapping("/{id}")
    public StockVoucher get(@PathVariable Long id) {
        return service.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping
    @Transactional
    public StockVoucher create(@RequestBody VoucherRequest body) {
        requireHeader(body);
        return service.create(CurrentUser.get().companyId(), CurrentUser.get().userId(),
                body.header(), body.items() == null ? List.of() : body.items());
    }

    @PutMapping("/{id}")
    @Transactional
    public StockVoucher update(@PathVariable Long id, @RequestBody VoucherRequest body) {
        requireHeader(body);
        return service.update(CurrentUser.get().companyId(), id,
                body.header(), body.items() == null ? List.of() : body.items());
    }

    /** bkz. test.md WARNING-7 - eksik/hatalı gövde (header yok) 500 yerine 400 döndürsün. */
    private static void requireHeader(VoucherRequest body) {
        if (body == null || body.header() == null) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Stok fişi gövdesi geçersiz: 'header' (fiş başlığı) zorunludur. Beklenen şema: {header:{voucherType,warehouseId,voucherDate,direction,...}, items:[...]}.");
        }
    }

    @DeleteMapping("/{id}")
    @Transactional
    public void delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/{id}/approve")
    @Transactional
    public StockVoucher approve(@PathVariable Long id) {
        return service.approve(CurrentUser.get().companyId(), id, CurrentUser.get().userId());
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    public StockVoucher cancel(@PathVariable Long id) {
        return service.cancel(CurrentUser.get().companyId(), id, CurrentUser.get().userId());
    }
}
