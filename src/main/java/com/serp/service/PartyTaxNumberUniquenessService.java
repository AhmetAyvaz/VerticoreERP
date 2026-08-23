package com.serp.service;

import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.SupplierRepository;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 1 - "Cari Kart Unique VKN/TCKN Kısıtı". DB katmanında V33'teki partial UNIQUE
 * index ZATEN son savunma hattıdır (API atlanıp doğrudan çağrılsa bile veri bütünlüğü
 * korunur - bkz. FieldDefinitionValidationService sınıf yorumundaki AYNI ilke); bu servis
 * API katmanında AYNI kuralı ÖNCEDEN kontrol edip kullanıcıya (UI mesajı için) anlamlı bir
 * 409 + Türkçe mesaj döndürmek içindir (DB constraint ihlali ham bir SQL hatası olurdu).
 *
 * <p>'1111111111' (Yurt Dışı Cariler) ve '2222222222' (Nihai Tüketiciler) şablon değerleri
 * kontrolden MUAFTIR - birden fazla cari kartın aynı şablon VKN'sini paylaşması KASITLIDIR.
 */
@Service
public class PartyTaxNumberUniquenessService {

    private static final Set<String> EXEMPT_TEMPLATE_VALUES = Set.of("1111111111", "2222222222");

    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;

    public PartyTaxNumberUniquenessService(CustomerRepository customerRepository, SupplierRepository supplierRepository) {
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
    }

    /** @param excludeId güncelleme senaryosunda kendi kaydını çakışma olarak SAYMAMAK için (create'te null geçilir). */
    public void assertCustomerTaxNumberUnique(Long companyId, String taxNumber, Long excludeId) {
        if (isExempt(taxNumber)) {
            return;
        }
        List<Customer> existing = customerRepository.findByCompanyIdAndTaxNumberAndIsDeletedFalse(companyId, taxNumber);
        boolean conflict = existing.stream().anyMatch(c -> !c.getId().equals(excludeId));
        if (conflict) {
            throw new BusinessRuleViolationException("Bu VKN/TCKN ile kayıtlı bir cari zaten mevcut");
        }
    }

    public void assertSupplierTaxNumberUnique(Long companyId, String taxNumber, Long excludeId) {
        if (isExempt(taxNumber)) {
            return;
        }
        List<Supplier> existing = supplierRepository.findByCompanyIdAndTaxNumberAndIsDeletedFalse(companyId, taxNumber);
        boolean conflict = existing.stream().anyMatch(s -> !s.getId().equals(excludeId));
        if (conflict) {
            throw new BusinessRuleViolationException("Bu VKN/TCKN ile kayıtlı bir cari zaten mevcut");
        }
    }

    private boolean isExempt(String taxNumber) {
        return taxNumber == null || taxNumber.isBlank() || EXEMPT_TEMPLATE_VALUES.contains(taxNumber);
    }
}
