package com.serp.service;

import com.serp.domain.accounting.AccountClassifier;
import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.web.dto.ChartOfAccountImportResultDto;
import com.serp.web.dto.ChartOfAccountImportResultDto.RowError;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. GÖREV bölüm 1 (madde 47) - Tek Düzen Hesap Planı Excel Import.
 * Şablon kolonları: A=Hesap Kodu, B=Hesap Adı, C=Hesap Türü (Grup/Sınıf/Ana
 * Hesap/Alt Hesap - Türkçe serbest metin, büyük/küçük harf ve boşluk/tire
 * farkı gözetilmeden eşleştirilir), D=Üst Grubu (üst hesap kodu, Grup
 * satırlarında boş bırakılabilir). 1. satır (header) atlanır.
 *
 * <p>Manuel eklemeden FARKLI olarak (bkz. ChartOfAccountController - yalnızca
 * ALT_HESAP + var olan bir ANA_HESAP ebeveyni zorunlu), import TÜM
 * hiyerarşiyi (Grup/Sınıf/Ana Hesap/Alt Hesap) SIFIRDAN kurabilir - PRD'nin
 * "Sistem Kurulum Guard" istisnası. Tek kısıt: dosyadaki HER satırın (Grup
 * hariç, çünkü Grup'un üst grubu yoktur) üst hesabı ya veritabanında ZATEN
 * var olmalı YA DA dosyada bu satırdan ÖNCE tanımlanmış olmalıdır (yukarıdan
 * aşağıya, Grup→Sınıf→Ana Hesap→Alt Hesap sırasıyla doldurulmuş bir dosya
 * varsayılır) - aksi halde o satır "yetim/orphan" sayılır ve satır
 * numarasıyla reddedilir. Doğrulama TÜM dosya için yapılır; TEK bir satır
 * bile geçersizse hiçbir satır içeri alınmaz (tutarsız/yarım bir hesap planı
 * oluşmasın diye) - bkz. {@link #importFromExcel}'in dönen sonucundaki
 * `errors` listesi boşsa import gerçekleşmiştir, doluysa HİÇBİR ŞEY
 * yazılmamıştır.
 */
@Service
public class ChartOfAccountImportService {

    private final ChartOfAccountRepository chartOfAccountRepository;

    public ChartOfAccountImportService(ChartOfAccountRepository chartOfAccountRepository) {
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    private record ParsedRow(int rowNumber, String code, String name, AccountLevel level, String parentCode) {}

    @Transactional
    public ChartOfAccountImportResultDto importFromExcel(Long companyId, InputStream inputStream) {
        ChartOfAccountImportResultDto result = new ChartOfAccountImportResultDto();
        List<ParsedRow> parsedRows = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                int excelRowNumber = r + 1;
                String code = cellText(row, 0, formatter);
                String name = cellText(row, 1, formatter);
                String typeText = cellText(row, 2, formatter);
                String parent = cellText(row, 3, formatter);
                if (code.isBlank() && name.isBlank() && typeText.isBlank() && parent.isBlank()) {
                    continue; // tamamen bos satir sessizce atlanir
                }
                if (code.isBlank()) {
                    result.getErrors().add(new RowError(excelRowNumber, "Hesap Kodu (A sutunu) bos olamaz"));
                    continue;
                }
                if (name.isBlank()) {
                    result.getErrors().add(new RowError(excelRowNumber, "Hesap Adi (B sutunu) bos olamaz"));
                    continue;
                }
                AccountLevel level = parseLevel(typeText);
                if (level == null) {
                    result.getErrors()
                            .add(new RowError(
                                    excelRowNumber,
                                    "Gecersiz Hesap Turu (C sutunu): '" + typeText + "' - Grup, Sinif, Ana Hesap veya Alt Hesap olmali"));
                    continue;
                }
                parsedRows.add(new ParsedRow(excelRowNumber, code.trim(), name.trim(), level, parent.isBlank() ? null : parent.trim()));
            }
        } catch (IOException | RuntimeException e) {
            throw new BusinessRuleViolationException("Excel dosyasi okunamadi/parse edilemedi: " + e.getMessage());
        }

        if (parsedRows.isEmpty() && result.getErrors().isEmpty()) {
            throw new BusinessRuleViolationException("Excel dosyasinda ice aktarilacak gecerli satir bulunamadi.");
        }

        // bkz. sinif yorumu - "bilinen" kodlar: once veritabanindaki mevcut kodlar, sonra dosya
        // SIRASIYLA islenirken basariyla dogrulanan her satirin kodu bu kumeye eklenir - boylece
        // bir Alt Hesap, kendisinden ONCEKI bir satirda tanimlanmis bir Ana Hesap'a atif verebilir.
        Set<String> resolvedCodes = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .map(ChartOfAccount::getAccountCode)
                .collect(Collectors.toCollection(HashSet::new));
        Set<String> definedInThisFile = new HashSet<>();
        List<ParsedRow> validRows = new ArrayList<>();

        for (ParsedRow pr : parsedRows) {
            if (!definedInThisFile.add(pr.code())) {
                result.getErrors().add(new RowError(pr.rowNumber(), "Hesap Kodu (" + pr.code() + ") dosya icinde birden fazla kez geciyor"));
                continue;
            }
            if (pr.parentCode() != null && !resolvedCodes.contains(pr.parentCode())) {
                result.getErrors()
                        .add(new RowError(
                                pr.rowNumber(),
                                "Ust hesap (" + pr.parentCode() + ") ne veritabaninda ne de bu dosyada daha once tanimli - '"
                                        + pr.code() + "' satiri yetim (orphan) kabul edildi"));
                continue;
            }
            resolvedCodes.add(pr.code());
            validRows.add(pr);
        }

        if (!result.getErrors().isEmpty()) {
            // bkz. sinif yorumu - tum-ya-da-hic: herhangi bir satir gecersizse HICBIR SEY yazilmaz.
            return result;
        }

        for (ParsedRow pr : validRows) {
            ChartOfAccount account = chartOfAccountRepository
                    .findByCompanyIdAndAccountCode(companyId, pr.code())
                    .orElseGet(ChartOfAccount::new);
            account.setCompanyId(companyId);
            account.setAccountCode(pr.code());
            account.setAccountName(pr.name());
            account.setParentCode(pr.parentCode());
            account.setAccountLevel(pr.level());
            if (account.getAccountType() == null) {
                account.setAccountType(defaultAccountTypeFor(pr.code()));
            }
            account.setIsActive(true);
            // bkz. PHASE 1 (Muhasebe Altyapısı) - AccountClassifier tek kaynak (ChartOfAccountController.
            // create() ile AYNI mantık); Excel Import Grup/Sınıf/Ana Hesap/Alt Hesap TÜMÜNÜ
            // ekleyebildiğinden isSelectable yalnızca ALT_HESAP için true'dur.
            account.setNormalBalance(AccountClassifier.normalBalanceFor(account.getAccountType()));
            account.setFinancialStatementClass(AccountClassifier.financialStatementClassFor(account.getAccountCode()));
            account.setIsSelectable(account.getAccountLevel() == AccountLevel.ALT_HESAP);
            chartOfAccountRepository.save(account);
        }
        result.setImportedCount(validRows.size());
        return result;
    }

    /** bkz. GÖREV bölüm 1 - "Grup, Sınıf, Ana Hesap, Alt Hesap" Türkçe metinlerini, boşluk/tire/
     * büyük-küçük harf farkına duyarsız şekilde {@link AccountLevel}e eşler. */
    private AccountLevel parseLevel(String text) {
        String normalized = text.trim().toUpperCase(Locale.forLanguageTag("tr")).replace(" ", "_").replace("İ", "I");
        return switch (normalized) {
            case "GRUP" -> AccountLevel.GRUP;
            case "SINIF" -> AccountLevel.SINIF;
            case "ANA_HESAP", "ANAHESAP" -> AccountLevel.ANA_HESAP;
            case "ALT_HESAP", "ALTHESAP" -> AccountLevel.ALT_HESAP;
            default -> null;
        };
    }

    /** Tek Düzen Hesap Planı'nın standart ilk-hane kuralı: 1-2=AKTIF, 3-5=PASIF, 6-7=GELIR/GIDER
     * (kabaca) - yalnızca kullanıcı Excel'de accountType belirtmediği/mevcut kayıtta boş olduğu
     * durumlarda makul bir varsayılan sağlamak içindir, kesin bir muhasebe kuralı DEĞİLDİR. */
    private String defaultAccountTypeFor(String code) {
        if (code.isEmpty()) {
            return null;
        }
        char first = code.charAt(0);
        return switch (first) {
            case '1', '2' -> "AKTIF";
            case '3', '4', '5' -> "PASIF";
            case '6' -> "GELIR";
            case '7' -> "GIDER";
            default -> null;
        };
    }

    private String cellText(Row row, int cellIndex, DataFormatter formatter) {
        var cell = row.getCell(cellIndex);
        return cell == null ? "" : formatter.formatCellValue(cell).trim();
    }
}
