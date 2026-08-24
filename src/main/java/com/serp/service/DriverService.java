package com.serp.service;

import com.serp.domain.logistics.CarrierType;
import com.serp.domain.logistics.Driver;
import com.serp.repository.DriverRepository;
import com.serp.web.dto.DriverDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
 * Architecture" master prompt bölüm 6.B/6.D - Şoför Kartı doğrulama ve kayıt kuralları.
 */
@Service
public class DriverService {

    // Türkçe harfler dahil, yalnızca harf ve boşluk (bkz. "sofor_ad_soyad ... Sadece harf ve
    // boşluk kabul eder").
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L} ]+$");

    private final DriverRepository driverRepository;

    public DriverService(DriverRepository driverRepository) {
        this.driverRepository = driverRepository;
    }

    public List<Driver> list(Long companyId) {
        return driverRepository.findByCompanyIdAndIsDeletedFalseOrderByDriverFullNameAsc(companyId);
    }

    public Driver create(Long companyId, Long userId, DriverDto request) {
        Driver driver = new Driver();
        driver.setCompanyId(companyId);
        driver.setCreatedBy(userId);
        driver.setCreatedAt(LocalDateTime.now());
        applyAndValidate(driver, request);
        return driverRepository.save(driver);
    }

    public Driver update(Long companyId, Long id, DriverDto request) {
        Driver driver = driverRepository
                .findById(id)
                .filter(d -> companyId.equals(d.getCompanyId()) && !Boolean.TRUE.equals(d.getIsDeleted()))
                .orElseThrow(() -> new IllegalArgumentException("Şoför bulunamadı: id=" + id));
        applyAndValidate(driver, request);
        return driverRepository.save(driver);
    }

    public void softDelete(Long companyId, Long id) {
        Driver driver = driverRepository
                .findById(id)
                .filter(d -> companyId.equals(d.getCompanyId()) && !Boolean.TRUE.equals(d.getIsDeleted()))
                .orElseThrow(() -> new IllegalArgumentException("Şoför bulunamadı: id=" + id));
        driver.setIsDeleted(true);
        driverRepository.save(driver);
    }

    /** bkz. GÖREV bölüm 6.D - "Boşluksuz ve büyük harf formatlanarak saklanır" (Araç Plakası),
     * AYNI ilke sunucu tarafında da (istemci sanitizasyonuna KÖRÜ KÖRÜNE güvenilmez) tekrarlanır. */
    public static String sanitizePlate(String rawPlate) {
        return rawPlate == null ? "" : rawPlate.toUpperCase().replaceAll("[^A-ZÇĞİÖŞÜ0-9]", "");
    }

    private void applyAndValidate(Driver driver, DriverDto request) {
        String fullName = request.getDriverFullName() == null ? "" : request.getDriverFullName().trim();
        if (fullName.isEmpty()) {
            throw new BusinessRuleViolationException("Şoför Adı Soyadı zorunludur");
        }
        if (!NAME_PATTERN.matcher(fullName).matches()) {
            throw new BusinessRuleViolationException("Şoför Adı Soyadı yalnızca harf ve boşluk içerebilir");
        }

        String nationalId = request.getDriverNationalId() == null ? "" : request.getDriverNationalId().trim();
        if (nationalId.isEmpty()) {
            throw new BusinessRuleViolationException("Şoför TCKN/Pasaport No zorunludur");
        }
        // bkz. GÖREV bölüm 6.B - "Türk vatandaşı için 11 hane (MOD11), Yabancı için alfanümerik
        // pasaport no": TAM 11 haneli sayısal girişler TCKN kabul edilip MOD11 ile doğrulanır;
        // diğer tüm formatlar (harf içeren, farklı uzunlukta) yabancı pasaport no sayılır, format
        // serbesttir.
        if (nationalId.matches("\\d{11}") && !TcknValidator.isValidMod11(nationalId)) {
            throw new BusinessRuleViolationException("Geçersiz TCKN (MOD11 doğrulaması başarısız)");
        }

        String plate = sanitizePlate(request.getDefaultPlate());
        if (plate.isEmpty()) {
            throw new BusinessRuleViolationException("Varsayılan Plaka zorunludur");
        }

        if (request.getCarrierType() == null || request.getCarrierType().isBlank()) {
            throw new BusinessRuleViolationException("Taşıyıcı Tipi zorunludur");
        }
        CarrierType carrierType;
        try {
            carrierType = CarrierType.valueOf(request.getCarrierType());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleViolationException("Geçersiz Taşıyıcı Tipi: " + request.getCarrierType());
        }

        String carrierTitle = request.getCarrierTitle() == null ? "" : request.getCarrierTitle().trim();
        if (carrierTitle.isEmpty()) {
            throw new BusinessRuleViolationException("Taşıyıcı Ünvanı zorunludur");
        }

        // bkz. GÖREV bölüm 6.D - "VKN Validation Guard": Şirket ise 10 haneli VKN, Şahıs ise 11
        // haneli TCKN - sunucu tarafı NİHAİ hakemdir (istemci yalnızca anlık geri bildirim verir).
        String taxOrNationalId = request.getCarrierTaxOrNationalId() == null ? "" : request.getCarrierTaxOrNationalId().trim();
        if (carrierType == CarrierType.SIRKET && !taxOrNationalId.matches("\\d{10}")) {
            throw new BusinessRuleViolationException("⚠️ Şirketler için 10 haneli VKN girmelisiniz!");
        }
        if (carrierType == CarrierType.SAHIS) {
            if (!taxOrNationalId.matches("\\d{11}")) {
                throw new BusinessRuleViolationException("Şahıs nakliyeciler için 11 haneli TCKN girmelisiniz");
            }
            if (!TcknValidator.isValidMod11(taxOrNationalId)) {
                throw new BusinessRuleViolationException("Geçersiz Taşıyıcı TCKN (MOD11 doğrulaması başarısız)");
            }
        }

        driver.setDriverFullName(fullName);
        driver.setDriverNationalId(nationalId);
        driver.setDefaultPlate(plate);
        driver.setCarrierType(carrierType);
        driver.setCarrierTitle(carrierTitle);
        driver.setCarrierTaxOrNationalId(taxOrNationalId);
        if (request.getIsActive() != null) {
            driver.setIsActive(request.getIsActive());
        }
    }
}
