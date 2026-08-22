package com.serp.web.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ChartOfAccountImportResultDto {
    private int importedCount;
    /** bkz. GÖREV bölüm 1 (madde 47) - satır numarasıyla hata listesi (boşsa import BAŞARILIDIR). */
    private List<RowError> errors = new ArrayList<>();
    /** bkz. GÖREV bölüm 21 (PHASE 2) - `dryRun=true` istekte doldurulur (Import Wizard'ın
     * "Preview" adımı); veritabanına HİÇBİR ŞEY yazılmadan, hata yoksa neyin içeri
     * aktarılacağının önizlemesini taşır. */
    private boolean dryRun;
    private List<PreviewRow> preview = new ArrayList<>();

    @Getter
    @Setter
    @NoArgsConstructor
    public static class RowError {
        private int row;
        private String message;

        public RowError(int row, String message) {
            this.row = row;
            this.message = message;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class PreviewRow {
        private String accountCode;
        private String accountName;
        private String accountLevel;
        private String parentCode;
        // bkz. gerçek hata (canlı curl testinde bulundu) - alan adı `isNew` olsaydı Lombok
        // `isNew()` getter'ı üretir (zaten "is" ile başlayan alanlara "is" ÖNEKİ EKLEMEZ),
        // Jackson da bunu "New" (baş harfi büyük "is" kesilmiş) -> "new" property adına
        // eşler; frontend'in beklediği "isNew" JSON anahtarı YERİNE "new" dönerdi. Bilinçli
        // olarak "newAccount" adı kullanılarak bu ambiguity'den tamamen kaçınıldı.
        private boolean newAccount;

        public PreviewRow(String accountCode, String accountName, String accountLevel, String parentCode, boolean newAccount) {
            this.accountCode = accountCode;
            this.accountName = accountName;
            this.accountLevel = accountLevel;
            this.parentCode = parentCode;
            this.newAccount = newAccount;
        }
    }
}
