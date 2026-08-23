package com.serp.service;

import com.serp.domain.accounting.CariMovement;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.common.PartyType;
import com.serp.repository.CariMovementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. {@link com.serp.domain.accounting.CariMovement} sınıf yorumu - "SERP Fatura, e-İrsaliye,
 * Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master prompt bölüm 10. Bir Yevmiye
 * Fişi'nin (MANUEL, {@code entryType != OTOMATIK}) POSTED'a geçtiği (ya da Ters Kayıt/Storno
 * ile tersinin postalandığı) anda, 120/320 alt hesabına ve bir Cari Karta ({@code partyType}/
 * {@code partyId}) sahip HER satır için bir {@code cari_movements} kaydı yazar ve carinin
 * bakiyesini bu satırın NET etkisi kadar (doğrudan `=` ile EZMEDEN, mevcut bakiyeye `+=`
 * ekleyerek) günceller.
 */
@Service
public class CariMovementService {

    private final CariMovementRepository cariMovementRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;

    public CariMovementService(
            CariMovementRepository cariMovementRepository, CustomerRepository customerRepository, SupplierRepository supplierRepository) {
        this.cariMovementRepository = cariMovementRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
    }

    @Transactional
    public void recordForJournalEntry(JournalEntry entry) {
        for (JournalEntryLine line : entry.getLines()) {
            if (line.getPartyType() == null || line.getPartyId() == null) {
                continue;
            }
            if (!isPartyAccount(line.getAccountCode())) {
                continue;
            }
            CariMovement movement = new CariMovement();
            movement.setCompanyId(entry.getCompanyId());
            movement.setPartyType(line.getPartyType());
            movement.setPartyId(line.getPartyId());
            movement.setSourceType("JOURNAL_ENTRY");
            movement.setSourceId(entry.getId());
            movement.setMovementDate(entry.getEntryDate());
            movement.setDebit(nz(line.getDebit()));
            movement.setCredit(nz(line.getCredit()));
            movement.setDescription("Yevmiye Fişi No: " + entry.getEntryNumber() + (line.getDescription() != null ? " - " + line.getDescription() : ""));
            movement.setCreatedBy(entry.getCreatedBy());
            movement.setCreatedAt(LocalDateTime.now());
            cariMovementRepository.save(movement);

            applyBalanceDelta(line.getPartyType(), line.getPartyId(), netDelta(line.getPartyType(), nz(line.getDebit()), nz(line.getCredit())));
        }
    }

    /** 120 (Alıcılar) hesap grubunun 12x/120.xx kollarını, 320 (Satıcılar) hesap grubunun
     * 32x/320.xx kollarını kapsar - bkz. JournalEntryController#create içindeki AYNI "120/320
     * ile başlıyorsa" kuralı (bölüm 3.B.6). */
    private boolean isPartyAccount(String accountCode) {
        return accountCode != null && (accountCode.startsWith("120") || accountCode.startsWith("320"));
    }

    /** 120 Alıcılar DEBIT-normal (borç artırır=bakiye artırır); 320 Satıcılar CREDIT-normal
     * (alacak artırır=bakiye artırır) - bkz. PaymentController/ReturnController'daki AYNI
     * yön kuralı (kod tabanında zaten yerleşik konvansiyon). */
    private BigDecimal netDelta(PartyType partyType, BigDecimal debit, BigDecimal credit) {
        return partyType == PartyType.CUSTOMER ? debit.subtract(credit) : credit.subtract(debit);
    }

    private void applyBalanceDelta(PartyType partyType, Long partyId, BigDecimal delta) {
        if (partyType == PartyType.CUSTOMER) {
            customerRepository.findById(partyId).ifPresent(customer -> {
                customer.setBalance(nz(customer.getBalance()).add(delta));
                customerRepository.save(customer);
            });
        } else if (partyType == PartyType.SUPPLIER) {
            supplierRepository.findById(partyId).ifPresent(supplier -> {
                supplier.setBalance(nz(supplier.getBalance()).add(delta));
                supplierRepository.save(supplier);
            });
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
