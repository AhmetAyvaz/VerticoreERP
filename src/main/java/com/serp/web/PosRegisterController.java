package com.serp.web;

import com.serp.domain.pos.PosShift;
import com.serp.domain.pos.PosTerminal;
import com.serp.domain.pos.Store;
import com.serp.repository.PosShiftRepository;
import com.serp.repository.PosTerminalRepository;
import com.serp.repository.StoreRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 136 MODÜL 1 - Kasa (register) yönetimi. Çoklu kasa mimarisi için mevcut
 * {@code pos_terminals} tablosu "Kasa" olarak kullanılır (V37'de seed'li). Her POS satışı/vardiyası
 * bir kasa ile ilişkilendirilir.
 */
@RestController
@RequestMapping("/api/pos/registers")
public class PosRegisterController {

    private final PosTerminalRepository terminalRepository;
    private final StoreRepository storeRepository;
    private final PosShiftRepository shiftRepository;

    public PosRegisterController(PosTerminalRepository terminalRepository, StoreRepository storeRepository,
            PosShiftRepository shiftRepository) {
        this.terminalRepository = terminalRepository;
        this.storeRepository = storeRepository;
        this.shiftRepository = shiftRepository;
    }

    public record RegisterDto(Long id, String code, String name, Long storeId, String storeName,
            Boolean isActive, Long openShiftId, String openShiftCashier) {}

    @GetMapping
    public List<RegisterDto> list() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, String> storeNames = storeRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(Store::getId, Store::getStoreName, (a, b) -> a));
        return terminalRepository.findByCompanyIdAndIsDeletedFalse(companyId).stream()
                .map(t -> {
                    PosShift open = shiftRepository
                            .findFirstByCompanyIdAndRegisterIdAndStatusOrderByOpenedAtDesc(companyId, t.getId(), "OPEN")
                            .orElse(null);
                    return new RegisterDto(t.getId(), t.getTerminalCode(), t.getTerminalName(),
                            t.getStoreId(), storeNames.get(t.getStoreId()), t.getIsActive(),
                            open == null ? null : open.getId(),
                            open == null ? null : String.valueOf(open.getCashierUserId()));
                })
                .toList();
    }

    @PostMapping
    @Transactional
    public RegisterDto create(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        PosTerminal t = new PosTerminal();
        t.setCompanyId(companyId);
        t.setStoreId(resolveStoreId(companyId, body.get("storeId")));
        t.setTerminalCode(str(body.get("code"), "Kasa kodu zorunludur"));
        t.setTerminalName(str(body.get("name"), "Kasa adı zorunludur"));
        t.setIsActive(body.get("isActive") == null || Boolean.parseBoolean(String.valueOf(body.get("isActive"))));
        t.setCreatedAt(LocalDateTime.now());
        return toDto(terminalRepository.save(t), companyId);
    }

    @PutMapping("/{id}")
    @Transactional
    public RegisterDto update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        PosTerminal t = terminalRepository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()) && !Boolean.TRUE.equals(x.getIsDeleted()))
                .orElseThrow(() -> new BusinessRuleViolationException("Kasa bulunamadı"));
        if (body.get("code") != null) t.setTerminalCode(String.valueOf(body.get("code")).trim());
        if (body.get("name") != null) t.setTerminalName(String.valueOf(body.get("name")).trim());
        if (body.get("isActive") != null) t.setIsActive(Boolean.parseBoolean(String.valueOf(body.get("isActive"))));
        if (body.get("storeId") != null) t.setStoreId(resolveStoreId(companyId, body.get("storeId")));
        return toDto(terminalRepository.save(t), companyId);
    }

    private Long resolveStoreId(Long companyId, Object raw) {
        if (raw != null && !String.valueOf(raw).isBlank()) {
            Long id = Long.valueOf(String.valueOf(raw));
            return storeRepository.findById(id)
                    .filter(s -> companyId.equals(s.getCompanyId()))
                    .map(Store::getId)
                    .orElseThrow(() -> new BusinessRuleViolationException("Mağaza bulunamadı"));
        }
        List<Store> stores = storeRepository.findByCompanyIdAndIsDeletedFalse(companyId);
        if (!stores.isEmpty()) {
            return stores.get(0).getId();
        }
        Store s = new Store();
        s.setCompanyId(companyId);
        s.setStoreCode("MRK");
        s.setStoreName("Merkez Mağaza");
        s.setCreatedAt(LocalDateTime.now());
        return storeRepository.save(s).getId();
    }

    private RegisterDto toDto(PosTerminal t, Long companyId) {
        String storeName = storeRepository.findById(t.getStoreId()).map(Store::getStoreName).orElse(null);
        return new RegisterDto(t.getId(), t.getTerminalCode(), t.getTerminalName(), t.getStoreId(),
                storeName, t.getIsActive(), null, null);
    }

    private static String str(Object v, String err) {
        if (v == null || String.valueOf(v).isBlank()) {
            throw new BusinessRuleViolationException(err);
        }
        return String.valueOf(v).trim();
    }
}
