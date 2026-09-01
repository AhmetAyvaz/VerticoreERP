package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.SalesRepresentativeService;
import com.serp.web.dto.CreateSalesRepresentativeRequest;
import com.serp.web.dto.SalesRepresentativeDto;
import com.serp.web.dto.UpdateSalesRepresentativeRequest;
import com.serp.web.mapper.SalesRepresentativeMapper;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi CRUD API. Kasıtlı olarak
 * {@code /api/sales-representatives} (tekil kelime) - {@link RbacGuardInterceptor}'a SALES
 * modül eşlemesi eklendi (bkz. resolveModule).
 */
@RestController
@RequestMapping("/api/sales-representatives")
public class SalesRepresentativeController {

    private final SalesRepresentativeService service;
    private final SalesRepresentativeMapper mapper;

    public SalesRepresentativeController(SalesRepresentativeService service, SalesRepresentativeMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @GetMapping
    public List<SalesRepresentativeDto> list() {
        return service.list(CurrentUser.get().companyId()).stream().map(mapper::toDto).toList();
    }

    /** bkz. GÖREV - Teklif/Sipariş formundaki dropdown'ın veri kaynağı (yalnızca aktif). */
    @GetMapping("/active")
    public List<SalesRepresentativeDto> listActive() {
        return service.listActive(CurrentUser.get().companyId()).stream().map(mapper::toDto).toList();
    }

    @GetMapping("/{id}")
    public SalesRepresentativeDto get(@PathVariable Long id) {
        return mapper.toDto(service.get(CurrentUser.get().companyId(), id));
    }

    @PostMapping
    public ResponseEntity<SalesRepresentativeDto> create(@RequestBody CreateSalesRepresentativeRequest req) {
        var u = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toDto(service.create(u.companyId(), u.userId(), req)));
    }

    @PutMapping("/{id}")
    public SalesRepresentativeDto update(@PathVariable Long id, @RequestBody UpdateSalesRepresentativeRequest req) {
        return mapper.toDto(service.update(CurrentUser.get().companyId(), id, req));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.softDelete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
