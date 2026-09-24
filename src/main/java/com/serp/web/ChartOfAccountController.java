package com.serp.web;

import com.serp.domain.accounting.AccountClassifier;
import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.JournalEntryLineRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ChartOfAccountImportService;
import com.serp.web.dto.ChartOfAccountDto;
import com.serp.web.dto.ChartOfAccountImportResultDto;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. serp-spec.md SS5.1 (Tek Duzen Hesap Plani) ve GÖREV bölüm 1 (madde 47)
 * - Excel Import (bkz. {@link ChartOfAccountImportService}) ve manuel ekleme
 * kısıtı: Sistem Kurulum ekranından TEK TEK eklenen hesaplar yalnızca
 * {@link AccountLevel#ALT_HESAP} olabilir ve GEÇERLİ, veritabanında tanımlı
 * bir {@link AccountLevel#ANA_HESAP} ebeveyni ZORUNLUDUR - Grup/Sınıf/Ana
 * Hesap seviyeleri yalnızca Excel Import ile (tüm hiyerarşiyi sıfırdan
 * kurabilen, bu kısıta tabi OLMAYAN ayrı bir akış) oluşturulabilir.
 *
 * <p>PHASE 2 (Muhasebe Altyapısı) - Tree-Grid ekranının ihtiyaç duyduğu: Düzenle (PUT),
 * Sil (DELETE, kullanım guard'ı + soft-delete), effective-active hesaplama (bkz. GÖREV
 * bölüm 16), Excel Import Wizard (dryRun/preview + RESET modu, bkz. GÖREV bölüm 21) ve
 * şablon indirme eklendi.
 */
@RestController
@RequestMapping("/api/accounting/chart-of-accounts")
public class ChartOfAccountController {

    private final ChartOfAccountRepository chartOfAccountRepository;
    private final ChartOfAccountImportService chartOfAccountImportService;
    private final JournalEntryLineRepository journalEntryLineRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final jakarta.persistence.EntityManager entityManager;

    public ChartOfAccountController(
            ChartOfAccountRepository chartOfAccountRepository,
            ChartOfAccountImportService chartOfAccountImportService,
            JournalEntryLineRepository journalEntryLineRepository,
            CashBankAccountRepository cashBankAccountRepository,
            jakarta.persistence.EntityManager entityManager) {
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.chartOfAccountImportService = chartOfAccountImportService;
        this.journalEntryLineRepository = journalEntryLineRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.entityManager = entityManager;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<ChartOfAccountDto> list() {
        Long companyId = CurrentUser.get().companyId();
        List<ChartOfAccount> accounts = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .toList();
        Map<String, ChartOfAccount> byCode = new HashMap<>();
        accounts.forEach(a -> byCode.put(a.getAccountCode(), a));
        Set<String> parentCodesInUse = new HashSet<>();
        accounts.forEach(a -> {
            if (a.getParentCode() != null) parentCodesInUse.add(a.getParentCode());
        });
        return accounts.stream().map(a -> toDto(a, byCode, parentCodesInUse, companyId)).toList();
    }

    /** bkz. sinif yorumu - manuel ekleme DAIMA Alt Hesap'tir, secilen ust hesap GERCEKTEN var
     * olmali VE Ana Hesap seviyesinde olmalidir (bir Alt Hesap'in altina baska bir Alt Hesap
     * acilamaz - Tek Duzen Hesap Plani'nin standart iki-seviyeli alt hesap mimarisiyle tutarli). */
    @PostMapping
    public ChartOfAccountDto create(@RequestBody ChartOfAccountDto request) {
        Long companyId = CurrentUser.get().companyId();
        if (request.getAccountCode() == null || request.getAccountCode().isBlank()) {
            throw new BusinessRuleViolationException("Hesap Kodu zorunludur.");
        }
        if (request.getAccountName() == null || request.getAccountName().isBlank()) {
            throw new BusinessRuleViolationException("Hesap Adi zorunludur.");
        }
        if (request.getParentCode() == null || request.getParentCode().isBlank()) {
            throw new BusinessRuleViolationException(
                    "Manuel eklemede Ust Hesap (Ana Hesap) secimi zorunludur - Grup/Sinif/Ana Hesap yalniz Excel Import ile eklenebilir.");
        }
        chartOfAccountRepository
                .findByCompanyIdAndAccountCode(companyId, request.getAccountCode())
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .ifPresent(a -> {
                    throw new BusinessRuleViolationException("Bu Hesap Kodu (" + request.getAccountCode() + ") zaten kullaniliyor.");
                });
        ChartOfAccount parent = chartOfAccountRepository
                .findByCompanyIdAndAccountCode(companyId, request.getParentCode())
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Seçilen Ust Hesap (" + request.getParentCode() + ") sistemde tanımlı değil."));
        if (parent.getAccountLevel() != AccountLevel.ANA_HESAP) {
            throw new BusinessRuleViolationException(
                    "Ust Hesap yalnızca bir Ana Hesap olabilir (seçilen '" + request.getParentCode() + "' bir "
                            + (parent.getAccountLevel() == null ? "tanimsiz seviye" : parent.getAccountLevel()) + ").");
        }

        ChartOfAccount account = new ChartOfAccount();
        account.setCompanyId(companyId);
        account.setAccountCode(request.getAccountCode().trim());
        account.setAccountName(request.getAccountName().trim());
        account.setParentCode(request.getParentCode().trim());
        account.setAccountType(request.getAccountType() != null ? request.getAccountType() : parent.getAccountType());
        account.setAccountLevel(AccountLevel.ALT_HESAP);
        account.setIsActive(true);
        // bkz. PHASE 1 (Muhasebe Altyapısı) - AccountClassifier tek kaynak (bkz. V27 migration
        // backfill'i ile AYNI mantık); manuel eklenen hesap DAİMA Alt Hesap olduğundan
        // isSelectable DAİMA true.
        account.setNormalBalance(AccountClassifier.normalBalanceFor(account.getAccountType()));
        account.setFinancialStatementClass(AccountClassifier.financialStatementClassFor(account.getAccountCode()));
        account.setIsSelectable(true);
        ChartOfAccount saved = chartOfAccountRepository.save(account);
        return toDto(saved, Map.of(saved.getAccountCode(), saved), Set.of(), companyId);
    }

    /** bkz. GÖREV bölüm 15/16 (madde 2, PHASE 2) - yalnızca Hesap Adı ve Aktif/Pasif durumu
     * düzenlenebilir; Hesap Kodu/Üst Hesap/Seviye/Tür KASITLI olarak değiştirilemez (hiyerarşi
     * bütünlüğü + zaten kullanılmış olabilecek bir kodun anlamının değişmesini önlemek için -
     * kod/hiyerarşi değişikliği gerekiyorsa hesap silinip yeniden eklenmelidir). */
    @PutMapping("/{id}")
    public ChartOfAccountDto update(@PathVariable Long id, @RequestBody ChartOfAccountDto request) {
        Long companyId = CurrentUser.get().companyId();
        ChartOfAccount account = chartOfAccountRepository
                .findById(id)
                .filter(a -> companyId.equals(a.getCompanyId()) && !Boolean.TRUE.equals(a.getIsDeleted()))
                .orElseThrow(() -> new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Hesap bulunamadı: id=" + id));
        if (request.getAccountName() != null && !request.getAccountName().isBlank()) {
            account.setAccountName(request.getAccountName().trim());
        }
        if (request.getIsActive() != null) {
            account.setIsActive(request.getIsActive());
        }
        ChartOfAccount saved = chartOfAccountRepository.save(account);
        List<ChartOfAccount> all = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .toList();
        Map<String, ChartOfAccount> byCode = new HashMap<>();
        all.forEach(a -> byCode.put(a.getAccountCode(), a));
        Set<String> parentCodesInUse = new HashSet<>();
        all.forEach(a -> {
            if (a.getParentCode() != null) parentCodesInUse.add(a.getParentCode());
        });
        return toDto(saved, byCode, parentCodesInUse, companyId);
    }

    /** bkz. GÖREV bölüm 15 - hard-delete YASAK: hesapta Yevmiye hareketi varsa, aktif/herhangi
     * bir child hesabı varsa veya başka bir modülde (Kasa/Banka) referanslanıyorsa 409 ile
     * reddedilir; aksi halde soft-delete (`is_deleted=true`). */
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        ChartOfAccount account = chartOfAccountRepository
                .findById(id)
                .filter(a -> companyId.equals(a.getCompanyId()) && !Boolean.TRUE.equals(a.getIsDeleted()))
                .orElseThrow(() -> new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Hesap bulunamadı: id=" + id));
        assertDeletable(account, companyId);
        account.setIsDeleted(true);
        chartOfAccountRepository.save(account);
        return ResponseEntity.noContent().build();
    }

    private void assertDeletable(ChartOfAccount account, Long companyId) {
        boolean hasChildren = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .anyMatch(a -> account.getAccountCode().equals(a.getParentCode()));
        if (hasChildren) {
            throw new BusinessRuleViolationException(
                    "Bu hesabın alt hesapları olduğu için silinemez: " + account.getAccountCode()
                            + " (önce alt hesapları silin/taşıyın).");
        }
        if (journalEntryLineRepository.existsByAccountCodeAndCompanyId(account.getAccountCode(), companyId)) {
            throw new BusinessRuleViolationException(
                    "Bu hesap muhasebe hareketlerinde kullanıldığı için silinemez: " + account.getAccountCode());
        }
        if (cashBankAccountRepository.existsByCompanyIdAndAccountCode(companyId, account.getAccountCode())) {
            throw new BusinessRuleViolationException(
                    "Bu hesap bir Kasa/Banka hesabına bağlı olduğu için silinemez: " + account.getAccountCode());
        }
        // bkz. PROGRESS madde 135 ([TC-MIZAN-001/002]) - aktif bir Yevmiye Otomasyon kuralında
        // kullanılan hesap silinirse otomatik fişler sessizce bozulur; bu da engellenir.
        Number ruleUse = (Number) entityManager.createNativeQuery(
                        "SELECT COUNT(*) FROM posting_rule_lines l JOIN posting_rules r ON r.id = l.posting_rule_id "
                                + "WHERE r.company_id = :cid AND r.is_active = true AND l.account_code = :acc")
                .setParameter("cid", companyId)
                .setParameter("acc", account.getAccountCode())
                .getSingleResult();
        if (ruleUse.longValue() > 0) {
            throw new BusinessRuleViolationException(
                    "Bu hesap aktif bir Yevmiye Otomasyon kuralında kullanıldığı için silinemez: " + account.getAccountCode());
        }
        // bkz. test.md MUH-02 - bu guard yalnızca posting_rule_lines'ı kontrol ediyordu;
        // Vergi Hesap Bağlantısı'ndaki (vat_rate_account_mappings) hedef hesap referansları
        // kontrolsüz kalıp silindiğinde KDV oran-bazlı postalama sessizce fallback formülüne düşerdi.
        Number vatMappingUse = (Number) entityManager.createNativeQuery(
                        "SELECT COUNT(*) FROM vat_rate_account_mappings "
                                + "WHERE company_id = :cid AND is_active = true AND target_account_code = :acc")
                .setParameter("cid", companyId)
                .setParameter("acc", account.getAccountCode())
                .getSingleResult();
        if (vatMappingUse.longValue() > 0) {
            throw new BusinessRuleViolationException(
                    "Bu hesap aktif bir Vergi Hesap Bağlantısında (KDV oran eşleştirmesi) kullanıldığı için silinemez: "
                            + account.getAccountCode());
        }
        // bkz. Muhasebe Hesap Tanımları (docs/muhasebe-hesap-tanimlari-tasarim.md) - bu üç eşleştirme
        // tablosundaki hedef hesap kodları da (KDV mapping ile AYNI ilke) korunur: motor artık tanımsız/
        // bozuk bir hesap bağlantısında SESSİZCE varsayılana düşmüyor, belge onayını doğrudan engelliyor -
        // bu yüzden silme anında engellemek (geç ve şaşırtıcı bir hata yerine) çok daha kullanıcı dostu.
        Number roleUse = (Number) entityManager.createNativeQuery(
                        "SELECT COUNT(*) FROM accounting_account_roles WHERE company_id = :cid AND account_code = :acc")
                .setParameter("cid", companyId).setParameter("acc", account.getAccountCode()).getSingleResult();
        if (roleUse.longValue() > 0) {
            throw new BusinessRuleViolationException(
                    "Bu hesap bir Muhasebe Hesap Tanımı (rolü) için atanmış olduğundan silinemez: " + account.getAccountCode()
                            + " (önce Muhasebe > Kurulum > Muhasebe Hesap Tanımları ekranından başka bir hesaba taşıyın).");
        }
        Number partyMappingUse = (Number) entityManager.createNativeQuery(
                        "SELECT COUNT(*) FROM account_mapping_rules WHERE company_id = :cid AND is_active = true AND target_account_code = :acc")
                .setParameter("cid", companyId).setParameter("acc", account.getAccountCode()).getSingleResult();
        if (partyMappingUse.longValue() > 0) {
            throw new BusinessRuleViolationException(
                    "Bu hesap aktif bir Cari Hesap Bağlantısında kullanıldığı için silinemez: " + account.getAccountCode());
        }
        Number productMappingUse = (Number) entityManager.createNativeQuery(
                        "SELECT COUNT(*) FROM product_account_mappings WHERE company_id = :cid AND is_active = true AND target_account_code = :acc")
                .setParameter("cid", companyId).setParameter("acc", account.getAccountCode()).getSingleResult();
        if (productMappingUse.longValue() > 0) {
            throw new BusinessRuleViolationException(
                    "Bu hesap aktif bir Stok Hesap Bağlantısında kullanıldığı için silinemez: " + account.getAccountCode());
        }
    }

    /** bkz. GÖREV bölüm 1/21 - "Excel Import" butonu (Wizard'ın son adımı). Şablon: A=Hesap
     * Kodu, B=Hesap Adı, C=Hesap Türü (Grup/Sınıf/Ana Hesap/Alt Hesap), D=Üst Grubu.
     * `dryRun=true` iken HİÇBİR ŞEY veritabanına yazılmaz - yalnızca doğrulama/önizleme sonucu
     * döner (bkz. GÖREV bölüm 21 "Preview tamamlanmadan database'e veri yazılması mümkün
     * olduğunca engellenmelidir"); `mode=RESET` iken import öncesi güvenle silinebilir TÜM
     * hesaplar temizlenir (bkz. ChartOfAccountImportService.reset()). */
    @PostMapping("/import")
    public ChartOfAccountImportResultDto importExcel(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @RequestParam(defaultValue = "UPSERT") String mode) {
        Long companyId = CurrentUser.get().companyId();
        if (file.isEmpty()) {
            throw new BusinessRuleViolationException("Dosya bos veya seçilmedi.");
        }
        try {
            if (!dryRun && "RESET".equalsIgnoreCase(mode)) {
                chartOfAccountImportService.reset(companyId);
            }
            return chartOfAccountImportService.importFromExcel(companyId, file.getInputStream(), dryRun);
        } catch (IOException e) {
            throw new UncheckedIOException("Excel dosyasi okunamadi: " + e.getMessage(), e);
        }
    }

    /** bkz. GÖREV bölüm 18 - Action Bar "Download Template" butonu. */
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> importTemplate() {
        byte[] bytes = chartOfAccountImportService.generateTemplate();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=Ornek_TDHP_Import_Sablonu.xlsx")
                .body(bytes);
    }

    /** bkz. GÖREV bölüm 21 "MODE 1 — RESET" - yalnızca güvenle silinebilir (kullanılmayan)
     * hesapları temizler; kullanımdaki hesaplara DOKUNMAZ. Import Wizard'dan BAĞIMSIZ olarak
     * da (dosya yüklemeden, salt temizlik için) çağrılabilir. */
    @PostMapping("/reset")
    public Map<String, Integer> reset() {
        Long companyId = CurrentUser.get().companyId();
        return Map.of("deletedCount", chartOfAccountImportService.reset(companyId));
    }

    /** bkz. GÖREV bölüm 16 (Parent Pasifleştirme) - "effective_active"i hesabın KENDİSİ ile
     * TÜM atalarının (parent_code zinciri) is_active durumuna göre türetir; döngüsel bir
     * hiyerarşiye karşı (parent_code gerçek bir FK olmadığından teorik olarak mümkün) `visited`
     * kümesiyle korunur. */
    private boolean computeEffectiveActive(ChartOfAccount account, Map<String, ChartOfAccount> byCode) {
        Set<String> visited = new HashSet<>();
        ChartOfAccount current = account;
        while (current != null) {
            if (!visited.add(current.getAccountCode())) {
                break; // dongusel referans - sonsuz donguyu engelle
            }
            if (!Boolean.TRUE.equals(current.getIsActive())) {
                return false;
            }
            current = current.getParentCode() == null ? null : byCode.get(current.getParentCode());
        }
        return true;
    }

    private ChartOfAccountDto toDto(
            ChartOfAccount account, Map<String, ChartOfAccount> byCode, Set<String> parentCodesInUse, Long companyId) {
        ChartOfAccountDto dto = new ChartOfAccountDto();
        dto.setId(account.getId());
        dto.setAccountCode(account.getAccountCode());
        dto.setAccountName(account.getAccountName());
        dto.setParentCode(account.getParentCode());
        dto.setAccountType(account.getAccountType());
        dto.setAccountLevel(account.getAccountLevel() == null ? null : account.getAccountLevel().name());
        dto.setIsActive(account.getIsActive());
        dto.setNormalBalance(account.getNormalBalance() == null ? null : account.getNormalBalance().name());
        dto.setFinancialStatementClass(
                account.getFinancialStatementClass() == null ? null : account.getFinancialStatementClass().name());
        dto.setIsSelectable(account.getIsSelectable());
        dto.setEffectiveActive(computeEffectiveActive(account, byCode));
        boolean hasChildren = parentCodesInUse.contains(account.getAccountCode());
        dto.setHasChildren(hasChildren);
        // bkz. GÖREV bölüm 61 (N+1 önleme) - liste ekranında yalnızca BELLEK-İÇİ, ucuz kontrol
        // (hasChildren) uygulanır; Yevmiye/Kasa-Banka referans kontrolü (pahalı, satır-başı ayrı
        // sorgu gerektirir) burada TEKRARLANMAZ - asıl, yetkili kontrol DELETE uç noktasının
        // kendisindedir (bkz. assertDeletable) - bu alan yalnızca "muhtemelen silinebilir mi"
        // sinyali verir, silme denemesi ayrıca kesin sonucu 409/204 ile döner.
        dto.setIsDeletable(!hasChildren);
        return dto;
    }
}
