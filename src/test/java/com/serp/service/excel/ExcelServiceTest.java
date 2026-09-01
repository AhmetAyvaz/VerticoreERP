package com.serp.service.excel;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.web.dto.CompanySetupImportResultDto;
import com.serp.web.dto.ExcelImportResultDto;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

/**
 * bkz. PROGRESS madde 120 bölüm 3/4 - generic Excel motoru için birim testleri (sahte descriptor
 * ile POI round-trip, FK/DB'ye dokunmadan).
 */
class ExcelServiceTest {

    /** İçe aktarılan satırları bir listeye biriktiren sahte descriptor. */
    static class FakeDescriptor implements ExcelEntityDescriptor {
        final String key;
        final int stage;
        final List<Map<String, String>> imported = new ArrayList<>();
        final List<Map<String, String>> existing = new ArrayList<>();

        FakeDescriptor(String key, int stage) {
            this.key = key;
            this.stage = stage;
        }

        @Override public String key() { return key; }
        @Override public String sheetName() { return key + " Sheet"; }
        @Override public int dependencyStage() { return stage; }
        @Override public List<ExcelColumn> columns() {
            return List.of(ExcelColumn.req("Ad"), ExcelColumn.opt("Kod"));
        }
        @Override public List<Map<String, String>> exportRows(Long companyId) { return existing; }
        @Override public void importRow(Long companyId, Long userId, Map<String, String> row) {
            if ("PATLA".equals(row.get("Ad"))) {
                throw new IllegalArgumentException("Örnek hata");
            }
            imported.add(new LinkedHashMap<>(row));
        }
    }

    private ExcelService service(ExcelEntityDescriptor... d) {
        return new ExcelService(List.of(d));
    }

    @Test
    void templateHasHeaderRowWithRequiredMarker() throws Exception {
        FakeDescriptor d = new FakeDescriptor("A", 10);
        byte[] xlsx = service(d).template("A");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            var header = wb.getSheetAt(0).getRow(0);
            assertThat(header.getCell(0).getStringCellValue()).isEqualTo("Ad *");
            assertThat(header.getCell(1).getStringCellValue()).isEqualTo("Kod");
        }
    }

    @Test
    void exportThenImportRoundTrips() throws Exception {
        FakeDescriptor d = new FakeDescriptor("A", 10);
        d.existing.add(Map.of("Ad", "Alfa", "Kod", "A1"));
        d.existing.add(Map.of("Ad", "Beta", "Kod", "B2"));
        byte[] xlsx = service(d).export(1L, "A");

        ExcelImportResultDto res = service(d).importOne(1L, 9L, "A", new ByteArrayInputStream(xlsx), false);
        assertThat(res.getImportedCount()).isEqualTo(2);
        assertThat(res.getErrors()).isEmpty();
        assertThat(d.imported).extracting(m -> m.get("Ad")).containsExactly("Alfa", "Beta");
    }

    @Test
    void dryRunProducesPreviewWithoutImporting() throws Exception {
        FakeDescriptor d = new FakeDescriptor("A", 10);
        d.existing.add(Map.of("Ad", "Alfa", "Kod", "A1"));
        byte[] xlsx = service(d).export(1L, "A");

        ExcelImportResultDto res = service(d).importOne(1L, 9L, "A", new ByteArrayInputStream(xlsx), true);
        assertThat(res.isDryRun()).isTrue();
        assertThat(res.getPreview()).hasSize(1);
        assertThat(d.imported).isEmpty();
    }

    @Test
    void rowErrorsAreReportedAndValidRowsStillImported() throws Exception {
        FakeDescriptor src = new FakeDescriptor("A", 10);
        src.existing.add(Map.of("Ad", "Alfa", "Kod", "A1"));
        src.existing.add(Map.of("Ad", "PATLA", "Kod", "X"));
        src.existing.add(Map.of("Ad", "Beta", "Kod", "B2"));
        byte[] xlsx = service(src).export(1L, "A");

        FakeDescriptor target = new FakeDescriptor("A", 10);
        ExcelImportResultDto res = service(target).importOne(1L, 9L, "A", new ByteArrayInputStream(xlsx), false);
        assertThat(res.getImportedCount()).isEqualTo(2);
        assertThat(res.getFailedCount()).isEqualTo(1);
        assertThat(res.getErrors()).singleElement().satisfies(e -> {
            assertThat(e.getRow()).isEqualTo(3);
            assertThat(e.getMessage()).contains("Örnek hata");
        });
    }

    @Test
    void companySetupTemplateHasOneSheetPerDescriptorInStageOrder() throws Exception {
        ExcelService s = service(new FakeDescriptor("B", 50), new FakeDescriptor("A", 10));
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(s.companySetupTemplate()))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(2);
            assertThat(wb.getSheetName(0)).isEqualTo("A Sheet"); // stage 10 önce
            assertThat(wb.getSheetName(1)).isEqualTo("B Sheet");
        }
    }

    @Test
    void companySetupImportProcessesPresentSheetsAndMarksMissing() throws Exception {
        FakeDescriptor a = new FakeDescriptor("A", 10);
        FakeDescriptor b = new FakeDescriptor("B", 50);
        a.existing.add(Map.of("Ad", "Alfa", "Kod", "A1"));
        // yalnızca A sheet'ini içeren bir workbook üret
        byte[] onlyA = service(a).export(1L, "A");

        CompanySetupImportResultDto res = service(a, b).importCompanySetup(1L, 9L, new ByteArrayInputStream(onlyA), false);
        var sheetA = res.getSheets().stream().filter(x -> x.getEntity().equals("A")).findFirst().orElseThrow();
        var sheetB = res.getSheets().stream().filter(x -> x.getEntity().equals("B")).findFirst().orElseThrow();
        assertThat(sheetA.isPresent()).isTrue();
        assertThat(sheetA.getImported()).isEqualTo(1);
        assertThat(sheetB.isPresent()).isFalse();
        assertThat(res.getTotalImported()).isEqualTo(1);
    }
}
