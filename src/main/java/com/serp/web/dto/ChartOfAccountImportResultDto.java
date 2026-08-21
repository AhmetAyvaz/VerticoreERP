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
}
