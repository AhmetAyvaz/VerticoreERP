package com.serp.service;

import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.SupplierRepository;
import com.serp.web.dto.TaxIdentityAuditRowDto;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. GIB_GONDERIM_DENETIM_RAPORU.md BULGA-4 - müşteri id=13'ün (Ahmet Yılmaz) geçersiz
 * TCKN'sinin kök nedeni "eski veri" olarak netleşti: VKN/TCKN sağlama doğrulaması
 * ({@code CustomerController#assertValidTaxIdentity}, PROGRESS madde 135) 2026-09-04'te
 * eklendi; bu tarihten ÖNCE oluşturulmuş kayıtlar geriye dönük taranmadı. Bu servis
 * TEK SEFERLİK, salt-okunur bir denetim raporu üretir - hiçbir kaydı değiştirmez; amaç
 * kullanıcının bu kayıtları elle düzeltebilmesi (ya da bilerek görmezden gelmesi) için
 * görünürlük sağlamak. Her "GİB'e Gönder" çağrısında AYRICA anlık kontrol de yapılır
 * (bkz. SalesInvoiceService/PurchaseInvoiceService/DeliveryNoteService#sendToGib) - bu
 * denetim ikisinin YERİNE GEÇMEZ, yalnızca toplu/proaktif görünürlük içindir.
 */
@Service
public class DataQualityAuditService {

    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;

    public DataQualityAuditService(CustomerRepository customerRepository, SupplierRepository supplierRepository) {
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
    }

    @Transactional(readOnly = true)
    public List<TaxIdentityAuditRowDto> auditTaxIdentities(Long companyId) {
        List<TaxIdentityAuditRowDto> rows = new ArrayList<>();
        for (Customer c : customerRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            checkOne(c.getTaxNumber()).ifPresent(reason ->
                    rows.add(new TaxIdentityAuditRowDto("CUSTOMER", c.getId(), c.getCompanyName(), c.getTaxNumber(), reason)));
        }
        for (Supplier s : supplierRepository.findByCompanyIdAndIsDeletedFalse(companyId)) {
            checkOne(s.getTaxNumber()).ifPresent(reason ->
                    rows.add(new TaxIdentityAuditRowDto("SUPPLIER", s.getId(), s.getCompanyName(), s.getTaxNumber(), reason)));
        }
        return rows;
    }

    private java.util.Optional<String> checkOne(String taxNumber) {
        if (taxNumber == null || taxNumber.isBlank()) {
            return java.util.Optional.empty();
        }
        String tn = taxNumber.trim();
        if (!tn.matches("\\d{10}") && !tn.matches("\\d{11}")) {
            // Yabancı/alfanümerik kimlikler bu denetimin kapsamı dışında (bkz. TcknValidator).
            return java.util.Optional.empty();
        }
        if (TcknValidator.isValidTcknOrVkn(tn)) {
            return java.util.Optional.empty();
        }
        String kind = tn.length() == 11 ? "TCKN" : "VKN";
        return java.util.Optional.of("Geçersiz " + kind + " (sağlama/kontrol hanesi hatalı)");
    }
}
