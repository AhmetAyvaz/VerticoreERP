package com.serp.web;

import com.serp.repository.TrDistrictRepository;
import com.serp.repository.TrProvinceRepository;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. FieldConfigController (/api/config/fields) ile ayni desen - salt-okunur,
 * company_id'den bagimsiz statik referans veri. Adres formlarindaki Il -> Ilce
 * (Cascading Dropdown) icindir (bkz. PROGRESS.md madde 34, V14 migration).
 * Mahalle (neighborhood) icin guvenilir eksiksiz veri olmadigindan bir uc nokta
 * yok - o alan hala serbest metin (bkz. party_addresses.neighborhood).
 */
@RestController
public class AddressReferenceController {

    private final TrProvinceRepository provinceRepository;
    private final TrDistrictRepository districtRepository;

    public AddressReferenceController(TrProvinceRepository provinceRepository, TrDistrictRepository districtRepository) {
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
    }

    @GetMapping("/api/config/provinces")
    public List<Map<String, Object>> provinces() {
        return provinceRepository.findAllByOrderByNameAsc().stream()
                .map(p -> Map.<String, Object>of("id", p.getId(), "plateCode", p.getPlateCode(), "name", p.getName()))
                .toList();
    }

    @GetMapping("/api/config/districts")
    public List<Map<String, Object>> districts(@RequestParam Long provinceId) {
        return districtRepository.findByProvinceIdOrderByNameAsc(provinceId).stream()
                .map(d -> Map.<String, Object>of("id", d.getId(), "name", d.getName()))
                .toList();
    }
}
