package com.serp.service.excel;

import com.serp.domain.common.PartyType;
import com.serp.service.excel.descriptor.MasterDataDescriptor;
import com.serp.service.excel.descriptor.PartyGroupDescriptor;
import com.serp.web.CustomerGroupController;
import com.serp.web.MasterDataController;
import com.serp.web.SupplierGroupController;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * bkz. PROGRESS madde 120 bölüm 3 - kategori-parametrik descriptor bean'leri.
 * MasterData: 6 sistem tanımı + 4 HR tanımı (hepsi `master_data_items`). PartyGroup: Müşteri/Tedarikçi.
 */
@Configuration
public class ExcelDescriptorConfig {

    // --- Sistem tanımları (stage 10) ---
    @Bean
    ExcelEntityDescriptor mdCurrency(MasterDataController c) {
        return new MasterDataDescriptor("MD_CURRENCY", "CURRENCY", "Para Birimleri", 10, c);
    }

    @Bean
    ExcelEntityDescriptor mdVatRate(MasterDataController c) {
        return new MasterDataDescriptor("MD_VAT_RATE", "VAT_RATE", "KDV Oranları", 10, c);
    }

    @Bean
    ExcelEntityDescriptor mdTaxOffice(MasterDataController c) {
        return new MasterDataDescriptor("MD_TAX_OFFICE", "TAX_OFFICE", "Vergi Daireleri", 10, c);
    }

    @Bean
    ExcelEntityDescriptor mdInvoiceProfile(MasterDataController c) {
        return new MasterDataDescriptor("MD_INVOICE_PROFILE", "INVOICE_PROFILE", "Fatura Senaryoları", 10, c);
    }

    @Bean
    ExcelEntityDescriptor mdInvoiceType(MasterDataController c) {
        return new MasterDataDescriptor("MD_INVOICE_TYPE", "INVOICE_TYPE", "Fatura Tipleri", 10, c);
    }

    @Bean
    ExcelEntityDescriptor mdPaymentType(MasterDataController c) {
        return new MasterDataDescriptor("MD_PAYMENT_TYPE", "PAYMENT_TYPE", "Ödeme Tipleri", 10, c);
    }

    // --- Organizasyon / HR tanımları (stage 20) ---
    @Bean
    ExcelEntityDescriptor mdHrDepartment(MasterDataController c) {
        return new MasterDataDescriptor("MD_HR_DEPARTMENT", "HR_DEPARTMENT", "Departmanlar", 20, c);
    }

    @Bean
    ExcelEntityDescriptor mdHrJobTitle(MasterDataController c) {
        return new MasterDataDescriptor("MD_HR_JOB_TITLE", "HR_JOB_TITLE", "Ünvanlar", 20, c);
    }

    @Bean
    ExcelEntityDescriptor mdHrEmploymentType(MasterDataController c) {
        return new MasterDataDescriptor("MD_HR_EMPLOYMENT_TYPE", "HR_EMPLOYMENT_TYPE", "Çalışma Türleri", 20, c);
    }

    @Bean
    ExcelEntityDescriptor mdHrLeaveType(MasterDataController c) {
        return new MasterDataDescriptor("MD_HR_LEAVE_TYPE", "HR_LEAVE_TYPE", "İzin Türleri", 20, c);
    }

    // --- Party grupları (stage 30) ---
    @Bean
    ExcelEntityDescriptor customerGroups(CustomerGroupController c, ExcelLookups lookups) {
        return new PartyGroupDescriptor("CUSTOMER_GROUPS", "Müşteri Grupları", PartyType.CUSTOMER,
                c::list, dto -> c.create(dto), lookups);
    }

    @Bean
    ExcelEntityDescriptor supplierGroups(SupplierGroupController c, ExcelLookups lookups) {
        return new PartyGroupDescriptor("SUPPLIER_GROUPS", "Tedarikçi Grupları", PartyType.SUPPLIER,
                c::list, dto -> c.create(dto), lookups);
    }
}
