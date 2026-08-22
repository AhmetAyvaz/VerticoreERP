package com.serp.web;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ChartOfAccountImportService;
import com.serp.web.dto.ChartOfAccountDto;
import com.serp.web.dto.ChartOfAccountImportResultDto;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * bkz. serp-spec.md SS5.1 (Tek Duzen Hesap Plani) ve GÖREV bölüm 1 (madde 47)
 * - Excel Import (bkz. {@link ChartOfAccountImportService}) ve manuel ekleme
 * kısıtı: Sistem Kurulum ekranından TEK TEK eklenen hesaplar yalnızca
 * {@link AccountLevel#ALT_HESAP} olabilir ve GEÇERLİ, veritabanında tanımlı
 * bir {@link AccountLevel#ANA_HESAP} ebeveyni ZORUNLUDUR - Grup/Sınıf/Ana
 * Hesap seviyeleri yalnızca Excel Import ile (tüm hiyerarşiyi sıfırdan
 * kurabilen, bu kısıta tabi OLMAYAN ayrı bir akış) oluşturulabilir.
 */
@RestController
@RequestMapping("/api/accounting/chart-of-accounts")
public class ChartOfAccountController {

    private final ChartOfAccountRepository chartOfAccountRepository;
    private final ChartOfAccountImportService chartOfAccountImportService;

    public ChartOfAccountController(
            ChartOfAccountRepository chartOfAccountRepository, ChartOfAccountImportService chartOfAccountImportService) {
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.chartOfAccountImportService = chartOfAccountImportService;
    }

    @GetMapping
    public List<ChartOfAccountDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return chartOfAccountRepository.findAll().stream()
                .filter(a -> companyId.equals(a.getCompanyId()))
                .map(this::toDto)
                .toList();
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
                .ifPresent(a -> {
                    throw new BusinessRuleViolationException("Bu Hesap Kodu (" + request.getAccountCode() + ") zaten kullaniliyor.");
                });
        ChartOfAccount parent = chartOfAccountRepository
                .findByCompanyIdAndAccountCode(companyId, request.getParentCode())
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Secilen Ust Hesap (" + request.getParentCode() + ") sistemde tanimli degil."));
        if (parent.getAccountLevel() != AccountLevel.ANA_HESAP) {
            throw new BusinessRuleViolationException(
                    "Ust Hesap yalnizca bir Ana Hesap olabilir (secilen '" + request.getParentCode() + "' bir "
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
        account.setNormalBalance(com.serp.domain.accounting.AccountClassifier.normalBalanceFor(account.getAccountType()));
        account.setFinancialStatementClass(
                com.serp.domain.accounting.AccountClassifier.financialStatementClassFor(account.getAccountCode()));
        account.setIsSelectable(true);
        return toDto(chartOfAccountRepository.save(account));
    }

    /** bkz. GÖREV bölüm 1 - "Excel Import" butonu. Şablon: A=Hesap Kodu, B=Hesap Adı,
     * C=Hesap Türü (Grup/Sınıf/Ana Hesap/Alt Hesap), D=Üst Grubu. */
    @PostMapping("/import")
    public ChartOfAccountImportResultDto importExcel(@RequestParam("file") MultipartFile file) {
        Long companyId = CurrentUser.get().companyId();
        if (file.isEmpty()) {
            throw new BusinessRuleViolationException("Dosya bos veya secilmedi.");
        }
        try {
            return chartOfAccountImportService.importFromExcel(companyId, file.getInputStream());
        } catch (IOException e) {
            throw new UncheckedIOException("Excel dosyasi okunamadi: " + e.getMessage(), e);
        }
    }

    private ChartOfAccountDto toDto(ChartOfAccount account) {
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
        return dto;
    }
}
