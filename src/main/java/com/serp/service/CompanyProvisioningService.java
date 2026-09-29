package com.serp.service;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingRule;
import com.serp.domain.accounting.PostingRuleLine;
import com.serp.domain.company.Company;
import com.serp.domain.parameter.FieldDefinition;
import com.serp.domain.parameter.MasterDataItem;
import com.serp.domain.parameter.Numerator;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.settings.DocumentTemplate;
import com.serp.domain.user.Role;
import com.serp.domain.user.User;
import com.serp.domain.user.RolePermission;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CompanyRepository;
import com.serp.repository.FieldDefinitionRepository;
import com.serp.repository.MasterDataItemRepository;
import com.serp.repository.NumeratorRepository;
import com.serp.repository.DocumentTemplateRepository;
import com.serp.repository.PostingRuleRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.RoleRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.domain.workflow.WorkflowTransition;
import com.serp.repository.WorkflowTransitionRepository;
import com.serp.web.dto.CompanyProfileDto;
import com.serp.web.dto.UserDto;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. madde 159 (kullanıcı direktifi) — Çoklu Şirket FAZ 2: "Yeni Şirket Oluşturma". Kullanıcı
 * kararı: (3. madde "A seçeneği") kullanıcı-şirket ilişkisi BASİT kalır - her şirkette AYRI bir
 * kullanıcı hesabı açılır, gerçek çoklu-üyelik/switcher YOK. Ama bu ERP'nin "parametrik" doğası
 * gereği bir şirket açmak SADECE {@code companies} tablosuna satır eklemek DEĞİL - roller,
 * yetki matrisi (2 katman - bkz. [[two-rbac-layers-trap]]), tek düzen hesap planı, master data
 * (para birimi/KDV/vb.), alan tanımları, numaratörler ve muhasebe otomasyon kuralları OLMADAN
 * yeni şirket kullanılamaz hale gelir. Bu servis TÜM bunları bir ŞABLON şirketten (varsayılan:
 * company_id=1) KLONLAR - sıfırdan yeniden türetmek yerine (100+ migration'ın ürettiği veriyi
 * ikinci kez üretmeye çalışmak çok daha kırılgan olurdu).
 *
 * <p><b>KASITLI OLARAK klonlanMAYAN şeyler:</b> {@code integration_configs} (Uyumsoft/e-Dönüşüm
 * kimlik bilgileri - yeni şirket KENDİ hesabını kurmalı), gerçek iş verisi (müşteri/ürün/fatura
 * vb. - şablon şirketin GERÇEK ticari verisi yeni şirkete SIZMAMALI), ve {@code system_parameters}
 * içindeki gizli/kimlik bilgisi niteliğindeki anahtarlar (bkz. {@link #SECRET_PARAM_KEYS}).
 */
@Service
public class CompanyProvisioningService {

    /** bkz. sınıf yorumu — SMTP/SMS kimlik bilgileri şablon şirketten YENİ şirkete ASLA
     * kopyalanmaz (her şirket kendi hesabını kurmalı). */
    private static final Set<String> SECRET_PARAM_KEYS = Set.of("SMTP_PASSWORD", "SMS_API_KEY", "SMS_API_SECRET");

    private final CompanyRepository companyRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final MasterDataItemRepository masterDataItemRepository;
    private final FieldDefinitionRepository fieldDefinitionRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final SystemParameterRepository systemParameterRepository;
    private final NumeratorRepository numeratorRepository;
    private final PostingRuleRepository postingRuleRepository;
    private final DocumentTemplateRepository documentTemplateRepository;
    private final WorkflowTransitionRepository workflowTransitionRepository;
    private final UserService userService;
    private final com.serp.repository.UserRepository userRepository;
    private final FiscalYearService fiscalYearService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public CompanyProvisioningService(
            CompanyRepository companyRepository,
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            MasterDataItemRepository masterDataItemRepository,
            FieldDefinitionRepository fieldDefinitionRepository,
            ChartOfAccountRepository chartOfAccountRepository,
            SystemParameterRepository systemParameterRepository,
            NumeratorRepository numeratorRepository,
            PostingRuleRepository postingRuleRepository,
            DocumentTemplateRepository documentTemplateRepository,
            WorkflowTransitionRepository workflowTransitionRepository,
            UserService userService,
            com.serp.repository.UserRepository userRepository,
            FiscalYearService fiscalYearService,
            org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.companyRepository = companyRepository;
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.masterDataItemRepository = masterDataItemRepository;
        this.fieldDefinitionRepository = fieldDefinitionRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.systemParameterRepository = systemParameterRepository;
        this.numeratorRepository = numeratorRepository;
        this.postingRuleRepository = postingRuleRepository;
        this.documentTemplateRepository = documentTemplateRepository;
        this.workflowTransitionRepository = workflowTransitionRepository;
        this.userService = userService;
        this.userRepository = userRepository;
        this.fiscalYearService = fiscalYearService;
        this.jdbc = jdbc;
    }

    /** {@code inviteToken}: ilk yöneticinin şifre belirleme bağlantısının anahtarı. SMTP yapılandırılmamış olabilir
     * (yeni şirketin kendi SMTP'si henüz yok) - platform yöneticisi bağlantıyı ekrandan kopyalayıp iletir. Eskiden
     * burada sabit {@code null} dönüyordu ve bağlantıya hiçbir ekrandan ulaşılamıyordu (test.md SIS-01). */
    public record ProvisionResult(CompanyProfileDto company, UserDto adminUser, String inviteToken,
            java.time.LocalDateTime inviteTokenExpiresAt) {}

    @Transactional
    public ProvisionResult createCompany(Long templateCompanyId, CompanyProfileDto profile,
            String adminFullName, String adminUsername) {
        if (profile.getName() == null || profile.getName().isBlank()) {
            throw new BusinessRuleViolationException("Şirket unvanı boş olamaz.");
        }
        if (adminUsername == null || adminUsername.isBlank()) {
            throw new BusinessRuleViolationException("İlk yönetici kullanıcı adı boş olamaz.");
        }
        String taxNumber = profile.getTaxNumber();
        if (taxNumber != null && !taxNumber.isBlank()) {
            if (!taxNumber.matches("\\d{10}") && !taxNumber.matches("\\d{11}")) {
                throw new BusinessRuleViolationException("VKN 10 haneli, TCKN 11 haneli olmalıdır.");
            }
            if (companyRepository.findAll().stream().anyMatch(c -> taxNumber.equals(c.getTaxNumber()))) {
                throw new BusinessRuleViolationException("Bu VKN/TCKN ile kayıtlı bir şirket zaten var: " + taxNumber);
            }
        }
        Company template = companyRepository.findById(templateCompanyId)
                .orElseThrow(() -> new IllegalStateException("Şablon şirket bulunamadı: id=" + templateCompanyId));

        Company company = new Company();
        company.setName(profile.getName().trim());
        company.setTaxNumber(profile.getTaxNumber());
        company.setTaxOffice(profile.getTaxOffice());
        company.setAddress(profile.getAddress());
        company.setCity(profile.getCity());
        company.setDistrict(profile.getDistrict());
        company.setPostalCode(profile.getPostalCode());
        company.setCountry(profile.getCountry() == null || profile.getCountry().isBlank() ? "Türkiye" : profile.getCountry());
        company.setPhone(profile.getPhone());
        company.setFax(profile.getFax());
        company.setEmail(profile.getEmail());
        company.setWebsite(profile.getWebsite());
        company.setMersisNo(profile.getMersisNo());
        company.setTradeRegistryNo(profile.getTradeRegistryNo());
        company.setNaceCode(profile.getNaceCode());
        if (profile.getLegalType() != null && !profile.getLegalType().isBlank()) {
            company.setLegalType(profile.getLegalType().trim());
        }
        company.setKepAddress(profile.getKepAddress());
        if (profile.getHasMaliMuhur() != null) {
            company.setHasMaliMuhur(profile.getHasMaliMuhur());
        }
        company.setIban(profile.getIban());
        company.setDefaultCurrency(profile.getDefaultCurrency() == null || profile.getDefaultCurrency().isBlank()
                ? "TRY" : profile.getDefaultCurrency());
        company.setCreatedAt(LocalDateTime.now());
        company = companyRepository.save(company);
        Long newId = company.getId();

        Long adminRoleId = cloneRoles(templateCompanyId, newId);
        cloneMasterDataItems(templateCompanyId, newId);
        cloneFieldDefinitions(templateCompanyId, newId);
        cloneChartOfAccounts(templateCompanyId, newId);
        seedDefaultAccountRoles(newId);
        seedDefaultVatRateAccountMappings(newId);
        cloneSystemParameters(templateCompanyId, newId);
        cloneNumerators(templateCompanyId, newId);
        clonePostingRules(templateCompanyId, newId);
        cloneDocumentTemplates(templateCompanyId, newId);
        cloneWorkflowTransitions(templateCompanyId, newId);
        cloneStatutoryReference(templateCompanyId, newId);
        seedCurrentFiscalYear(newId);

        UserDto adminReq = new UserDto();
        adminReq.setFullName(adminFullName);
        adminReq.setUsername(adminUsername.trim());
        if (adminRoleId != null) {
            adminReq.setRoleIds(List.of(adminRoleId));
        }
        UserDto createdAdmin = userService.invite(newId, adminReq);
        User adminUser = userRepository.findById(createdAdmin.getId()).orElseThrow();

        return new ProvisionResult(toProfileDto(company), createdAdmin, adminUser.getInviteToken(),
                adminUser.getInviteTokenExpiresAt());
    }

    /** @return yeni şirketteki "ADMIN" kod'lu rolün id'si (ilk kullanıcıya atanır), yoksa null. */
    private Long cloneRoles(Long templateCompanyId, Long newCompanyId) {
        Map<Long, Long> oldToNew = new HashMap<>();
        Long adminRoleId = null;
        for (Role r : roleRepository.findByCompanyIdOrderByNameAsc(templateCompanyId)) {
            // bkz. sınıf yorumu - test/QA amaçlı özel roller (is_system=false) yeni şirkete
            // TAŞINMAZ, yalnızca gerçek sistem rolleri (Yönetici/Müdür/.../7 adet).
            if (!Boolean.TRUE.equals(r.getIsSystem())) {
                continue;
            }
            Role copy = new Role();
            copy.setCompanyId(newCompanyId);
            copy.setCode(r.getCode());
            copy.setName(r.getName());
            copy.setDescription(r.getDescription());
            copy.setIsSystem(r.getIsSystem());
            copy.setCreatedAt(LocalDateTime.now());
            copy = roleRepository.save(copy);
            oldToNew.put(r.getId(), copy.getId());
            if ("ADMIN".equals(r.getCode())) {
                adminRoleId = copy.getId();
            }
        }
        for (Map.Entry<Long, Long> e : oldToNew.entrySet()) {
            for (RolePermission rp : rolePermissionRepository.findByRoleId(e.getKey())) {
                RolePermission copy = new RolePermission();
                copy.setRoleId(e.getValue());
                copy.setPermissionId(rp.getPermissionId());
                rolePermissionRepository.save(copy);
            }
        }
        return adminRoleId;
    }

    /** bkz. V228 / docs/muhasebe-hesap-tanimlari-tasarim.md - TAX_OFFICE (Vergi Daireleri) şablon
     * şirketin UYDURMA örnek verisidir (Kadıköy/Beşiktaş/... - Birim/Ürün Tipi/Cari Grubu ile AYNI
     * sorun), yeni şirkete KLONLANMAZ - admin kendi carilerinin gerçek vergi dairesini Kurulum
     * ekranından ekler. Diğer kategoriler (CURRENCY/VAT_RATE/INVOICE_TYPE/PAYMENT_TYPE) klonlanmaya
     * devam eder - bunlar örnek veri DEĞİL: TRY + TCMB döviz takip kataloğu, güncel KDV oranları ve
     * kodu kod tarafından (bkz. is_system) doğrudan tüketilen sistem Fatura/Ödeme Tipleri. */
    private static final java.util.Set<String> MASTER_DATA_CATEGORIES_NOT_CLONED = java.util.Set.of("TAX_OFFICE");

    private void cloneMasterDataItems(Long templateCompanyId, Long newCompanyId) {
        for (MasterDataItem i : masterDataItemRepository.findByCompanyId(templateCompanyId)) {
            if (MASTER_DATA_CATEGORIES_NOT_CLONED.contains(i.getCategory())) {
                continue;
            }
            MasterDataItem copy = new MasterDataItem();
            copy.setCompanyId(newCompanyId);
            copy.setCategory(i.getCategory());
            copy.setCode(i.getCode());
            copy.setName(i.getName());
            copy.setExtraText(i.getExtraText());
            copy.setIsActive(i.getIsActive());
            copy.setIsSystemCurrency(i.getIsSystemCurrency());
            copy.setIsSystem(i.getIsSystem());
            copy.setDisplayOrder(i.getDisplayOrder());
            copy.setCreatedAt(LocalDateTime.now());
            copy.setUpdatedAt(LocalDateTime.now());
            masterDataItemRepository.save(copy);
        }
    }

    /** KDV tevkifat kodları, istisna nedenleri, gelir vergisi stopaj kodları, yasal oran/eşikler ve yıl-bazlı bordro
     * parametreleri (tarihli parameter_value). Bunlar yalnızca migration ile mevcut şirketlere tohumlanmıştı; yeni şirkette
     * boş (bordro için eski düz varsayılan) kalıyordu. */
    private void cloneStatutoryReference(Long templateCompanyId, Long newCompanyId) {
        jdbc.update("INSERT INTO withholding_tax_codes (company_id, code, name, numerator, denominator, tax_type_code, is_active) "
                + "SELECT ?, code, name, numerator, denominator, tax_type_code, is_active FROM withholding_tax_codes WHERE company_id = ?",
                newCompanyId, templateCompanyId);
        jdbc.update("INSERT INTO tax_exemption_reasons (company_id, code, name, applies_to, is_active) "
                + "SELECT ?, code, name, applies_to, is_active FROM tax_exemption_reasons WHERE company_id = ?",
                newCompanyId, templateCompanyId);
        jdbc.update("INSERT INTO income_tax_withholding_codes (company_id, code, name, rate_percent, receipt_type, is_active) "
                + "SELECT ?, code, name, rate_percent, receipt_type, is_active FROM income_tax_withholding_codes WHERE company_id = ?",
                newCompanyId, templateCompanyId);
        String in = String.join(",", java.util.Collections.nCopies(com.serp.domain.parameter.catalog.LegalRates.KEYS.size(), "?"));
        java.util.List<Object> args = new java.util.ArrayList<>(java.util.List.of(newCompanyId, templateCompanyId));
        args.addAll(com.serp.domain.parameter.catalog.LegalRates.KEYS);
        jdbc.update("INSERT INTO parameter_value (company_id, param_key, scope_type, scope_id, param_value, valid_from, valid_to, note) "
                + "SELECT ?, param_key, scope_type, scope_id, param_value, valid_from, valid_to, note FROM parameter_value "
                + "WHERE company_id = ? AND scope_type = 'COMPANY' AND (param_key IN (" + in + ") OR param_key LIKE 'HR\\_%')", args.toArray());
    }

    private void cloneFieldDefinitions(Long templateCompanyId, Long newCompanyId) {
        for (FieldDefinition f : fieldDefinitionRepository.findByCompanyIdAndIsDeletedFalse(templateCompanyId)) {
            FieldDefinition copy = new FieldDefinition();
            copy.setCompanyId(newCompanyId);
            copy.setScreenKey(f.getScreenKey());
            copy.setScreenLabel(f.getScreenLabel());
            copy.setFieldKey(f.getFieldKey());
            copy.setFieldLabel(f.getFieldLabel());
            copy.setDescription(f.getDescription());
            copy.setFieldScope(f.getFieldScope());
            copy.setFieldType(f.getFieldType());
            copy.setDropdownOptions(f.getDropdownOptions());
            copy.setIsActive(f.getIsActive());
            copy.setIsRequired(f.getIsRequired());
            copy.setMinValue(f.getMinValue());
            copy.setMaxValue(f.getMaxValue());
            copy.setExactLength(f.getExactLength());
            copy.setFormatPattern(f.getFormatPattern());
            copy.setShowInReport(f.getShowInReport());
            copy.setDisplayOrder(f.getDisplayOrder());
            copy.setIsDeleted(false);
            copy.setIsLocked(f.getIsLocked());
            copy.setConditionalOnFieldKey(f.getConditionalOnFieldKey());
            copy.setConditionalLengthRequired(f.getConditionalLengthRequired());
            copy.setCreatedAt(LocalDateTime.now());
            copy.setUpdatedAt(LocalDateTime.now());
            fieldDefinitionRepository.save(copy);
        }
    }

    /** Şablon şirketin cari (120/320), kasa (100) ve banka (102) ALT hesapları o şirketin müşteri/tedarikçi/banka verisidir;
     * yeni şirkete sızmaması için yalnızca ilk alt hesap (.01) klonlanır, diğerleri şirket kendi kartlarını açtıkça oluşur. */
    static boolean isTemplateOwnedSubAccount(String code) {
        return code != null && code.matches("^(120|320|100|102)\\.(?!01$)\\d+(\\..*)?$");
    }

    private void cloneChartOfAccounts(Long templateCompanyId, Long newCompanyId) {
        for (ChartOfAccount a : chartOfAccountRepository.findByCompanyId(templateCompanyId)) {
            if (Boolean.TRUE.equals(a.getIsDeleted()) || isTemplateOwnedSubAccount(a.getAccountCode())) {
                continue;
            }
            ChartOfAccount copy = new ChartOfAccount();
            copy.setCompanyId(newCompanyId);
            // bkz. sınıf yorumu - parent_code bir İŞ ANAHTARI (account_code'a referans), sayısal
            // id DEĞİL - şirketler arası klon için id remap GEREKMEZ.
            copy.setAccountCode(a.getAccountCode());
            copy.setAccountName(a.getAccountName());
            copy.setParentCode(a.getParentCode());
            copy.setAccountType(a.getAccountType());
            copy.setAccountLevel(a.getAccountLevel());
            copy.setIsActive(a.getIsActive());
            copy.setNormalBalance(a.getNormalBalance());
            copy.setFinancialStatementClass(a.getFinancialStatementClass());
            copy.setIsSelectable(a.getIsSelectable());
            copy.setIsDeleted(false);
            chartOfAccountRepository.save(copy);
        }
    }

    /** bkz. ISLETME_KURULUM_BULGULARI.md - yeni şirket için hiçbir Mali Yıl açılmıyordu; ilk
     * fatura/fiş girişi tarih doğrulamasında ("bu tarih hiçbir Mali Yıl'a düşmüyor") tıkanıyordu -
     * kullanıcı Şirket Kurulumu bitince önce Muhasebe > Mali Yıllar'a gidip elle bir tane açmak
     * zorundaydı. Kuruluş yılının takvim yılı (1 Ocak - 31 Aralık) OPEN olarak otomatik açılır;
     * kullanıcı hâlâ farklı bir mali yıl (ör. kesirli ilk yıl) tanımlayıp bunu kapatabilir/silebilir. */
    private void seedCurrentFiscalYear(Long newCompanyId) {
        int year = java.time.LocalDate.now().getYear();
        fiscalYearService.create(newCompanyId, java.time.LocalDate.of(year, 1, 1), java.time.LocalDate.of(year, 12, 31));
    }

    /** bkz. ISLETME_KURULUM_BULGULARI.md madde 27 - yeni şirkette 63 hesap rolünün hiçbiri
     * atanmamış geliyordu, ilk belge onayında 409 (bkz. {@code AccountRole} - hiçbir kod içi
     * varsayılan YOK, {@link com.serp.engine.AccountingStrictnessPolicy} üretimde her zaman
     * katı). Bu KURALI GEVŞETMEZ - yalnızca V224 migration'ının mevcut şirketlere yazdığı AYNI
     * {@code legacyDefault} değerleriyle, hesap planında GERÇEKTEN VAR olan kodlar için açık bir
     * satır önceden yazar; kullanıcı hâlâ Muhasebe Hesap Tanımları'ndan değiştirebilir/kaldırabilir. */
    private void seedDefaultAccountRoles(Long newCompanyId) {
        java.util.Set<String> accountCodes = new java.util.HashSet<>();
        for (ChartOfAccount a : chartOfAccountRepository.findByCompanyId(newCompanyId)) {
            if (!Boolean.TRUE.equals(a.getIsDeleted())) {
                accountCodes.add(a.getAccountCode());
            }
        }
        for (com.serp.domain.accounting.AccountRole role : com.serp.domain.accounting.AccountRole.values()) {
            String code = role.getLegacyDefault();
            if (code != null && accountCodes.contains(code)) {
                jdbc.update("INSERT INTO accounting_account_roles (company_id, role_key, account_code) VALUES (?, ?, ?)",
                        newCompanyId, role.name(), code);
            }
        }
    }

    /** bkz. ISLETME_KURULUM_BULGULARI.md madde 19/20/25 - Vergi Hesap Bağlantısı boş geldiği için
     * hiçbir KDV oranı için fatura onaylanamıyordu ({@link com.serp.engine.VatRateAccountRouter}
     * katı modda açık eşleştirme ister). Bu KATILIĞI KALDIRMAZ - yalnızca "taban.oran" formülünün
     * (ör. 600.20) zaten ürettiği ve hesap planında GERÇEKTEN VAR olan kodlar için açık bir
     * eşleştirme satırı önceden yazar (191/391/153/600/610 taban × %0/%1/%10/%20 oran). */
    private void seedDefaultVatRateAccountMappings(Long newCompanyId) {
        java.util.Set<String> accountCodes = new java.util.HashSet<>();
        for (ChartOfAccount a : chartOfAccountRepository.findByCompanyId(newCompanyId)) {
            if (!Boolean.TRUE.equals(a.getIsDeleted())) {
                accountCodes.add(a.getAccountCode());
            }
        }
        String[] bases = {"153", "191", "391", "600", "610"};
        int[] rates = {0, 1, 10, 20};
        for (String base : bases) {
            for (int rate : rates) {
                String code = base + "." + String.format("%02d", rate);
                if (accountCodes.contains(code)) {
                    jdbc.update("INSERT INTO vat_rate_account_mappings (company_id, base_code, rate_percent, target_account_code, is_active) "
                            + "VALUES (?, ?, ?, ?, true)", newCompanyId, base, rate, code);
                }
            }
        }
    }

    private void cloneSystemParameters(Long templateCompanyId, Long newCompanyId) {
        for (SystemParameter p : systemParameterRepository.findByCompanyId(templateCompanyId)) {
            if (SECRET_PARAM_KEYS.contains(p.getParamKey())) {
                continue;
            }
            SystemParameter copy = new SystemParameter();
            copy.setCompanyId(newCompanyId);
            copy.setParamKey(p.getParamKey());
            copy.setParamValue(p.getParamValue());
            copy.setDataType(p.getDataType());
            copy.setModule(p.getModule());
            copy.setDescription(p.getDescription());
            copy.setDisplayTitle(p.getDisplayTitle());
            copy.setEnumOptions(p.getEnumOptions());
            copy.setUnitLabel(p.getUnitLabel());
            copy.setIsActiveLogic(p.getIsActiveLogic());
            copy.setUpdatedAt(LocalDateTime.now());
            systemParameterRepository.save(copy);
        }
    }

    /** bkz. sınıf yorumu - sayaç YAPISI (prefix/padding/vb.) klonlanır ama {@code current_counter}
     * şablon şirketin O ANKİ değeriyle GELMEZ - yeni şirket FAT-2026-000001'den başlamalı, şablon
     * şirketin kaçıncı faturada olduğundan BAĞIMSIZ. */
    private void cloneNumerators(Long templateCompanyId, Long newCompanyId) {
        for (Numerator n : numeratorRepository.findByCompanyIdOrderByObjectTypeAsc(templateCompanyId)) {
            Numerator copy = new Numerator();
            copy.setCompanyId(newCompanyId);
            copy.setObjectType(n.getObjectType());
            copy.setLabel(n.getLabel());
            copy.setPrefix(n.getPrefix());
            copy.setSeparator(n.getSeparator());
            copy.setPadding(n.getPadding());
            copy.setCurrentCounter(0L);
            copy.setYearlyReset(n.getYearlyReset());
            copy.setLastResetYear(null);
            copy.setIsEan13(n.getIsEan13());
            copy.setCreatedAt(LocalDateTime.now());
            copy.setUpdatedAt(LocalDateTime.now());
            numeratorRepository.save(copy);
        }
    }

private void cloneDocumentTemplates(Long templateCompanyId, Long newCompanyId) {
        for (DocumentTemplate t : documentTemplateRepository.findByCompanyIdOrderByDocTypeAsc(templateCompanyId)) {
            DocumentTemplate copy = new DocumentTemplate();
            copy.setCompanyId(newCompanyId);
            copy.setDocType(t.getDocType());
            copy.setLogoDataUrl(t.getLogoDataUrl());
            copy.setPrimaryColor(t.getPrimaryColor());
            copy.setAccentColor(t.getAccentColor());
            copy.setFooterNote(t.getFooterNote());
            copy.setKvkkText(t.getKvkkText());
            copy.setBankInfo(t.getBankInfo());
            copy.setShowSignatureArea(t.getShowSignatureArea());
            copy.setSignatureLabel(t.getSignatureLabel());
            copy.setDocLanguage(t.getDocLanguage());
            copy.setIsActive(t.getIsActive());
            copy.setUpdatedAt(LocalDateTime.now());
            documentTemplateRepository.save(copy);
        }
    }

    /** bkz. "İş Akışı'nı şirket bazlı yap" kullanıcı direktifi (V290) - şablon şirketin geçiş
     * grafiği (workflow_transition) yeni şirkete TAM klonlanır; her şirket kendi grafiğini
     * bağımsız düzenleyebilir (bkz. WorkflowController, /config/workflows). */
    private void cloneWorkflowTransitions(Long templateCompanyId, Long newCompanyId) {
        for (WorkflowTransition t : workflowTransitionRepository.findByCompanyId(templateCompanyId)) {
            WorkflowTransition copy = new WorkflowTransition();
            copy.setCompanyId(newCompanyId);
            copy.setDocumentType(t.getDocumentType());
            copy.setFromState(t.getFromState());
            copy.setToState(t.getToState());
            copy.setGuardExpression(t.getGuardExpression());
            copy.setSideEffects(t.getSideEffects());
            copy.setApprovalRuleId(t.getApprovalRuleId());
            copy.setActive(t.isActive());
            copy.setNote(t.getNote());
            copy.setCreatedAt(LocalDateTime.now());
            workflowTransitionRepository.save(copy);
        }
    }

        private void clonePostingRules(Long templateCompanyId, Long newCompanyId) {
        for (PostingRule r : postingRuleRepository.findByCompanyId(templateCompanyId)) {
            PostingRule copy = new PostingRule();
            copy.setCompanyId(newCompanyId);
            copy.setName(r.getName());
            copy.setEventType(r.getEventType());
            copy.setConditionJson(r.getConditionJson());
            copy.setPriority(r.getPriority());
            copy.setIsActive(r.getIsActive());
            copy.setCreatedAt(LocalDateTime.now());
            for (PostingRuleLine l : r.getLines()) {
                PostingRuleLine lineCopy = new PostingRuleLine();
                lineCopy.setPostingRule(copy);
                lineCopy.setAccountCode(l.getAccountCode());
                lineCopy.setSide(l.getSide());
                lineCopy.setAmountBasis(l.getAmountBasis());
                lineCopy.setLineOrder(l.getLineOrder());
                copy.getLines().add(lineCopy);
            }
            postingRuleRepository.save(copy);
        }
    }

    private static CompanyProfileDto toProfileDto(Company c) {
        CompanyProfileDto dto = new CompanyProfileDto();
        dto.setId(c.getId());
        dto.setName(c.getName());
        dto.setTaxNumber(c.getTaxNumber());
        dto.setTaxOffice(c.getTaxOffice());
        dto.setAddress(c.getAddress());
        dto.setPhone(c.getPhone());
        dto.setFax(c.getFax());
        dto.setEmail(c.getEmail());
        dto.setWebsite(c.getWebsite());
        dto.setMersisNo(c.getMersisNo());
        dto.setTradeRegistryNo(c.getTradeRegistryNo());
        dto.setLogoDataUri(c.getLogoDataUri());
        dto.setIban(c.getIban());
        dto.setCity(c.getCity());
        dto.setDistrict(c.getDistrict());
        dto.setPostalCode(c.getPostalCode());
        dto.setDefaultCurrency(c.getDefaultCurrency());
        dto.setCountry(c.getCountry());
        return dto;
    }
}
