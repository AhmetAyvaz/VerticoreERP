package com.serp.service;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollAccountMapping;
import com.serp.domain.hr.PayrollAccountMappingDimensionType;
import com.serp.domain.hr.PayrollAccountRole;
import com.serp.domain.parameter.MasterDataItem;
import com.serp.repository.MasterDataItemRepository;
import com.serp.repository.PayrollAccountMappingRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" çözümleme katmanı. {@code
 * AccountMappingResolverService} (Cari) İLE AYNI öncelik ilkesi, 3 katmanlı: (1) PERSONEL-özel
 * override → (2) DEPARTMAN-özel override → (3) ŞİRKET-geneli override (kullanıcının 2026-09-18
 * isteği: "sistem bu sayfalara göre çalışır, hiçbir şey kodda kalmıyor" - bir rolün varsayılan
 * hesabı artık kod değişikliği GEREKMEDEN, bu sayfadan şirket bazında değiştirilebilir) →
 * (4) yalnızca HİÇ ŞİRKET-geneli eşleştirme YOKSA {@link PayrollAccountRole#defaultAccountCode()}
 * (kod içi, bugünkü/bu proje ÖNCESİ davranışla BİREBİR aynı 4 sabit hesaba düşen SON ÇARE).
 *
 * <p>DEPARTMAN boyutu için {@code Employee.department} bir SERBEST METİN KOD'dur (master_data_items
 * HR_DEPARTMENT kategorisine "gevşek bağlanma" - {@link MasterDataItem} sınıf yorumuna bakınız,
 * FK DEĞİL) - bu yüzden çözümleme sırasında kod → {@code MasterDataItem.id} dönüşümü burada
 * yapılır ({@link PayrollAccountMapping#getDimensionValueId()} Product/Category (madde 235) İLE
 * AYNI numerik-id yaklaşımını korumak için).
 */
@Service
public class PayrollAccountMappingResolverService {

    /** bkz. sınıf yorumu - ŞİRKET boyutu gerçek bir varlığa (Employee/MasterDataItem) bağlı
     * değildir, sabit bir sentinel id kullanır (Employee.id/MasterDataItem.id hiçbir zaman 0
     * olamaz - IDENTITY üretimi 1'den başlar). */
    public static final Long COMPANY_WIDE_DIMENSION_VALUE_ID = 0L;

    private final PayrollAccountMappingRepository repository;
    private final MasterDataItemRepository masterDataItemRepository;

    public PayrollAccountMappingResolverService(
            PayrollAccountMappingRepository repository, MasterDataItemRepository masterDataItemRepository) {
        this.repository = repository;
        this.masterDataItemRepository = masterDataItemRepository;
    }

    /** bkz. sınıf yorumu - {@code companyId} için HİÇ aktif eşleştirme yoksa motor eski toplu-
     * postalama yoluna düşer (performans + sıfır regresyon garantisi). */
    public boolean hasAnyMapping(Long companyId) {
        return repository.existsByCompanyIdAndIsActiveTrue(companyId);
    }

    /** Departman kodunu (Employee.department) master_data_items.id'ye çözer - bulunamazsa (kod
     * boş/silinmiş/tanımsız) departman boyutu ÇÖZÜLEMEZ, yalnızca personel-özel override + sabit
     * varsayılan devreye girer (sessizce, log.warn dahi gerekmez - bu geçerli bir "departmansız
     * personel" durumu). */
    public Long resolveDepartmentDimensionId(Long companyId, String departmentCode) {
        if (departmentCode == null || departmentCode.isBlank()) {
            return null;
        }
        return masterDataItemRepository.findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(companyId, "HR_DEPARTMENT", departmentCode)
                .map(MasterDataItem::getId).orElse(null);
    }

    /** bkz. sınıf yorumu - 3 katmanlı öncelik, yalnızca AÇIKÇA tanımlı bir override varsa dolu
     * döner (varsayılana DÜŞMEZ - bkz. {@link #resolveOrDefault}). {@code departmentDimensionId}
     * önceden {@link #resolveDepartmentDimensionId} ile çözülüp çağırana (motor) TAŞINIR - aynı
     * bordro dönemi içinde aynı departmandaki her personel için TEKRAR sorgulanmasın diye (N+1
     * önleyici). */
    public Optional<String> resolveOverride(Long companyId, String baseCode, Employee employee, Long departmentDimensionId) {
        Optional<PayrollAccountMapping> personelMatch = repository
                .findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
                        companyId, PayrollAccountMappingDimensionType.PERSONEL, employee.getId(), baseCode);
        if (personelMatch.isPresent()) {
            return Optional.of(personelMatch.get().getTargetAccountCode());
        }
        if (departmentDimensionId != null) {
            Optional<PayrollAccountMapping> deptMatch = repository
                    .findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
                            companyId, PayrollAccountMappingDimensionType.DEPARTMAN, departmentDimensionId, baseCode);
            if (deptMatch.isPresent()) {
                return Optional.of(deptMatch.get().getTargetAccountCode());
            }
        }
        Optional<PayrollAccountMapping> companyMatch = repository
                .findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
                        companyId, PayrollAccountMappingDimensionType.SIRKET, COMPANY_WIDE_DIMENSION_VALUE_ID, baseCode);
        return companyMatch.map(PayrollAccountMapping::getTargetAccountCode);
    }

    /** bkz. {@link #resolveOverride} - override yoksa {@link PayrollAccountRole#defaultAccountCode()}
     * döner ("pure split" roller İÇİN - bunların defaultu her zaman doludur, bkz. sınıf yorumu). */
    public String resolveOrDefault(Long companyId, String baseCode, Employee employee, Long departmentDimensionId) {
        return resolveOverride(companyId, baseCode, employee, departmentDimensionId)
                .orElseGet(() -> PayrollAccountRole.byCode(baseCode).defaultAccountCode());
    }
}
