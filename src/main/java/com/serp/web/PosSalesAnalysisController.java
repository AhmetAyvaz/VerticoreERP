package com.serp.web;

import com.serp.domain.pos.PosPaymentType;
import com.serp.repository.PosTerminalRepository;
import com.serp.repository.StoreRepository;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.service.PosSalesAnalysisService;
import com.serp.web.dto.report.PosReceiptRowDto;
import com.serp.web.dto.report.PosReconciliationRowDto;
import com.serp.web.dto.report.PosReconciliationSaveRequestDto;
import com.serp.web.dto.report.PosSalesAnalysisResponseDto;
import com.serp.web.dto.report.PosTerminalDto;
import com.serp.web.dto.report.StoreDto;
import com.serp.web.dto.report.UserLookupDto;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. PROGRESS.md madde 69 - GÖREV "Rapor 3 - Sıcak Satış ve POS Kasa Raporu"
 * (/reports/pos-sales-analysis). */
@RestController
@RequestMapping("/api/reports/pos-sales-analysis")
public class PosSalesAnalysisController {

    private final PosSalesAnalysisService service;
    private final StoreRepository storeRepository;
    private final PosTerminalRepository posTerminalRepository;
    private final UserRepository userRepository;

    public PosSalesAnalysisController(
            PosSalesAnalysisService service,
            StoreRepository storeRepository,
            PosTerminalRepository posTerminalRepository,
            UserRepository userRepository) {
        this.service = service;
        this.storeRepository = storeRepository;
        this.posTerminalRepository = posTerminalRepository;
        this.userRepository = userRepository;
    }

    @GetMapping
    public PosSalesAnalysisResponseDto analyze(
            @RequestParam LocalDate businessDate,
            @RequestParam(required = false, defaultValue = "00:00") LocalTime startTime,
            @RequestParam(required = false, defaultValue = "23:59:59") LocalTime endTime,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long posTerminalId,
            @RequestParam(required = false) PosPaymentType paymentType,
            @RequestParam(required = false) Long cashierUserId) {
        Long companyId = CurrentUser.get().companyId();
        return service.analyze(companyId, businessDate, startTime, endTime, storeId, posTerminalId, paymentType, cashierUserId);
    }

    @PostMapping("/reconciliation")
    public PosReconciliationRowDto saveReconciliation(@RequestBody PosReconciliationSaveRequestDto request) {
        var user = CurrentUser.get();
        return service.saveReconciliation(user.companyId(), user.userId(), request);
    }

    @PostMapping("/day-lock/confirm")
    public Map<String, Object> confirmDayLock(@RequestParam LocalDate businessDate) {
        var user = CurrentUser.get();
        service.confirmDayLock(user.companyId(), user.userId(), businessDate);
        return Map.of("locked", true, "businessDate", businessDate.toString());
    }

    @GetMapping("/terminals/{posTerminalId}/receipts")
    public List<PosReceiptRowDto> receipts(@PathVariable Long posTerminalId, @RequestParam LocalDate businessDate) {
        Long companyId = CurrentUser.get().companyId();
        return service.receiptsForTerminal(companyId, posTerminalId, businessDate);
    }

    @GetMapping("/stores")
    public List<StoreDto> stores() {
        return storeRepository.findByCompanyIdAndIsDeletedFalse(CurrentUser.get().companyId()).stream()
                .map(s -> new StoreDto(s.getId(), s.getStoreCode(), s.getStoreName()))
                .toList();
    }

    @GetMapping("/terminals")
    public List<PosTerminalDto> terminals(@RequestParam(required = false) Long storeId) {
        Long companyId = CurrentUser.get().companyId();
        List<com.serp.domain.pos.PosTerminal> terminals = storeId == null
                ? posTerminalRepository.findByCompanyIdAndIsDeletedFalse(companyId)
                : posTerminalRepository.findByStoreIdAndIsDeletedFalse(storeId);
        return terminals.stream()
                .map(t -> new PosTerminalDto(t.getId(), t.getStoreId(), t.getTerminalCode(), t.getTerminalName()))
                .toList();
    }

    @GetMapping("/cashiers")
    public List<UserLookupDto> cashiers() {
        return userRepository.findByCompanyId(CurrentUser.get().companyId()).stream()
                .map(u -> new UserLookupDto(u.getId(), u.getFullName(), u.getRole() == null ? null : u.getRole().name()))
                .toList();
    }
}
