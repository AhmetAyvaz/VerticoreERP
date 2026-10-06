package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StoreChequeService;
import com.serp.service.StoreChequeService.Edit;
import com.serp.service.StoreChequeService.Submission;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. PROGRESS Faz T / T6 - Çek/Senet Teyit (FINANCE.CHEQUE_REVIEW): bayinin vitrinde bildirdiği çek/senetlerin fotoğrafla incelenmesi ve onayı. */
@RestController
@RequestMapping("/api/finance/store-cheques")
public class StoreChequeController {

    private final StoreChequeService service;

    public StoreChequeController(StoreChequeService service) {
        this.service = service;
    }

    /** {@code status}: SUBMITTED (teyit bekleyen) | APPROVED (teslim bekleyen) | RECEIVED | REJECTED | CANCELLED. */
    @GetMapping
    public List<Submission> list(@RequestParam(defaultValue = "SUBMITTED") String status) {
        return service.list(CurrentUser.get().companyId(), status);
    }

    @GetMapping("/attention")
    public StoreChequeService.Attention attention() {
        return service.attention(CurrentUser.get().companyId());
    }

    @PutMapping("/{id}")
    public Submission update(@PathVariable Long id, @RequestBody Edit body) {
        return service.update(CurrentUser.get().companyId(), id, body);
    }

    /** Fiziksel evrak teslim alındı: ERP çek/senet portföyüne girer ve sevk açılır. */
    @PostMapping("/{id}/receive")
    public Submission receive(@PathVariable Long id) {
        var u = CurrentUser.get();
        return service.receive(u.companyId(), id, u.userId());
    }

    @PostMapping("/orders/{channelOrderId}/approve")
    public OrderDto approve(@PathVariable Long channelOrderId) {
        var u = CurrentUser.get();
        return service.approveOrder(u.companyId(), channelOrderId, u.userId());
    }

    @PostMapping("/orders/{channelOrderId}/reject")
    public OrderDto reject(@PathVariable Long channelOrderId, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return service.rejectOrder(u.companyId(), channelOrderId, body.get("reason"), u.userId());
    }

    @GetMapping("/images/{imageId}")
    public ResponseEntity<byte[]> image(@PathVariable Long imageId) {
        var img = service.image(CurrentUser.get().companyId(), imageId);
        return ResponseEntity.ok().header("Content-Type", img.getKey()).header("Cache-Control", "private, max-age=300").header("X-Content-Type-Options", "nosniff").body(img.getValue());
    }
}
