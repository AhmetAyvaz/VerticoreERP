package com.serp.service;

import com.serp.domain.hr.EmployeeAddress;
import com.serp.domain.hr.EmployeeAddressType;
import com.serp.repository.EmployeeAddressRepository;
import com.serp.web.dto.hr.EmployeeAddressDto;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. {@link PartyAddressUpsertService} ile BİREBİR AYNI desen (Personel formu "İletişim &
 * Adres Bilgileri" bölümü ana Kaydet isteğinin payload'ı içinde `addresses` olarak gönderilir,
 * TEK transaction'da - çağıran controller metodunun kendi @Transactional'ı - upsert edilir):
 * id'si olan ve mevcut bir kayda karşılık gelen satırlar güncellenir, id'si olmayan satırlar
 * yeni eklenir, istekte artık bulunmayan satırlar soft-delete edilir. `PartyAddress`in
 * BAĞIMSIZ iki switch'inin ({@code isDefaultBilling}/{@code isDefaultShipping}) aksine burada
 * TEK bir {@code isDefault} switch'i vardır - aynı "önce tümünü false'a çek, sonra istenen
 * satırı true'ya çek" sırası (kısmi UNIQUE index yok, ama yine de tutarlılık için aynı desen
 * korundu).
 */
@Service
public class EmployeeAddressUpsertService {

    private final EmployeeAddressRepository employeeAddressRepository;

    public EmployeeAddressUpsertService(EmployeeAddressRepository employeeAddressRepository) {
        this.employeeAddressRepository = employeeAddressRepository;
    }

    public void upsert(Long companyId, Long employeeId, List<EmployeeAddressDto> requested) {
        List<EmployeeAddress> existing =
                employeeAddressRepository.findByCompanyIdAndEmployeeIdAndIsDeletedFalseOrderByIdAsc(companyId, employeeId);

        Set<Long> keptIds = new HashSet<>();
        Long wantsDefaultId = null;
        if (requested != null) {
            for (EmployeeAddressDto req : requested) {
                EmployeeAddress address = null;
                if (req.getId() != null) {
                    address = existing.stream().filter(a -> a.getId().equals(req.getId())).findFirst().orElse(null);
                }
                boolean isNew = address == null;
                if (isNew) {
                    address = new EmployeeAddress();
                    address.setCompanyId(companyId);
                    address.setEmployeeId(employeeId);
                    address.setCreatedAt(LocalDateTime.now());
                }
                address.setAddressType(req.getAddressType() == null ? EmployeeAddressType.EV : EmployeeAddressType.valueOf(req.getAddressType()));
                address.setCity(req.getCity());
                address.setDistrict(req.getDistrict());
                address.setFullAddress(req.getFullAddress());
                address.setPhone(req.getPhone());
                // bkz. sinif yorumu - once FALSE yazilir, hangi satirin true olacagi asagida cozulur.
                address.setIsDefault(false);
                address.setUpdatedAt(LocalDateTime.now());
                EmployeeAddress saved = employeeAddressRepository.save(address);
                keptIds.add(saved.getId());
                if (Boolean.TRUE.equals(req.getIsDefault())) {
                    wantsDefaultId = saved.getId();
                }
            }
        }

        for (EmployeeAddress old : existing) {
            if (!keptIds.contains(old.getId())) {
                old.setIsDeleted(true);
                old.setUpdatedAt(LocalDateTime.now());
                employeeAddressRepository.save(old);
            }
        }

        if (wantsDefaultId != null) {
            Long targetId = wantsDefaultId;
            employeeAddressRepository
                    .findByCompanyIdAndEmployeeIdAndIsDeletedFalseOrderByIdAsc(companyId, employeeId)
                    .stream()
                    .filter(a -> a.getId().equals(targetId))
                    .findFirst()
                    .ifPresent(a -> {
                        a.setIsDefault(true);
                        employeeAddressRepository.save(a);
                    });
        }
    }
}
