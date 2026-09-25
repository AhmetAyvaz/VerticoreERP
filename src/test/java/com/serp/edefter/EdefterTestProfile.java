package com.serp.edefter;

import com.serp.domain.company.Company;
import com.serp.repository.CompanyRepository;

/** e-Defter üretimi için zorunlu Şirket Profili (mükellef + mali müşavir) bilgilerini test şirketine yazar (test işlemi geri alınır). */
final class EdefterTestProfile {

    private EdefterTestProfile() {}

    static void complete(CompanyRepository companies) {
        Company c = companies.findById(1L).orElseThrow();
        c.setTaxNumber("1234567890");
        c.setName("Demo Ticaret A.Ş.");
        c.setPhone("03121111111");
        c.setEmail("info@demo.com.tr");
        c.setWebsite("www.demo.com.tr");
        c.setAddress("Atatürk Caddesi");
        c.setBuildingNumber("26/4");
        c.setCity("Ankara");
        c.setPostalCode("06110");
        c.setCountry("Türkiye");
        c.setNaceCode("47.19.01");
        c.setAccountantName("SMMM Ali Can");
        c.setAccountantEngagement("SMMM sözleşmesi, 2017-01-01, M10120");
        companies.saveAndFlush(c);
    }
}
