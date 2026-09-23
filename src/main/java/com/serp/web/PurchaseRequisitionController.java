package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.PurchaseRequisitionService;
import com.serp.web.dto.PurchaseRequisitionDto;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. PROGRESS madde 157 - Satınalma Talepleri (İç Talep). Mali verisiz; tek adımlı onay. */
@RestController
@RequestMapping("/api/purchases/requisitions")
public class PurchaseRequisitionController {

    private final PurchaseRequisitionService service;

    public PurchaseRequisitionController(PurchaseRequisitionService service) {
        this.service = service;
    }

    private static Long companyId() {
        return CurrentUser.get().companyId();
    }

    @GetMapping
    public List<PurchaseRequisitionDto> list() {
        return service.list(companyId());
    }

    @GetMapping("/approved-for-order")
    public List<PurchaseRequisitionDto> approvedForOrder() {
        return service.approvedForOrder(companyId());
    }

    @GetMapping("/{id}")
    public PurchaseRequisitionDto get(@PathVariable Long id) {
        return service.get(companyId(), id);
    }

    @PostMapping
    public PurchaseRequisitionDto create(@RequestBody PurchaseRequisitionDto dto) {
        return service.create(companyId(), dto, CurrentUser.get().userId());
    }

    @PutMapping("/{id}")
    public PurchaseRequisitionDto update(@PathVariable Long id, @RequestBody PurchaseRequisitionDto dto) {
        return service.update(companyId(), id, dto);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        service.delete(companyId(), id);
    }

    @PostMapping("/{id}/submit")
    public PurchaseRequisitionDto submit(@PathVariable Long id) {
        return service.submit(companyId(), id);
    }

    @PostMapping("/{id}/approve")
    public PurchaseRequisitionDto approve(@PathVariable Long id) {
        return service.approve(companyId(), id);
    }

    @PostMapping("/{id}/reject")
    public PurchaseRequisitionDto reject(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return service.reject(companyId(), id, body == null ? null : body.get("reason"));
    }

    @PostMapping("/{id}/revert-to-draft")
    public PurchaseRequisitionDto revertToDraft(@PathVariable Long id) {
        return service.revertToDraft(companyId(), id);
    }
}
