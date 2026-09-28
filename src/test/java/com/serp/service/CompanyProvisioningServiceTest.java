package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.user.Role;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRoleAssignment;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.FieldDefinitionRepository;
import com.serp.repository.MasterDataItemRepository;
import com.serp.repository.NumeratorRepository;
import com.serp.repository.PostingRuleRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.RoleRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.IncomeTaxWithholdingCodeRepository;
import com.serp.repository.TaxExemptionReasonRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WithholdingTaxCodeRepository;
import com.serp.repository.UserRoleAssignmentRepository;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. madde 159 (kullanıcı direktifi) — Çoklu Şirket FAZ 2 "Yeni Şirket Oluşturma"nın gerçek
 * PostgreSQL üzerinde uçtan uca doğrulaması ({@code @Transactional} rollback - hiçbir kalıcı
 * test verisi bırakmaz). Şablon şirket = company_id 1 (gerçek/canlı veri).
 */
@SpringBootTest
@Transactional
class CompanyProvisioningServiceTest {

    private static final Long TEMPLATE = 1L;

    @Autowired CompanyProvisioningService companyProvisioningService;
    @Autowired RoleRepository roleRepository;
    @Autowired RolePermissionRepository rolePermissionRepository;
    @Autowired ChartOfAccountRepository chartOfAccountRepository;
    @Autowired MasterDataItemRepository masterDataItemRepository;
    @Autowired FieldDefinitionRepository fieldDefinitionRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired NumeratorRepository numeratorRepository;
    @Autowired PostingRuleRepository postingRuleRepository;
    @Autowired UserRepository userRepository;
    @Autowired ParameterResolver parameterResolver;
    @Autowired WithholdingTaxCodeRepository withholdingTaxCodeRepository;
    @Autowired TaxExemptionReasonRepository taxExemptionReasonRepository;
    @Autowired IncomeTaxWithholdingCodeRepository incomeTaxWithholdingCodeRepository;
    @Autowired UserRoleAssignmentRepository userRoleAssignmentRepository;

    @Test
    void clonesTemplateCompanyReferenceDataAndCreatesFirstAdmin() {
        long seq = System.nanoTime() % 1_000_000;
        CompanyProfileDto profile = new CompanyProfileDto();
        profile.setName("Test Klon A.Ş. " + seq);
        profile.setTaxNumber(String.format("9%09d", System.nanoTime() % 1_000_000_000L));
        profile.setCity("İstanbul");

        String adminUsername = "provtest_" + seq;
        var result = companyProvisioningService.createCompany(TEMPLATE, profile, "Test Admin", adminUsername);
        Long newId = result.company().getId();
        assertThat(newId).isNotNull().isNotEqualTo(TEMPLATE);
        assertThat(result.company().getName()).isEqualTo(profile.getName());

        // Vergi referansları (KDV tevkifat kodları, istisna nedenleri, stopaj kodları) şablondan gelir.
        assertThat(withholdingTaxCodeRepository.findByCompanyIdOrderByCodeAsc(newId))
                .hasSameSizeAs(withholdingTaxCodeRepository.findByCompanyIdOrderByCodeAsc(TEMPLATE)).isNotEmpty();
        assertThat(taxExemptionReasonRepository.findByCompanyIdOrderByCodeAsc(newId))
                .hasSameSizeAs(taxExemptionReasonRepository.findByCompanyIdOrderByCodeAsc(TEMPLATE)).isNotEmpty();
        assertThat(incomeTaxWithholdingCodeRepository.findFirstByCompanyIdAndReceiptTypeAndIsActiveTrue(newId, "SMM")).isPresent();

        // Yıl-bazlı bordro parametreleri (tarihli) yeni şirkete de gelir: 2026 asgari ücret ve SGK tavanı.
        var at = java.time.LocalDate.of(2026, 6, 1);
        assertThat(parameterResolver.resolveBigDecimal(newId, "HR_MIN_WAGE_GROSS", com.serp.domain.parameter.ScopeContext.company(), at, null))
                .isEqualByComparingTo("33030");
        assertThat(parameterResolver.resolveBigDecimal(newId, "HR_SGK_CEILING", com.serp.domain.parameter.ScopeContext.company(), at, null))
                .isEqualByComparingTo("297270");

        // Roller — yalnızca isSystem=true olanlar (QA/test rolleri KLONLANMAZ).
        long templateSystemRoles = roleRepository.findByCompanyIdOrderByNameAsc(TEMPLATE).stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsSystem())).count();
        List<Role> newRoles = roleRepository.findByCompanyIdOrderByNameAsc(newId);
        assertThat(newRoles).hasSize((int) templateSystemRoles);
        assertThat(newRoles).allMatch(r -> Boolean.TRUE.equals(r.getIsSystem()));
        Role newAdminRole = newRoles.stream().filter(r -> "ADMIN".equals(r.getCode())).findFirst().orElseThrow();

        // role_permissions - ADMIN rolünün izin sayısı şablonla AYNI olmalı.
        Role templateAdminRole = roleRepository.findByCompanyIdOrderByNameAsc(TEMPLATE).stream()
                .filter(r -> "ADMIN".equals(r.getCode())).findFirst().orElseThrow();
        assertThat(rolePermissionRepository.findByRoleId(newAdminRole.getId()))
                .hasSameSizeAs(rolePermissionRepository.findByRoleId(templateAdminRole.getId()));

        // Hesap Planı - silinmemiş kayıtlar birebir, parent_code (iş anahtarı) KORUNUR.
        // Şablonun cari/kasa/banka alt hesapları (120.02, 320.05, 100.02, 102.03 ...) yeni şirkete SIZMAZ.
        long templateCoaCount = chartOfAccountRepository.findByCompanyId(TEMPLATE).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()) && !CompanyProvisioningService.isTemplateOwnedSubAccount(a.getAccountCode())).count();
        assertThat(chartOfAccountRepository.findByCompanyId(newId)).hasSize((int) templateCoaCount)
                .noneMatch(a -> CompanyProvisioningService.isTemplateOwnedSubAccount(a.getAccountCode()))
                .anyMatch(a -> "120.01".equals(a.getAccountCode()));

        // Master data - TAX_OFFICE hariç tüm kategoriler (bkz. V228/docs/muhasebe-hesap-tanimlari-
        // tasarim.md: Vergi Daireleri uydurma örnek veriydi, yeni şirkete artık KLONLANMAZ).
        long templateNonTaxOfficeCount = masterDataItemRepository.findByCompanyId(TEMPLATE).stream()
                .filter(m -> !"TAX_OFFICE".equals(m.getCategory())).count();
        List<com.serp.domain.parameter.MasterDataItem> newMasterData = masterDataItemRepository.findByCompanyId(newId);
        assertThat(newMasterData).hasSize((int) templateNonTaxOfficeCount);
        assertThat(newMasterData).noneMatch(m -> "TAX_OFFICE".equals(m.getCategory()));

        // Fatura/Ödeme Tipi çekirdek satırları (kod tarafından string ile karşılaştırılıyor) klonda
        // da isSystem=true kalır - yeni şirkette de rename/silme korumalı.
        assertThat(newMasterData)
                .filteredOn(m -> "INVOICE_TYPE".equals(m.getCategory())
                        && Set.of("SATIS", "IADE", "TEVKIFAT", "ISTISNA").contains(m.getCode()))
                .hasSize(4).allMatch(m -> Boolean.TRUE.equals(m.getIsSystem()));
        assertThat(newMasterData)
                .filteredOn(m -> "PAYMENT_TYPE".equals(m.getCategory())
                        && Set.of("NAKIT", "KREDI_KARTI", "HAVALE_EFT", "CEK_SENET").contains(m.getCode()))
                .hasSize(4).allMatch(m -> Boolean.TRUE.equals(m.getIsSystem()));
        // TRY klonda da sistem para birimi kalır.
        assertThat(newMasterData)
                .filteredOn(m -> "CURRENCY".equals(m.getCategory()) && "TRY".equals(m.getCode()))
                .singleElement().satisfies(m -> assertThat(m.getIsSystemCurrency()).isTrue());

        // Alan tanımları.
        assertThat(fieldDefinitionRepository.findByCompanyIdAndIsDeletedFalse(newId))
                .hasSameSizeAs(fieldDefinitionRepository.findByCompanyIdAndIsDeletedFalse(TEMPLATE));

        // system_parameters - SIR anahtarlar (SMTP/SMS kimlik bilgileri) ASLA klonlanmaz.
        List<SystemParameter> newParams = systemParameterRepository.findByCompanyId(newId);
        Set<String> secretKeys = Set.of("SMTP_PASSWORD", "SMS_API_KEY", "SMS_API_SECRET");
        assertThat(newParams).noneMatch(p -> secretKeys.contains(p.getParamKey()));
        long templateNonSecretCount = systemParameterRepository.findByCompanyId(TEMPLATE).stream()
                .filter(p -> !secretKeys.contains(p.getParamKey())).count();
        assertThat(newParams).hasSize((int) templateNonSecretCount);

        // Numaratörler - yapı klonlanır AMA sayaç SIFIRDAN başlar (şablonun o anki sayacı DEĞİL).
        var newNumerators = numeratorRepository.findByCompanyIdOrderByObjectTypeAsc(newId);
        assertThat(newNumerators).hasSameSizeAs(numeratorRepository.findByCompanyIdOrderByObjectTypeAsc(TEMPLATE));
        assertThat(newNumerators).allMatch(n -> n.getCurrentCounter() == 0L);

        // Muhasebe otomasyon kuralları + satırları.
        var newRules = postingRuleRepository.findByCompanyId(newId);
        var templateRules = postingRuleRepository.findByCompanyId(TEMPLATE);
        assertThat(newRules).hasSameSizeAs(templateRules);
        int templateLineCount = templateRules.stream().mapToInt(r -> r.getLines().size()).sum();
        int newLineCount = newRules.stream().mapToInt(r -> r.getLines().size()).sum();
        assertThat(newLineCount).isEqualTo(templateLineCount);

        // İlk yönetici kullanıcı - INVITED durumda, yeni ADMIN rolüne atanmış.
        User admin = userRepository.findByUsername(adminUsername).orElseThrow();
        assertThat(admin.getCompanyId()).isEqualTo(newId);
        assertThat(admin.getStatus().name()).isEqualTo("INVITED");
        assertThat(admin.getInviteToken()).isNotBlank();
        List<UserRoleAssignment> assignments = userRoleAssignmentRepository.findByUserId(admin.getId());
        assertThat(assignments).extracting(UserRoleAssignment::getRoleId).contains(newAdminRole.getId());
    }
}
