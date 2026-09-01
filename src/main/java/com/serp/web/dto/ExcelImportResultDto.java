package com.serp.web.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 120 bölüm 3 - tek varlık Excel import sonucu (TDHP `ChartOfAccountImportResultDto`
 * deseni). `errors` boş değilse bile HTTP 200 döner - istemci `errors[]`i inceler.
 */
@Getter
@Setter
public class ExcelImportResultDto {

    private String entity;
    private boolean dryRun;
    private int importedCount;
    private int failedCount;
    private List<RowError> errors = new ArrayList<>();
    /** dryRun=true'da doğrulanan satırların önizlemesi (header -&gt; değer). */
    private List<Map<String, String>> preview = new ArrayList<>();

    @Getter
    @Setter
    public static class RowError {
        /** Excel satır numarası (1 tabanlı, başlık = 1). */
        private int row;
        private String message;

        public RowError() {}

        public RowError(int row, String message) {
            this.row = row;
            this.message = message;
        }
    }
}
