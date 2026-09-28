package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.LegalRateService;
import com.serp.web.dto.LegalRateDto;
import com.serp.web.dto.ParameterOverrideDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Muhasebe &gt; Kurulum &gt; Yasal Oranlar ve Eşikler (şirket seviyesi, tarih aralıklı). */
@RestController
@RequestMapping("/api/accounting/legal-rates")
public class LegalRateController {

    private final LegalRateService service;

    public LegalRateController(LegalRateService service) {
        this.service = service;
    }

    @GetMapping
    public List<LegalRateDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    /** Gövde: {@code value}, {@code validFrom} (yyyy-MM-dd, boşsa bugün), {@code note}. Açık kaydı yeni başlangıçta kapatır. */
    @PostMapping("/{key}")
    public ResponseEntity<ParameterOverrideDto> add(@PathVariable String key, @RequestBody Map<String, String> body) {
        String from = body.get("validFrom");
        var dto = service.add(CurrentUser.get().companyId(), CurrentUser.get().userId(), key, body.get("value"),
                from == null || from.isBlank() ? null : LocalDate.parse(from), body.get("note"));
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }
}
