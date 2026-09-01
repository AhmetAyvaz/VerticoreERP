package com.serp.web.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 120 bölüm 4 - çoklu-sheet Şirket Kurulumu import sonucu. Her sheet için
 * ayrı özet + toplam. Senkron (canlı progress bar YOK - kullanıcı kararı).
 */
@Getter
@Setter
public class CompanySetupImportResultDto {

    private boolean dryRun;
    private int totalImported;
    private int totalFailed;
    private List<SheetResult> sheets = new ArrayList<>();

    @Getter
    @Setter
    public static class SheetResult {
        private String entity;
        private String sheet;
        /** Dosyada bu sheet var mıydı? */
        private boolean present;
        private int totalRows;
        private int imported;
        private int failed;
        private List<ExcelImportResultDto.RowError> errors = new ArrayList<>();
    }
}
