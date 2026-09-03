package com.serp.service;

import com.serp.domain.common.IdempotencyKey;
import com.serp.repository.IdempotencyKeyRepository;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 131 (test.md GAP-15) - merkezi Idempotency-Key kontrolü. Kritik POST
 * uçları (fatura/sipariş oluşturma) aynı {@code Idempotency-Key} başlığıyla tekrar çağrıldığında
 * yeni kayıt üretmez; ilk çağrının ürettiği kaydın id'sini döndürür.
 *
 * <p>Kullanım deseni (controller):
 * <pre>
 *   var hit = idempotencyService.lookup(companyId, "SALES_INVOICE_CREATE", key);
 *   if (hit.isPresent()) return toDto(repo.findById(hit.get()).orElseThrow());
 *   ... kayıt oluştur ...
 *   idempotencyService.store(companyId, "SALES_INVOICE_CREATE", key, saved.getId());
 * </pre>
 */
@Service
public class IdempotencyService {

    private final IdempotencyKeyRepository repository;

    public IdempotencyService(IdempotencyKeyRepository repository) {
        this.repository = repository;
    }

    /** @return önceden işlenmiş çağrının {@code result_id}'si; anahtar yok/boşsa {@code empty}. */
    public Optional<Long> lookup(Long companyId, String scope, String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return repository.findByCompanyIdAndScopeAndIdemKey(companyId, scope, key.trim())
                .map(IdempotencyKey::getResultId);
    }

    public void store(Long companyId, String scope, String key, Long resultId) {
        if (key == null || key.isBlank()) {
            return;
        }
        IdempotencyKey k = new IdempotencyKey();
        k.setCompanyId(companyId);
        k.setScope(scope);
        k.setIdemKey(key.trim());
        k.setResultId(resultId);
        try {
            repository.saveAndFlush(k);
        } catch (DataIntegrityViolationException race) {
            // eşzamanlı ikinci çağrı zaten yazmış - yok say (ilk kayıt otoritedir).
        }
    }
}
