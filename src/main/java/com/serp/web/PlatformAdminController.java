package com.serp.web;

import com.serp.domain.company.Company;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.domain.user.User;
import com.serp.repository.CompanyRepository;
import com.serp.repository.IntegrationConfigRepository;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.service.CompanyProfileService;
import com.serp.service.CompanyProvisioningService;
import com.serp.service.PermissionService;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. madde 159/160 (kullanıcı direktifi) — Çoklu Şirket FAZ 2: "Yeni Şirket Oluşturma" /
 * "Şirketler" listesi + herhangi bir şirketin profilini görüntüleme/düzenleme. Kasıtlı olarak
 * normal `role`/RBAC modülünün TAMAMEN dışında (bkz. `roles.company_id` NOT NULL - mevcut RBAC
 * bir kullanıcının BAŞKA bir şirketin varlığını bile görmesine izin vermez) - yalnızca
 * {@code users.is_platform_admin=true} işaretli kullanıcılar erişebilir (bkz. PermissionService
 * #requirePlatformAdmin). Bu bayrak JWT'de DEĞİL - her çağrıda DB'den taze okunur (V165
 * migration'da yalnızca "admin" kullanıcısı işaretlenmiştir).
 */
@RestController
@RequestMapping("/api/platform")
public class PlatformAdminController {

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final IntegrationConfigRepository integrationConfigRepository;
    private final CompanyProvisioningService companyProvisioningService;
    private final CompanyProfileService companyProfileService;
    private final PermissionService permissionService;
    private final com.serp.service.UserService userService;
    private final com.serp.repository.UserCompanyMembershipRepository membershipRepository;
    private final com.serp.service.AuditLogService auditLogService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.RoleRepository roleRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.UserRoleAssignmentRepository userRoleAssignmentRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.CompanyEntitlementService entitlementService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.CompanyTemplateService companyTemplateService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.ActivityTrackingService activityTrackingService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.CompanyHealthService companyHealthService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.BillingLifecycleService billingLifecycleService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AnnouncementService announcementService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.CompanyExportService companyExportService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.CompanyPurgeService companyPurgeService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.PlatformRoleService platformRoleService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.config.TemplateCompanyProperties templateCompanyProperties;

    public record PlatformRoleRequest(String code, String name, java.util.List<String> permissions, boolean canSupport) {}

    @GetMapping("/platform-roles")
    public java.util.List<com.serp.service.PlatformRoleService.RoleInfo> platformRoles() {
        requirePlatformAdmin();
        return platformRoleService.roles();
    }

    @PostMapping("/platform-roles")
    public com.serp.service.PlatformRoleService.RoleInfo createPlatformRole(@RequestBody PlatformRoleRequest req) {
        requirePlatformAdmin();
        return platformRoleService.createRole(req.code(), req.name(), req.permissions(), req.canSupport());
    }

    @PutMapping("/platform-roles/{code}")
    public com.serp.service.PlatformRoleService.RoleInfo updatePlatformRole(@PathVariable String code, @RequestBody PlatformRoleRequest req) {
        requirePlatformAdmin();
        return platformRoleService.updateRole(code, req.name(), req.permissions(), req.canSupport());
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/platform-roles/{code}")
    public void deletePlatformRole(@PathVariable String code) {
        requirePlatformAdmin();
        platformRoleService.deleteRole(code);
    }
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.PlatformPresenceService presenceService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.EInvoiceCreditService creditService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.UserSessionRepository userSessionRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.SystemParameterRepository systemParameterRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.AuditLogRepository auditLogRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.NumeratorService numeratorService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.SystemParameterService systemParameterService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.ParameterCatalogService parameterCatalogService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.WorkflowAdminService workflowAdminService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.ApprovalRuleRepository approvalRuleRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.DocumentTemplateService documentTemplateService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.integration.IntegrationConfigService integrationConfigService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.integration.IntegrationProviderRegistry integrationProviderRegistry;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.IntegrationExecutionLogRepository integrationExecutionLogRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.integration.IntegrationExecutor integrationExecutor;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.EmailService emailService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.SmsService smsService;

    public PlatformAdminController(
            CompanyRepository companyRepository,
            UserRepository userRepository,
            IntegrationConfigRepository integrationConfigRepository,
            CompanyProvisioningService companyProvisioningService,
            CompanyProfileService companyProfileService,
            PermissionService permissionService,
            com.serp.service.UserService userService,
            com.serp.repository.UserCompanyMembershipRepository membershipRepository,
            com.serp.service.AuditLogService auditLogService) {
        this.membershipRepository = membershipRepository;
        this.auditLogService = auditLogService;
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.integrationConfigRepository = integrationConfigRepository;
        this.companyProvisioningService = companyProvisioningService;
        this.companyProfileService = companyProfileService;
        this.permissionService = permissionService;
        this.userService = userService;
    }

    private void requirePlatformAdmin() {
        // Platform işlemleri yalnızca iki adımlı doğrulamayla açılan PLATFORM kapsamlı oturumla yapılır (şirket oturumuyla değil).
        if (!com.serp.security.AuthenticatedPrincipal.PLATFORM.equals(CurrentUser.get().scope())) {
            throw new com.serp.service.ForbiddenOperationException(
                    "Platform işlemleri için Platform Paneli oturumu gerekir (giriş sonrası 'Platform Paneli' seçin).");
        }
        Long userId = CurrentUser.get().userId();
        User user = userRepository.findById(userId).orElseThrow();
        permissionService.requirePlatformAdmin(user.getIsPlatformAdmin());
    }

    /** bkz. sınıf yorumu — "Şirketler" tablosu: kullanıcının anlık görmek istediği tüm bilgiler
     * (kullanıcı sayısı, e-Dönüşüm sağlık durumu dahil) TEK istekte, N+1 olmadan. */
    @GetMapping("/companies")
    public List<CompanyProfileDto> listCompanies() {
        requirePlatformAdmin();
        // bkz. ISLETME_KURULUM_BULGULARI.md madde 10 - "Platform Ekibi (Sistem)" gerçek bir
        // işletme değildir, şirket listelerinde görünmez.
        return companyRepository.findAll().stream()
                .filter(c -> !Boolean.TRUE.equals(c.getIsPlatformHome()))
                .map(this::toSummaryDto).toList();
    }

    @GetMapping("/companies/{id}")
    public CompanyProfileDto getCompany(@PathVariable Long id) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        return toSummaryDto(c);
    }

    @PutMapping("/companies/{id}")
    public CompanyProfileDto updateCompany(@PathVariable Long id, @RequestBody CompanyProfileDto request) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        companyProfileService.applyRequest(c, request);
        Company saved = companyRepository.save(c);
        return toSummaryDto(saved);
    }

    // ── Platform panosu: özet, aktiflik, kontör ──

    public record CreditSummary(Integer credits, Boolean needToBuy, java.time.LocalDate contractEnd,
            java.time.LocalDateTime capturedAt, String error, long sentLast30Days) {}

    public record PresenceCounts(int active, int passive, int idle) {}

    public record CompanyRow(Long id, String name, String status, String planCode, java.time.LocalDate trialEndsAt,
            Integer maxUsers, int members, PresenceCounts presence, java.time.LocalDateTime lastLoginAt, CreditSummary credit,
            int healthScore, String healthBand) {}

    public record Totals(int companies, int active, int trial, int suspended, int closed, int activeUsers, int passiveUsers,
            int idleUsers, int lowCredit) {}

    public record Overview(Totals totals, List<CompanyRow> rows) {}

    /** Kontör bu değerin altındaysa "düşük" sayılır (panoda uyarı). */
    private static final int LOW_CREDIT_THRESHOLD = 100;

    private CreditSummary creditSummary(Long companyId) {
        long sent = creditService.sentDocumentsLastDays(companyId, 30);
        return creditService.latest(companyId)
                .map(s -> new CreditSummary(s.getCredits(), s.getNeedToBuy(), s.getContractEnd(), s.getCapturedAt(), s.getErrorMessage(), sent))
                .orElse(new CreditSummary(null, null, null, null, null, sent));
    }

    /** Şirketin üyeleri için kullanıcı → aktiflik durumu (yalnızca aktif üyelikler). */
    private java.util.Map<Long, com.serp.service.PlatformPresenceService.State> presenceOf(Long companyId, java.util.Collection<Long> memberIds) {
        var now = java.time.LocalDateTime.now();
        var sessionsByUser = userSessionRepository.findByCompanyIdAndRevokedAtIsNull(companyId).stream()
                .collect(java.util.stream.Collectors.groupingBy(com.serp.domain.user.UserSession::getUserId));
        java.util.Map<Long, com.serp.service.PlatformPresenceService.State> out = new java.util.LinkedHashMap<>();
        for (Long uid : memberIds) {
            out.put(uid, presenceService.stateOf(sessionsByUser.getOrDefault(uid, List.of()), now));
        }
        return out;
    }

    @GetMapping("/overview")
    public Overview overview() {
        requirePlatformAdmin();
        List<CompanyRow> rows = new java.util.ArrayList<>();
        int a = 0, p = 0, i = 0, low = 0;
        for (Company c : companyRepository.findAll()) {
            if (Boolean.TRUE.equals(c.getIsPlatformHome())) {
                continue;
            }
            var members = membershipRepository.findByCompanyId(c.getId()).stream()
                    .filter(m -> Boolean.TRUE.equals(m.getIsActive())).map(com.serp.domain.user.UserCompanyMembership::getUserId).toList();
            var states = presenceOf(c.getId(), members);
            int ca = (int) states.values().stream().filter(s -> s == com.serp.service.PlatformPresenceService.State.ACTIVE).count();
            int cp = (int) states.values().stream().filter(s -> s == com.serp.service.PlatformPresenceService.State.PASSIVE).count();
            int ci = members.size() - ca - cp;
            java.time.LocalDateTime lastLogin = userRepository.findAllById(members).stream()
                    .map(User::getLastLoginAt).filter(java.util.Objects::nonNull).max(java.util.Comparator.naturalOrder()).orElse(null);
            CreditSummary credit = creditSummary(c.getId());
            if (credit.credits() != null && credit.credits() < LOW_CREDIT_THRESHOLD) {
                low++;
            }
            a += ca;
            p += cp;
            i += ci;
            var health = companyHealthService.health(c.getId());
            rows.add(new CompanyRow(c.getId(), c.getName(), c.getStatus(), c.getPlanCode(), c.getTrialEndsAt(), c.getMaxUsers(),
                    members.size(), new PresenceCounts(ca, cp, ci), lastLogin, credit, health.score(), health.band()));
        }
        rows.sort(java.util.Comparator.comparing(CompanyRow::name, String.CASE_INSENSITIVE_ORDER));
        Totals t = new Totals(rows.size(), count(rows, "ACTIVE"), count(rows, "TRIAL"), count(rows, "SUSPENDED"), count(rows, "CLOSED"),
                a, p, i, low);
        return new Overview(t, rows);
    }

    private static int count(List<CompanyRow> rows, String status) {
        return (int) rows.stream().filter(r -> status.equals(r.status())).count();
    }

    public record MemberPresence(Long userId, String username, String fullName, String role, String state,
            java.time.LocalDateTime lastActivityAt) {}

    /** Bir şirketin kullanıcıları ve şu anki aktiflik durumları. */
    @GetMapping("/companies/{id}/presence")
    public List<MemberPresence> presence(@PathVariable Long id) {
        requirePlatformAdmin();
        var memberships = membershipRepository.findByCompanyId(id).stream()
                .filter(m -> Boolean.TRUE.equals(m.getIsActive())).toList();
        var states = presenceOf(id, memberships.stream().map(com.serp.domain.user.UserCompanyMembership::getUserId).toList());
        var sessionsByUser = userSessionRepository.findByCompanyIdAndRevokedAtIsNull(id).stream()
                .collect(java.util.stream.Collectors.groupingBy(com.serp.domain.user.UserSession::getUserId));
        List<MemberPresence> out = new java.util.ArrayList<>();
        for (var m : memberships) {
            User u = userRepository.findById(m.getUserId()).orElse(null);
            if (u == null) {
                continue;
            }
            var last = sessionsByUser.getOrDefault(u.getId(), List.of()).stream()
                    .map(s -> s.getLastActivityAt() != null ? s.getLastActivityAt() : s.getCreatedAt())
                    .filter(java.util.Objects::nonNull).max(java.util.Comparator.naturalOrder()).orElse(null);
            out.add(new MemberPresence(u.getId(), u.getUsername(), u.getFullName(), m.getRole().name(), states.get(u.getId()).name(), last));
        }
        return out;
    }

    public record CreditDetail(CreditSummary current, List<com.serp.domain.integration.CompanyEinvoiceCreditSnapshot> history,
            boolean configured) {}

    /** e-Fatura kontör bilgisi (son anlık görüntü + geçmiş). Entegrasyon yoksa configured=false. */
    @GetMapping("/companies/{id}/credit")
    public CreditDetail credit(@PathVariable Long id) {
        requirePlatformAdmin();
        return new CreditDetail(creditSummary(id), creditService.history(id), !creditService.history(id).isEmpty());
    }

    /** Entegratörden kontörü şimdi çeker (Uyumsoft {@code GetCustomerCreditInfo}). */
    @PostMapping("/companies/{id}/credit/refresh")
    public CreditDetail refreshCredit(@PathVariable Long id) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        boolean configured = creditService.refresh(id).isPresent();
        if (!configured) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Bu şirket için aktif bir Uyumsoft e-Dönüşüm entegrasyonu tanımlı değil; kontör sorgulanamaz.");
        }
        return new CreditDetail(creditSummary(id), creditService.history(id), true);
    }

    // ── "Standarttan farklar" ve platform denetim ekranı ──

    public record ConfigDiffRow(String key, String title, String module, String value, String defaultValue) {}

    public record IntegrationInfo(String category, String provider, boolean active, boolean testMode) {}

    public record ConfigDiff(List<ConfigDiffRow> changedParameters, List<String> closedModules, int customRoleCount,
            List<IntegrationInfo> integrations, int parameterTotal) {}

    /** İki parametre değeri aynı mı: boşluk/büyük-küçük harf ve sayısal biçim farkları yok sayılır. */
    static boolean sameValue(String a, String b) {
        String x = a == null ? "" : a.trim();
        String y = b == null ? "" : b.trim();
        if (x.equalsIgnoreCase(y)) {
            return true;
        }
        try {
            return new java.math.BigDecimal(x).compareTo(new java.math.BigDecimal(y)) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Şirketin, katalog varsayılanından farklı yaptığı ayarlar (gizli değerler hariç), kapalı modüller, özel roller ve entegrasyonlar. */
    @GetMapping("/companies/{id}/config-diff")
    public ConfigDiff configDiff(@PathVariable Long id) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        List<com.serp.domain.parameter.SystemParameter> params = systemParameterRepository.findByCompanyIdOrderByModuleAscParamKeyAsc(id);
        List<ConfigDiffRow> changed = new java.util.ArrayList<>();
        for (var p : params) {
            if (com.serp.service.SystemParameterService.isSecretKey(p.getParamKey())) {
                continue;
            }
            var def = com.serp.domain.parameter.catalog.ParameterCatalog.byKey(p.getParamKey()).orElse(null);
            if (def == null || def.secret() || sameValue(p.getParamValue(), def.defaultValue())) {
                continue;
            }
            changed.add(new ConfigDiffRow(p.getParamKey(), def.displayTitle() == null ? p.getParamKey() : def.displayTitle(),
                    p.getModule(), p.getParamValue(), def.defaultValue()));
        }
        List<String> closed = entitlementService.modules(id).entrySet().stream().filter(e -> !e.getValue()).map(java.util.Map.Entry::getKey).toList();
        int customRoles = (int) roleRepository.findByCompanyIdOrderByNameAsc(id).stream().filter(r -> !Boolean.TRUE.equals(r.getIsSystem())).count();
        List<IntegrationInfo> integrations = integrationConfigRepository.findByCompanyIdOrderByCategoryAscNameAsc(id).stream()
                .map(c -> new IntegrationInfo(String.valueOf(c.getCategory()), c.getProviderCode(), c.isActive(), c.isTestMode()))
                .toList();
        return new ConfigDiff(changed, closed, customRoles, integrations, params.size());
    }

    public record PlatformAuditRow(Long id, java.time.LocalDateTime createdAt, String eventType, String severity, String message,
            Long companyId, String companyName, String actor) {}

    /** Platform işlemlerinin (giriş, durum/paket/modül değişikliği, üye ekleme) şirketler arası denetim izi. */
    @GetMapping("/audit")
    public List<PlatformAuditRow> platformAudit() {
        requirePlatformAdmin();
        var names = new java.util.HashMap<Long, String>();
        companyRepository.findAll().forEach(c -> names.put(c.getId(), c.getName()));
        var users = new java.util.HashMap<Long, String>();
        return auditLogRepository.findTop300ByModuleOrderByCreatedAtDesc("PLATFORM").stream()
                .map(a -> new PlatformAuditRow(a.getId(), a.getCreatedAt(), a.getEventType(), String.valueOf(a.getSeverity()), a.getMessage(),
                        a.getCompanyId(), names.get(a.getCompanyId()),
                        a.getCreatedBy() == null ? null : users.computeIfAbsent(a.getCreatedBy(),
                                uid -> userRepository.findById(uid).map(User::getUsername).orElse("#" + uid))))
                .toList();
    }

    public record LifecycleRequest(String status, java.time.LocalDate trialEndsAt, String planCode, Integer maxUsers,
            String suspendedReason) {}

    /** Şirket durumu/paket: TRIAL | ACTIVE | SUSPENDED | CLOSED. Askıdaki/kapalı şirkete giriş yapılamaz; açık oturumları anında düşer. */
    @PutMapping("/companies/{id}/lifecycle")
    public CompanyProfileDto updateLifecycle(@PathVariable Long id, @RequestBody LifecycleRequest req) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        String status = req.status() == null ? c.getStatus() : req.status().trim().toUpperCase();
        if (!List.of("TRIAL", "ACTIVE", "SUSPENDED", "CLOSED").contains(status)) {
            throw new com.serp.service.BusinessRuleViolationException("Geçersiz şirket durumu: " + req.status());
        }
        if (req.maxUsers() != null && req.maxUsers() < 1) {
            throw new com.serp.service.BusinessRuleViolationException("Lisanslı kullanıcı sayısı en az 1 olmalıdır.");
        }
        // Denetim bulgusu: bitiş tarihi boş bırakılırsa Company.usable() deneme süresini SINIRSIZ sayıyordu -
        // kasıtlı ya da yanlışlıkla bitmeyen ücretsiz kullanım açılabiliyordu.
        if ("TRIAL".equals(status)) {
            if (req.trialEndsAt() == null) {
                throw new com.serp.service.BusinessRuleViolationException("Deneme durumunda bitiş tarihi zorunludur.");
            }
            if (req.trialEndsAt().isBefore(java.time.LocalDate.now())) {
                throw new com.serp.service.BusinessRuleViolationException("Deneme bitiş tarihi geçmişte olamaz.");
            }
        }
        String before = c.getStatus() + "/" + c.getPlanCode() + "/" + c.getMaxUsers();
        c.setStatus(status);
        c.setTrialEndsAt("TRIAL".equals(status) ? req.trialEndsAt() : null);
        c.setPlanCode(req.planCode() == null || req.planCode().isBlank() ? null : req.planCode().trim());
        c.setMaxUsers(req.maxUsers());
        c.setSuspendedReason("SUSPENDED".equals(status) || "CLOSED".equals(status) ? req.suspendedReason() : null);
        Company saved = companyRepository.save(c);
        billingLifecycleService.syncFromLifecycleStatus(saved.getId(), status);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, saved.getId(), "PLATFORM_COMPANY_LIFECYCLE",
                "Platform yöneticisi şirket durumunu/paketini değiştirdi: " + before + " → " + status + "/" + saved.getPlanCode() + "/"
                        + saved.getMaxUsers(),
                "Company", saved.getId(), CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
        return toSummaryDto(saved);
    }

    /** Şirket paketi: modül → açık mı. */
    @org.springframework.web.bind.annotation.GetMapping("/companies/{id}/modules")
    public java.util.Map<String, Boolean> getModules(@PathVariable Long id) {
        requirePlatformAdmin();
        return entitlementService.modules(id);
    }

    @PutMapping("/companies/{id}/modules")
    public java.util.Map<String, Boolean> setModules(@PathVariable Long id, @RequestBody java.util.Map<String, Boolean> modules,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean force) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        entitlementService.setModules(id, modules, CurrentUser.get().userId(), force);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_COMPANY_MODULES",
                "Platform yöneticisi şirket modül paketini değiştirdi: " + modules, "Company", id, CurrentUser.get().userId(),
                null, null, "UPDATE", "PLATFORM", null, null, null);
        return entitlementService.modules(id);
    }

    @GetMapping("/templates")
    public java.util.List<com.serp.service.CompanyTemplateService.TemplateInfo> templates() {
        requirePlatformAdmin();
        return companyTemplateService.templates();
    }

    /** Şirketin uygulanan şablondan saptığı parametreler. */
    @GetMapping("/companies/{id}/template-drift")
    public java.util.List<com.serp.service.CompanyTemplateService.DriftEntry> templateDrift(@PathVariable Long id) {
        requirePlatformAdmin();
        return companyTemplateService.drift(id);
    }

    /** Şirket faaliyeti: giriş, ekran süresi, değişiklikler. Kişi adları varsayılan maskeli; açmak gerekçe ister ve denetim izine yazılır. */
    @GetMapping("/companies/{id}/activity")
    public com.serp.service.ActivityTrackingService.Summary activity(@PathVariable Long id,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "30") int days,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String revealReason) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        boolean reveal = revealReason != null && !revealReason.isBlank();
        if (reveal) {
            if (revealReason.trim().length() < 10) {
                throw new com.serp.service.BusinessRuleViolationException("Kişi adlarını açmak için en az 10 karakterlik gerekçe gerekir.");
            }
            auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_ACTIVITY_REVEAL",
                    "Platform yöneticisi şirket faaliyetinde kişi adlarını açtı. Gerekçe: " + revealReason.trim(), "Company", id,
                    CurrentUser.get().userId(), null, null, "READ", "PLATFORM", null, null, null);
        }
        return activityTrackingService.summary(id, days, reveal);
    }

    @GetMapping("/companies/{id}/health")
    public java.util.Map<String, Object> health(@PathVariable Long id) {
        requirePlatformAdmin();
        return java.util.Map.of("health", companyHealthService.health(id), "billing", billingLifecycleService.info(id),
                "segment", java.util.Optional.ofNullable(companyHealthService.segment(id)).orElse(""));
    }

    public record BillingRequest(String status, Integer graceDays) {}

    @PutMapping("/companies/{id}/billing")
    public com.serp.service.BillingLifecycleService.BillingInfo changeBilling(@PathVariable Long id, @RequestBody BillingRequest req) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        var info = billingLifecycleService.change(id, req.status(), req.graceDays());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_COMPANY_BILLING",
                "Platform yöneticisi abonelik durumunu değiştirdi: " + req.status(), "Company", id, CurrentUser.get().userId(),
                null, null, "UPDATE", "PLATFORM", null, null, null);
        return info;
    }

    public record SegmentRequest(String segment) {}

    @PutMapping("/companies/{id}/segment")
    public void setSegment(@PathVariable Long id, @RequestBody SegmentRequest req) {
        requirePlatformAdmin();
        companyHealthService.setSegment(id, req.segment());
    }

    @GetMapping("/companies/{id}/notes")
    public java.util.List<com.serp.service.CompanyHealthService.Note> notes(@PathVariable Long id) {
        requirePlatformAdmin();
        return companyHealthService.notes(id);
    }

    public record NoteRequest(String note) {}

    @PostMapping("/companies/{id}/notes")
    public java.util.List<com.serp.service.CompanyHealthService.Note> addNote(@PathVariable Long id, @RequestBody NoteRequest req) {
        requirePlatformAdmin();
        companyHealthService.addNote(id, req.note(), CurrentUser.get().userId());
        return companyHealthService.notes(id);
    }

    @GetMapping("/announcements")
    public java.util.List<com.serp.service.AnnouncementService.Announcement> announcements() {
        requirePlatformAdmin();
        return announcementService.all();
    }

    public record AnnouncementRequest(String title, String body, String kind, String targetType, String targetValue,
            java.time.LocalDateTime startsAt, java.time.LocalDateTime endsAt) {}

    @PostMapping("/announcements")
    public java.util.List<com.serp.service.AnnouncementService.Announcement> createAnnouncement(@RequestBody AnnouncementRequest r) {
        requirePlatformAdmin();
        announcementService.create(r.title(), r.body(), r.kind(), r.targetType(), r.targetValue(), r.startsAt(), r.endsAt(),
                CurrentUser.get().userId());
        return announcementService.all();
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/announcements/{id}")
    public java.util.List<com.serp.service.AnnouncementService.Announcement> deleteAnnouncement(@PathVariable Long id) {
        requirePlatformAdmin();
        announcementService.delete(id);
        return announcementService.all();
    }

    public record QuotaRequest(Integer rateLimitPerMinute) {}

    @GetMapping("/companies/{id}/quota")
    public java.util.Map<String, Object> quota(@PathVariable Long id) {
        requirePlatformAdmin();
        Integer limit = jdbcTemplate.query("SELECT rate_limit_per_minute FROM companies WHERE id = ?", rs -> rs.next() ? (Integer) rs.getObject(1) : null, id);
        return java.util.Collections.singletonMap("rateLimitPerMinute", limit);
    }

    @PutMapping("/companies/{id}/quota")
    public java.util.Map<String, Object> setQuota(@PathVariable Long id, @RequestBody QuotaRequest req) {
        requirePlatformAdmin();
        if (req.rateLimitPerMinute() != null && req.rateLimitPerMinute() < 10) {
            throw new com.serp.service.BusinessRuleViolationException("Dakikalık istek sınırı en az 10 olmalıdır (boş = sınırsız).");
        }
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        jdbcTemplate.update("UPDATE companies SET rate_limit_per_minute = ? WHERE id = ?", req.rateLimitPerMinute(), id);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_COMPANY_QUOTA",
                "Platform yöneticisi istek kotasını değiştirdi: " + req.rateLimitPerMinute(), "Company", id, CurrentUser.get().userId(),
                null, null, "UPDATE", "PLATFORM", null, null, null);
        return quota(id);
    }

    /** Şirket verisi dışa aktarma (ZIP/CSV): gerekçe zorunlu, denetim izine yazılır, "dışa aktarıldı" işaretlenir. Sırlar/parolalar dahil değildir. */
    @GetMapping("/companies/{id}/export")
    public org.springframework.http.ResponseEntity<org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody> exportCompany(
            @PathVariable Long id, @org.springframework.web.bind.annotation.RequestParam String reason) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        if (reason == null || reason.trim().length() < 10) {
            throw new com.serp.service.BusinessRuleViolationException("Dışa aktarma gerekçesi en az 10 karakter olmalıdır.");
        }
        auditLogService.record(com.serp.domain.audit.AuditSeverity.CRITICAL, id, "PLATFORM_COMPANY_EXPORT",
                "Platform yöneticisi şirket verisini dışa aktardı. Gerekçe: " + reason.trim(), "Company", id, CurrentUser.get().userId(),
                null, null, "READ", "PLATFORM", null, null, null);
        companyPurgeService.markExported(id);
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"sirket-" + id + "-export.zip\"")
                .contentType(org.springframework.http.MediaType.parseMediaType("application/zip"))
                .body(out -> companyExportService.export(c.getId(), out));
    }

    public record OffboardingRequest(Integer retentionDays) {}

    @PostMapping("/companies/{id}/offboarding")
    public void startOffboarding(@PathVariable Long id, @RequestBody OffboardingRequest req) {
        requirePlatformAdmin();
        companyPurgeService.startOffboarding(id, req.retentionDays() == null ? 30 : req.retentionDays());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.CRITICAL, id, "PLATFORM_COMPANY_OFFBOARDING",
                "Platform yöneticisi ayrılış sürecini başlattı (bekleme " + req.retentionDays() + " gün).", "Company", id,
                CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
    }

    public record PurgeRequest(String confirmName, String reason) {}

    /** Kalıcı silme (geri alınamaz): kapalı + dışa aktarılmış + bekleme süresi dolmuş + unvan doğrulaması. Sertifika döner. */
    @PostMapping("/companies/{id}/purge")
    public com.serp.service.CompanyPurgeService.Certificate purge(@PathVariable Long id, @RequestBody PurgeRequest req) {
        requirePlatformAdmin();
        return companyPurgeService.purge(id, req.confirmName(), req.reason(), CurrentUser.get().userId());
    }

    @GetMapping("/deletion-certificates")
    public java.util.List<com.serp.service.CompanyPurgeService.Certificate> deletionCertificates() {
        requirePlatformAdmin();
        return companyPurgeService.certificates();
    }

    /** Dönemsel erişim gözden geçirme: platform yöneticileri, 2FA durumu, son giriş ve son 90 gündeki destek oturumu sayısı. */
    @GetMapping("/access-review")
    public java.util.List<java.util.Map<String, Object>> accessReview() {
        requirePlatformAdmin();
        return jdbcTemplate.queryForList("SELECT u.username, u.full_name AS \"fullName\", u.totp_enabled AS \"totpEnabled\", "
                + "(SELECT MAX(s.created_at) FROM user_sessions s WHERE s.user_id = u.id) AS \"lastLoginAt\", "
                + "(SELECT COUNT(*) FROM audit_logs a WHERE a.created_by = u.id AND a.event_type = 'SUPPORT_SESSION_STARTED' "
                + "AND a.created_at >= now() - interval '90 days') AS \"supportSessions90d\" "
                + "FROM users u WHERE u.is_platform_admin = TRUE ORDER BY u.username");
    }

    public record ParameterCatalogRow(String key, String displayTitle, String module, String dataType, String enumOptions, String defaultValue) {}

    /**
     * Paket Oluşturucu'nun parametre seçici için: gerçek Kontrol Paneli kataloğu (bkz. denetim bulgusu - platform
     * yöneticisi parametre anahtarını EZBERDEN yazmak zorundaydı, yazım hatası sessizce hiçbir şey yapmıyordu).
     * Sırlar (secret=true, ör. SMTP_PASSWORD) hiçbir zaman bir pakete gömülemez - dışarıda bırakılır.
     */
    @GetMapping("/parameter-catalog")
    public java.util.List<ParameterCatalogRow> parameterCatalog() {
        requirePlatformAdmin();
        return com.serp.domain.parameter.catalog.ParameterCatalog.ALL.stream()
                .filter(p -> !p.secret())
                .map(p -> new ParameterCatalogRow(p.key(), p.displayTitle(), p.module().name(), p.dataType().name(), p.enumOptions(), p.defaultValue()))
                .sorted(java.util.Comparator.comparing(ParameterCatalogRow::module).thenComparing(ParameterCatalogRow::displayTitle))
                .toList();
    }

    // ── Numaratör (platform panelinden yönetim - bkz. kullanıcı direktifi: "Sistem" modülü
    // şirket tarafından tamamen kaldırılır, tüm bu ayarlar Şirketler > Yönet'ten yapılır) ──

    @GetMapping("/companies/{id}/numerators")
    public java.util.List<com.serp.web.dto.NumeratorDto> companyNumerators(@PathVariable Long id) {
        requirePlatformAdmin();
        return numeratorService.list(id);
    }

    @PostMapping("/companies/{id}/numerators")
    public com.serp.web.dto.NumeratorDto createCompanyNumerator(@PathVariable Long id, @RequestBody com.serp.web.dto.NumeratorDto req) {
        requirePlatformAdmin();
        var saved = numeratorService.create(id, req);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_NUMERATOR_CREATED",
                "Platform yöneticisi numaratör tanımladı: " + saved.getObjectType(), "Numerator", saved.getId(),
                CurrentUser.get().userId(), null, null, "CREATE", "PLATFORM", null, null, null);
        return saved;
    }

    @PutMapping("/companies/{id}/numerators/{numeratorId}")
    public com.serp.web.dto.NumeratorDto updateCompanyNumerator(@PathVariable Long id, @PathVariable Long numeratorId,
            @RequestBody com.serp.web.dto.NumeratorDto req) {
        requirePlatformAdmin();
        var saved = numeratorService.update(id, numeratorId, req);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_NUMERATOR_UPDATED",
                "Platform yöneticisi numaratörü güncelledi: " + saved.getObjectType(), "Numerator", saved.getId(),
                CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
        return saved;
    }

    // ── Kontrol Paneli / Sistem Parametreleri (platform panelinden yönetim) - bkz. kullanıcı
    // direktifi: sırlar burada TAM GÖRÜNÜR (revealSecrets=true) - şirket tarafında HER ZAMAN maskeli. ──

    @GetMapping("/companies/{id}/parameters")
    public java.util.List<com.serp.web.dto.SystemParameterDto> companyParameters(@PathVariable Long id) {
        requirePlatformAdmin();
        return systemParameterService.listAll(id, true);
    }

    /** bkz. Kontrol Paneli sekmesi - katalog + bu şirketin güncel değeri BİRLEŞİK (ParameterCard'ın
     * ihtiyaç duyduğu şekil), sırlar düz metin (revealSecrets=true). */
    @GetMapping("/companies/{id}/parameter-catalog")
    public java.util.List<com.serp.web.dto.ParameterCatalogEntryDto> companyParameterCatalog(
            @PathVariable Long id, @org.springframework.web.bind.annotation.RequestParam(required = false) String module) {
        requirePlatformAdmin();
        return parameterCatalogService.list(id, module, true);
    }

    @PostMapping("/companies/{id}/parameters")
    public com.serp.web.dto.SystemParameterDto createCompanyParameter(@PathVariable Long id,
            @RequestBody com.serp.web.dto.CreateSystemParameterRequest req) {
        requirePlatformAdmin();
        var saved = systemParameterService.create(id, req, CurrentUser.get().userId(), true);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_PARAMETER_CREATED",
                "Platform yöneticisi parametre tanımladı: " + saved.getParamKey(), "SystemParameter", saved.getId(),
                CurrentUser.get().userId(), null, null, "CREATE", "PLATFORM", null, null, null);
        return saved;
    }

    @PutMapping("/companies/{id}/parameters/{paramKey}")
    public com.serp.web.dto.SystemParameterDto updateCompanyParameter(@PathVariable Long id, @PathVariable String paramKey,
            @RequestBody java.util.Map<String, String> body) {
        requirePlatformAdmin();
        var saved = systemParameterService.update(id, paramKey, body.getOrDefault("value", ""), CurrentUser.get().userId(), true);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_PARAMETER_UPDATED",
                "Platform yöneticisi parametreyi güncelledi: " + saved.getParamKey(), "SystemParameter", saved.getId(),
                CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
        return saved;
    }

    // ── İş Akışı (platform panelinden yönetim - bkz. kullanıcı direktifi) ──

    @GetMapping("/companies/{id}/workflows")
    public java.util.List<com.serp.service.WorkflowAdminService.WorkflowDto> companyWorkflows(@PathVariable Long id) {
        requirePlatformAdmin();
        return workflowAdminService.list(id);
    }

    @PostMapping("/companies/{id}/workflows/{documentType}/transitions")
    public com.serp.service.WorkflowAdminService.TransitionDto createCompanyWorkflowTransition(@PathVariable Long id,
            @PathVariable String documentType, @RequestBody com.serp.service.WorkflowAdminService.TransitionDto req) {
        requirePlatformAdmin();
        var saved = workflowAdminService.create(id, documentType, req, CurrentUser.get().userId());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_WORKFLOW_TRANSITION_CREATED",
                "Platform yöneticisi geçiş ekledi: " + documentType + " " + saved.fromState() + "->" + saved.toState(),
                "WorkflowTransition", saved.id(), CurrentUser.get().userId(), null, null, "CREATE", "PLATFORM", null, null, null);
        return saved;
    }

    @PutMapping("/companies/{id}/workflows/{documentType}/transitions/{transitionId}")
    public com.serp.service.WorkflowAdminService.TransitionDto updateCompanyWorkflowTransition(@PathVariable Long id,
            @PathVariable String documentType, @PathVariable Long transitionId,
            @RequestBody com.serp.service.WorkflowAdminService.TransitionDto req) {
        requirePlatformAdmin();
        var saved = workflowAdminService.update(id, documentType, transitionId, req, CurrentUser.get().userId());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_WORKFLOW_TRANSITION_UPDATED",
                "Platform yöneticisi geçişi güncelledi: " + documentType + " " + saved.fromState() + "->" + saved.toState(),
                "WorkflowTransition", saved.id(), CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
        return saved;
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/companies/{id}/workflows/{documentType}/transitions/{transitionId}")
    public void deactivateCompanyWorkflowTransition(@PathVariable Long id, @PathVariable String documentType, @PathVariable Long transitionId) {
        requirePlatformAdmin();
        workflowAdminService.deactivate(id, documentType, transitionId, CurrentUser.get().userId());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_WORKFLOW_TRANSITION_DEACTIVATED",
                "Platform yöneticisi geçişi pasifleştirdi: " + documentType + " id=" + transitionId, "WorkflowTransition", transitionId,
                CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
    }

    /** İş Akışı formundaki "Onay Kuralı" seçici için (bkz. WorkflowSettingsPage). */
    @GetMapping("/companies/{id}/approval-rules")
    public java.util.List<com.serp.domain.approval.ApprovalRule> companyApprovalRules(@PathVariable Long id) {
        requirePlatformAdmin();
        return approvalRuleRepository.findByCompanyIdOrderByDocTypeAscStepOrderAsc(id);
    }

    // ── Belge Şablonları (platform panelinden yönetim - bkz. kullanıcı direktifi) ──

    @GetMapping("/companies/{id}/document-templates")
    public java.util.List<com.serp.domain.settings.DocumentTemplate> companyDocumentTemplates(@PathVariable Long id) {
        requirePlatformAdmin();
        return documentTemplateService.list(id);
    }

    @GetMapping("/companies/{id}/document-templates/{docType}")
    public com.serp.domain.settings.DocumentTemplate companyDocumentTemplate(@PathVariable Long id, @PathVariable String docType) {
        requirePlatformAdmin();
        return documentTemplateService.get(id, docType);
    }

    @PutMapping("/companies/{id}/document-templates/{docType}")
    public com.serp.domain.settings.DocumentTemplate saveCompanyDocumentTemplate(@PathVariable Long id, @PathVariable String docType,
            @RequestBody com.serp.domain.settings.DocumentTemplate body) {
        requirePlatformAdmin();
        var saved = documentTemplateService.save(id, docType, body, CurrentUser.get().userId());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_DOCUMENT_TEMPLATE_UPDATED",
                "Platform yöneticisi belge şablonunu güncelledi: " + docType, "DocumentTemplate", saved.getId(),
                CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
        return saved;
    }

    // ── Entegrasyonlar (platform panelinden yönetim - bkz. kullanıcı direktifi; sırlar burada
    // TAM GÖRÜNÜR, revealSecrets=true - şirket tarafında HER ZAMAN maskeli) ──

    @GetMapping("/integration-providers")
    public java.util.List<IntegrationController.ProviderDto> integrationProviders() {
        requirePlatformAdmin();
        return integrationProviderRegistry.allDefinitions().stream()
                .map(d -> new IntegrationController.ProviderDto(d.providerCode(), d.category().name(), d.displayName(),
                        d.description(), d.supportsHealthCheck(), d.wired(),
                        d.fields().stream().map(f -> new IntegrationController.ProviderFieldDto(
                                f.key(), f.label(), f.type(), f.required(), f.secret(), f.defaultValue(), f.placeholder())).toList()))
                .toList();
    }

    @GetMapping("/companies/{id}/integrations")
    public java.util.List<com.serp.web.dto.IntegrationConfigDto> companyIntegrations(@PathVariable Long id) {
        requirePlatformAdmin();
        return integrationConfigService.list(id, true);
    }

    @GetMapping("/companies/{id}/integrations/{configId}")
    public com.serp.web.dto.IntegrationConfigDto companyIntegration(@PathVariable Long id, @PathVariable Long configId) {
        requirePlatformAdmin();
        return integrationConfigService.get(id, configId, true);
    }

    @PostMapping("/companies/{id}/integrations")
    public com.serp.web.dto.IntegrationConfigDto createCompanyIntegration(@PathVariable Long id,
            @RequestBody com.serp.web.dto.IntegrationConfigDto req) {
        requirePlatformAdmin();
        var saved = integrationConfigService.create(id, CurrentUser.get().userId(), req);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_INTEGRATION_CREATED",
                "Platform yöneticisi entegrasyon tanımladı: " + saved.getProviderCode(), "IntegrationConfig", saved.getId(),
                CurrentUser.get().userId(), null, null, "CREATE", "PLATFORM", null, null, null);
        return saved;
    }

    @PutMapping("/companies/{id}/integrations/{configId}")
    public com.serp.web.dto.IntegrationConfigDto updateCompanyIntegration(@PathVariable Long id, @PathVariable Long configId,
            @RequestBody com.serp.web.dto.IntegrationConfigDto req) {
        requirePlatformAdmin();
        var saved = integrationConfigService.update(id, CurrentUser.get().userId(), configId, req);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id, "PLATFORM_INTEGRATION_UPDATED",
                "Platform yöneticisi entegrasyonu güncelledi: " + saved.getProviderCode(), "IntegrationConfig", saved.getId(),
                CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
        return saved;
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/companies/{id}/integrations/{configId}")
    public void deleteCompanyIntegration(@PathVariable Long id, @PathVariable Long configId) {
        requirePlatformAdmin();
        integrationConfigService.delete(id, configId);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_INTEGRATION_DELETED",
                "Platform yöneticisi entegrasyonu sildi: id=" + configId, "IntegrationConfig", configId,
                CurrentUser.get().userId(), null, null, "DELETE", "PLATFORM", null, null, null);
    }

    @PostMapping("/companies/{id}/integrations/{configId}/health-check")
    public java.util.Map<String, Object> companyIntegrationHealthCheck(@PathVariable Long id, @PathVariable Long configId) {
        requirePlatformAdmin();
        var ctx = integrationConfigService.resolveById(id, configId)
                .orElseThrow(() -> new IllegalArgumentException("Entegrasyon yapılandırması bulunamadı: " + configId));
        var handler = integrationProviderRegistry.handler(ctx.providerCode()).orElse(null);
        com.serp.service.integration.IntegrationResult result;
        if (handler == null || !handler.definition().supportsHealthCheck()) {
            result = new com.serp.service.integration.IntegrationResult("UNKNOWN", null, null,
                    "Bu sağlayıcı için bağlantı testi tanımlı değil.");
        } else {
            result = integrationExecutor.run(ctx, "HEALTH_CHECK", null, () -> handler.healthCheck(ctx));
        }
        integrationConfigService.recordHealth(id, configId, result.status());
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("status", result.status());
        out.put("httpStatusCode", result.httpStatusCode());
        out.put("message", result.errorMessage());
        out.put("checkedAt", java.time.LocalDateTime.now());
        return out;
    }

    @GetMapping("/companies/{id}/integrations/{configId}/logs")
    public java.util.Map<String, Object> companyIntegrationLogs(@PathVariable Long id, @PathVariable Long configId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "50") int limit) {
        requirePlatformAdmin();
        integrationConfigService.get(id, configId); // varlık kontrolü
        int capped = Math.min(Math.max(limit, 1), 200);
        var rows = integrationExecutionLogRepository
                .findByIntegrationConfigIdOrderByCreatedAtDesc(configId, org.springframework.data.domain.PageRequest.of(0, capped))
                .stream().map(l -> new IntegrationController.LogRowDto(l.getId(), l.getActionName(), l.getStatus(),
                        l.getHttpStatusCode(), l.getExecutionTimeMs(), l.getRequestPayload(), l.getResponsePayload(),
                        l.getErrorMessage(), l.getCreatedAt())).toList();
        var agg = integrationExecutionLogRepository.aggregateByStatus(configId, java.time.LocalDateTime.now().minusDays(30));
        long total = agg.stream().mapToLong(com.serp.repository.IntegrationExecutionLogRepository.StatusAgg::getCnt).sum();
        long success = agg.stream().filter(a -> "SUCCESS".equals(a.getStatus()) || "HEALTHY".equals(a.getStatus()))
                .mapToLong(com.serp.repository.IntegrationExecutionLogRepository.StatusAgg::getCnt).sum();
        double avgMs = agg.stream().filter(a -> a.getAvgMs() != null)
                .mapToDouble(a -> a.getAvgMs() * a.getCnt()).sum() / Math.max(total, 1);
        java.util.Map<String, Long> byStatus = new java.util.LinkedHashMap<>();
        agg.forEach(a -> byStatus.put(a.getStatus(), a.getCnt()));
        java.util.Map<String, Object> kpi = new java.util.LinkedHashMap<>();
        kpi.put("total30d", total);
        kpi.put("successRate", total == 0 ? null : Math.round(success * 1000.0 / total) / 10.0);
        kpi.put("avgResponseMs", total == 0 ? null : Math.round(avgMs));
        kpi.put("byStatus", byStatus);
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("kpi", kpi);
        out.put("rows", rows);
        return out;
    }

    // ── E-Mail (SMTP) / SMS (platform panelinden yönetim) - ayarların KENDİSİ (host/port/api key
    // vb.) zaten Kontrol Paneli sekmesinde (SYSTEM modülü, SMTP_*/SMS_*) yönetilir; burada yalnızca
    // "bağlantıyı test et" / "test gönder" eylemleri var - bkz. EmailOrchestratorController/EmailSmsSettingsController. ──

    @PostMapping("/companies/{id}/email/test-connection")
    public java.util.Map<String, Object> companyEmailTestConnection(@PathVariable Long id) {
        requirePlatformAdmin();
        var result = emailService.testConnection(id);
        if (!result.success()) {
            throw new com.serp.service.BusinessRuleViolationException(result.errorMessage());
        }
        return java.util.Map.of("success", true, "detail", result.errorMessage() == null ? "OK" : result.errorMessage());
    }

    @PostMapping("/companies/{id}/email/test-send")
    public java.util.Map<String, Object> companyEmailTestSend(@PathVariable Long id, @RequestBody java.util.Map<String, String> body) {
        requirePlatformAdmin();
        String toEmail = body.get("toEmail");
        if (toEmail == null || toEmail.isBlank()) {
            throw new IllegalArgumentException("Test e-postasının gönderileceği adres zorunludur");
        }
        var result = emailService.send(id, toEmail, "VertiCore SERP - Test E-postası",
                "<p>Bu, SMTP ayarlarınızın doğru çalıştığını doğrulamak için platform panelinden gönderilen bir test e-postasıdır.</p>");
        if (!result.success()) {
            throw new com.serp.service.BusinessRuleViolationException(result.errorMessage());
        }
        return java.util.Map.of("success", true);
    }

    @PostMapping("/companies/{id}/sms/test-send")
    public java.util.Map<String, Object> companySmsTestSend(@PathVariable Long id, @RequestBody java.util.Map<String, String> body) {
        requirePlatformAdmin();
        String toPhone = body.get("toPhone");
        if (toPhone == null || toPhone.isBlank()) {
            throw new IllegalArgumentException("Test SMS'inin gönderileceği telefon numarası zorunludur");
        }
        var result = smsService.send(id, toPhone, "VertiCore SERP: Platform panelinden gönderilen test SMS'i.");
        if (!result.success()) {
            throw new com.serp.service.BusinessRuleViolationException(result.errorMessage());
        }
        return java.util.Map.of("success", true);
    }

    @GetMapping("/plans")
    public java.util.List<com.serp.service.CompanyEntitlementService.PlanInfo> plans() {
        requirePlatformAdmin();
        return entitlementService.plans();
    }

    public record WorkflowCatalogEdge(Long id, String fromState, String toState) {}

    public record WorkflowCatalogEntry(String documentType, String label, java.util.List<WorkflowCatalogEdge> transitions) {}

    /** Paket Oluşturucu'nun İş Akışı seçici için: Şablon Şirket'in (companyId=1) güncel geçiş grafiği -
     * paket bu kenarlardan hangilerini aç/kapa yapacağını seçer (bkz. "Paket + İş Akışı" kullanıcı direktifi). */
    @GetMapping("/workflow-catalog")
    public java.util.List<WorkflowCatalogEntry> workflowCatalog() {
        requirePlatformAdmin();
        Long templateCompanyId = templateCompanyProperties.id();
        return jdbcTemplate.query("SELECT document_type, label FROM workflow_definition", (rs, i) -> {
            String docType = rs.getString(1);
            String label = rs.getString(2);
            var edges = jdbcTemplate.query(
                    "SELECT id, from_state, to_state FROM workflow_transition WHERE company_id = ? AND document_type = ? "
                            + "ORDER BY from_state, to_state",
                    (er, j) -> new WorkflowCatalogEdge(er.getLong(1), er.getString(2), er.getString(3)),
                    templateCompanyId, docType);
            return new WorkflowCatalogEntry(docType, label, edges);
        });
    }

    /** Paket Oluşturucu: yeni paket tanımlar (modül seti + isteğe bağlı varsayılan parametre değerleri). */
    @PostMapping("/plans")
    public com.serp.service.CompanyEntitlementService.PlanInfo createPlan(@RequestBody com.serp.service.CompanyEntitlementService.CreatePlanRequest req) {
        requirePlatformAdmin();
        var plan = entitlementService.createPlan(req);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, null, "PLATFORM_PLAN_CREATED",
                "Platform yöneticisi yeni paket tanımladı: " + plan.code(), "Plan", null, CurrentUser.get().userId(),
                null, null, "CREATE", "PLATFORM", null, null, null);
        return plan;
    }

    @PutMapping("/plans/{code}")
    public com.serp.service.CompanyEntitlementService.PlanInfo updatePlan(@PathVariable String code,
            @RequestBody com.serp.service.CompanyEntitlementService.CreatePlanRequest req) {
        requirePlatformAdmin();
        var plan = entitlementService.updatePlan(code, req);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, null, "PLATFORM_PLAN_UPDATED",
                "Platform yöneticisi paketi düzenledi: " + code, "Plan", null, CurrentUser.get().userId(),
                null, null, "UPDATE", "PLATFORM", null, null, null);
        return plan;
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/plans/{code}")
    public void deletePlan(@PathVariable String code) {
        requirePlatformAdmin();
        entitlementService.deletePlan(code);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, null, "PLATFORM_PLAN_DELETED",
                "Platform yöneticisi paketi sildi: " + code, "Plan", null, CurrentUser.get().userId(),
                null, null, "DELETE", "PLATFORM", null, null, null);
    }

    public record ApplyPlanRequest(String planCode, boolean force) {}

    /** Paketi şirkete uygular (modül kümesi paketten gelir; ekran istisnaları korunur). */
    @PutMapping("/companies/{id}/plan")
    public java.util.Map<String, Boolean> applyPlan(@PathVariable Long id, @RequestBody ApplyPlanRequest req) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        entitlementService.applyPlan(id, req.planCode(), CurrentUser.get().userId(), req.force());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_COMPANY_PLAN",
                "Platform yöneticisi şirket paketini değiştirdi: " + req.planCode(), "Company", id, CurrentUser.get().userId(),
                null, null, "UPDATE", "PLATFORM", null, null, null);
        return entitlementService.modules(id);
    }

    @GetMapping("/companies/{id}/screens")
    public java.util.List<com.serp.service.CompanyEntitlementService.ScreenInfo> getScreens(@PathVariable Long id) {
        requirePlatformAdmin();
        return entitlementService.screens(id);
    }

    @PutMapping("/companies/{id}/screens")
    public java.util.List<com.serp.service.CompanyEntitlementService.ScreenInfo> setScreens(@PathVariable Long id, @RequestBody java.util.Map<String, Boolean> screens) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        entitlementService.setScreens(id, screens, CurrentUser.get().userId());
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_COMPANY_SCREENS",
                "Platform yöneticisi şirket ekran erişimini değiştirdi: " + screens.size() + " ekran", "Company", id, CurrentUser.get().userId(),
                null, null, "UPDATE", "PLATFORM", null, null, null);
        return entitlementService.screens(id);
    }

    public record ChangeLogRow(String kind, String target, String oldValue, String newValue, String changedBy, java.time.LocalDateTime changedAt) {}

    @GetMapping("/companies/{id}/entitlement-log")
    public java.util.List<ChangeLogRow> entitlementLog(@PathVariable Long id) {
        requirePlatformAdmin();
        return entitlementService.changeLog(id, 100).stream()
                .map(e -> new ChangeLogRow(e.kind(), e.target(), e.oldValue(), e.newValue(),
                        e.changedBy() == null ? "Sistem" : userRepository.findById(e.changedBy()).map(User::getUsername).orElse("#" + e.changedBy()),
                        e.changedAt()))
                .toList();
    }

    public record AddMemberRequest(String username, com.serp.domain.user.UserRole role) {}

    /** Var olan bir kullanıcı kimliğini (ör. mali müşavir) bu şirkete üye yapar; kullanıcı sonraki girişte şirket seçicide görür. */
    @PostMapping("/companies/{id}/members")
    public CompanyProfileDto addMember(@PathVariable Long id, @RequestBody AddMemberRequest req) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        User target = userRepository.findByUsername(req.username())
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException("Kullanıcı bulunamadı: " + req.username()));
        if (req.role() == null) {
            throw new com.serp.service.BusinessRuleViolationException("Rol seçilmelidir.");
        }
        if (c.getMaxUsers() != null && membershipRepository.findByUserIdAndCompanyId(target.getId(), id).isEmpty()
                && membershipRepository.countByCompanyIdAndIsActiveTrue(id) >= c.getMaxUsers()) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Lisanslı kullanıcı sayısına (" + c.getMaxUsers() + ") ulaşıldı.");
        }
        var m = membershipRepository.findByUserIdAndCompanyId(target.getId(), id).orElseGet(() -> {
            var n = new com.serp.domain.user.UserCompanyMembership();
            n.setUserId(target.getId());
            n.setCompanyId(id);
            return n;
        });
        m.setRole(req.role());
        m.setIsActive(true);
        membershipRepository.save(m);
        // Şirketin rolleri şirkete özeldir: üyenin o şirkette izin alabilmesi için rol koduyla eşleşen şirket rolü atanır.
        roleRepository.findByCompanyIdOrderByNameAsc(id).stream()
                .filter(r -> req.role().name().equals(r.getCode()))
                .findFirst()
                .ifPresent(r -> {
                    boolean assigned = userRoleAssignmentRepository.findByUserId(target.getId()).stream()
                            .anyMatch(a -> r.getId().equals(a.getRoleId()));
                    if (!assigned) {
                        var a = new com.serp.domain.user.UserRoleAssignment();
                        a.setUserId(target.getId());
                        a.setRoleId(r.getId());
                        userRoleAssignmentRepository.save(a);
                    }
                });
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_MEMBER_ADDED",
                "Platform yöneticisi '" + target.getUsername() + "' kullanıcısını şirkete " + req.role() + " rolüyle üye yaptı.",
                "User", target.getId(), CurrentUser.get().userId(), null, null, "CREATE", "PLATFORM", null, null, null);
        return toSummaryDto(c);
    }

    public record TemplateCompanyRow(Long id, String name) {}

    /** Şablon işaretli şirketler: yeni şirket kurulumunda "Temel Yapı" olarak seçilebilir (bkz. Şablon Şirket). */
    @GetMapping("/template-companies")
    public java.util.List<TemplateCompanyRow> templateCompanies() {
        requirePlatformAdmin();
        return companyRepository.findAll().stream().filter(c -> Boolean.TRUE.equals(c.getIsTemplate()))
                .map(c -> new TemplateCompanyRow(c.getId(), c.getName()))
                .sorted(java.util.Comparator.comparing(TemplateCompanyRow::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public record SetTemplateRequest(boolean isTemplate) {}

    @PutMapping("/companies/{id}/template")
    public void setTemplate(@PathVariable Long id, @RequestBody SetTemplateRequest req) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        c.setIsTemplate(req.isTemplate());
        companyRepository.save(c);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.INFO, id,
                req.isTemplate() ? "PLATFORM_COMPANY_TEMPLATE_MARKED" : "PLATFORM_COMPANY_TEMPLATE_UNMARKED",
                "Platform yöneticisi şirketi " + (req.isTemplate() ? "şablon olarak işaretledi." : "şablon işaretini kaldırdı."),
                "Company", id, CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
    }

    public record CreateCompanyRequest(CompanyProfileDto company, String adminFullName, String adminUsername, String planCode,
            String templateCode, Integer trialDays, Long templateCompanyId) {}

    @PostMapping("/companies")
    public CompanyProvisioningService.ProvisionResult createCompany(@RequestBody CreateCompanyRequest request) {
        requirePlatformAdmin();
        // bkz. TemplateCompanyProperties - denetim bulgusu: koda gömülü sabit yerine ortam değişkeniyle
        // geçersiz kılınabilen tek kaynak (varsayılan davranış aynı: şirket 1).
        Long templateCompanyId = request.templateCompanyId() != null ? request.templateCompanyId() : templateCompanyProperties.id();
        var result = companyProvisioningService.createCompany(
                templateCompanyId, request.company(), request.adminFullName(), request.adminUsername());
        Long newId = result.company().getId();
        Long actor = CurrentUser.get().userId();
        // Denetim bulgusu: sihirbaz eskiden HER şirketi doğrudan Aktif (tam erişim) açıyordu - veri modelindeki
        // TRIAL durumu kurulum akışında hiç sunulmuyordu. İstenirse burada deneme olarak başlatılır.
        if (request.trialDays() != null && request.trialDays() > 0) {
            Company c = companyRepository.findById(newId).orElseThrow();
            c.setStatus("TRIAL");
            c.setTrialEndsAt(java.time.LocalDate.now().plusDays(request.trialDays()));
            companyRepository.save(c);
        }
        // Sektör şablonu paketini ve parametrelerini uygular; "Paket" alanındaki seçim HER ZAMAN
        // sonda ve KESİN olarak uygulanır (bkz. ISLETME_KURULUM_BULGULARI.md madde 7 - eskiden
        // kullanıcı "Tüm modüller açık (paket yok)" seçtiğinde planCode boş geldiği için hiçbir
        // şey yapılmıyordu ve şablonun kendi paketi sessizce yürürlükte kalıyordu).
        if (request.templateCode() != null && !request.templateCode().isBlank()) {
            companyTemplateService.apply(newId, request.templateCode(), actor);
        }
        if (request.planCode() != null && !request.planCode().isBlank()) {
            entitlementService.applyPlan(newId, request.planCode(), actor);
        } else {
            entitlementService.clearPlan(newId, actor);
        }
        return result;
    }

    public record InviteLinkResponse(Long userId, String username, String fullName, String inviteToken,
            java.time.LocalDateTime inviteTokenExpiresAt) {}

    /** test.md SIS-01 - yeni şirketin ilk yöneticisinin davet bağlantısı kaybolursa ya da süresi dolarsa tek
     * kurtarma yolu: şirketin kendi kullanıcı ekranları platform yöneticisine kapalı (başka şirket), normal
     * yeniden davet ucu da çağıranın şirketine kilitli. Daveti bekleyen yönetici (yoksa daveti bekleyen ilk
     * kullanıcı) için yeni bağlantı üretir, e-postayı tekrar gönderir ve bağlantıyı döner. */
    @PostMapping("/companies/{id}/reinvite-admin")
    public InviteLinkResponse reinviteAdmin(@PathVariable Long id) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        User pending = pendingInvite(id)
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException(
                        "Bu şirkette daveti bekleyen kullanıcı yok - yönetici şifresini zaten belirlemiş."));
        User u = userService.reissueInvite(id, pending.getId());
        return new InviteLinkResponse(u.getId(), u.getUsername(), u.getFullName(), u.getInviteToken(),
                u.getInviteTokenExpiresAt());
    }

    /** Daveti bekleyen (INVITED) kullanıcılardan önce ADMIN rolündeki, yoksa en eski olan. */
    private java.util.Optional<User> pendingInvite(Long companyId) {
        return userRepository.findByCompanyId(companyId).stream()
                .filter(u -> u.getStatus() == com.serp.domain.user.UserStatus.INVITED)
                .min(java.util.Comparator
                        .comparing((User u) -> u.getRole() == com.serp.domain.user.UserRole.ADMIN ? 0 : 1)
                        .thenComparing(User::getId));
    }

    private CompanyProfileDto toSummaryDto(Company c) {
        CompanyProfileDto dto = companyProfileService.toDto(c);
        dto.setUserCount(userRepository.findByCompanyId(c.getId()).size());
        dto.setStatus(c.getStatus());
        dto.setTrialEndsAt(c.getTrialEndsAt());
        dto.setPlanCode(c.getPlanCode());
        dto.setMaxUsers(c.getMaxUsers());
        dto.setSuspendedReason(c.getSuspendedReason());
        dto.setActiveMembers((int) membershipRepository.countByCompanyIdAndIsActiveTrue(c.getId()));
        dto.setIsTemplate(c.getIsTemplate());
        pendingInvite(c.getId()).ifPresent(u -> {
            dto.setPendingInviteUsername(u.getUsername());
            dto.setPendingInviteExpired(u.getInviteTokenExpiresAt() != null
                    && u.getInviteTokenExpiresAt().isBefore(java.time.LocalDateTime.now()));
        });
        dto.setEDonusumStatus(
                integrationConfigRepository.findByCompanyIdAndCategoryAndActiveTrue(c.getId(), IntegrationCategory.E_TRANSFORMATION)
                        .stream().findFirst().map(ic -> ic.getLastHealthStatus() == null ? "YAPILANDIRILDI" : ic.getLastHealthStatus())
                        .orElse(null));
        return dto;
    }
}
