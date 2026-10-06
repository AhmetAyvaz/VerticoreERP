package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.StoreTransferMatchService;
import com.serp.service.StoreTransferMatchService.ImportResult;
import com.serp.service.StoreTransferMatchService.StatementLine;
import com.serp.service.StoreTransferMatchService.Suggestion;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** bkz. PROGRESS Faz T / T4b - Havale Eşleştirme (FINANCE.TRANSFER_MATCHING): banka ekstresi yükleme, eşleşen/eşleşmeyen satırlar, elle eşleştirme. */
@RestController
@RequestMapping("/api/finance/bank-statements")
public class BankStatementController {

    private static final long MAX_BYTES = 5L * 1024 * 1024;

    private final StoreTransferMatchService service;

    public BankStatementController(StoreTransferMatchService service) {
        this.service = service;
    }

    @PostMapping("/import")
    public ImportResult importStatement(@RequestParam Long accountId, @RequestParam MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw new BusinessRuleViolationException("Ekstre dosyası boş ya da 5 MB'tan büyük.");
        }
        var u = CurrentUser.get();
        return service.importStatement(u.companyId(), accountId, u.userId(), file.getOriginalFilename(), file.getBytes());
    }

    /** {@code status}: UNMATCHED | MATCHED | IGNORED. */
    @GetMapping("/lines")
    public List<StatementLine> lines(@RequestParam(defaultValue = "UNMATCHED") String status) {
        return service.lines(CurrentUser.get().companyId(), status);
    }

    @GetMapping("/lines/{id}/suggestions")
    public List<Suggestion> suggestions(@PathVariable Long id) {
        return service.suggestions(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/lines/{id}/match")
    public Map<String, Object> match(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var u = CurrentUser.get();
        service.match(u.companyId(), id, ((Number) body.get("channelOrderId")).longValue(), u.userId(), "MANUAL");
        return Map.of("ok", true);
    }

    @PostMapping("/lines/{id}/ignore")
    public Map<String, Object> ignore(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        service.ignore(u.companyId(), id, body.get("note"), u.userId());
        return Map.of("ok", true);
    }
}
