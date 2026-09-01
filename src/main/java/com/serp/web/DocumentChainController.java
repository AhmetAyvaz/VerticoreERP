package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.DocumentChainService;
import com.serp.web.dto.DocumentChainDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. PROGRESS madde 118 - "Bağlı Belgeler Drawer" veri kaynağı. Herhangi bir belgeden
 * başlayarak tüm evrak zincirini (Teklif → Sipariş → İrsaliye → Fatura → Yevmiye) döner.
 * Kasıtlı olarak modül-nötr bir yol (`/api/document-chain`) - hem Satış hem Satın Alma
 * ekranlarından çağrılır. {@link RbacGuardInterceptor} eşlemesi yok (yalnızca kimlik
 * doğrulaması gerekir; her satır zaten kullanıcının şirketine (companyId) göre filtrelenir).
 */
@RestController
@RequestMapping("/api/document-chain")
public class DocumentChainController {

    private final DocumentChainService service;

    public DocumentChainController(DocumentChainService service) {
        this.service = service;
    }

    @GetMapping
    public DocumentChainDto chain(@RequestParam String type, @RequestParam Long id) {
        String t = type == null ? "" : type.trim().toUpperCase();
        if (!DocumentChainService.VALID_TYPES.contains(t)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz belge türü: " + type);
        }
        return service.chain(CurrentUser.get().companyId(), t, id);
    }
}
