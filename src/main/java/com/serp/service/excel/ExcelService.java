package com.serp.service.excel;

import com.serp.web.dto.CompanySetupImportResultDto;
import com.serp.web.dto.ExcelImportResultDto;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * bkz. PROGRESS madde 120 bölüm 3/4 - generic Excel export/şablon/import motoru (Apache POI 5.2.5).
 * Tek precedent {@code ChartOfAccountImportService} deseni: `WorkbookFactory` + `DataFormatter`
 * (her hücre string), başlık satırı atlanır, boş satırlar atlanır. All-or-nothing DEĞİL - geçerli
 * satırlar yazılır, hatalılar {@link ExcelImportResultDto.RowError} olarak raporlanır.
 */
@Service
public class ExcelService {

    private static final String XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final Map<String, ExcelEntityDescriptor> registry = new LinkedHashMap<>();

    public ExcelService(List<ExcelEntityDescriptor> descriptors) {
        descriptors.stream()
                .sorted(Comparator.comparingInt(ExcelEntityDescriptor::dependencyStage)
                        .thenComparing(ExcelEntityDescriptor::key))
                .forEach(d -> registry.put(d.key(), d));
    }

    public String xlsxMime() {
        return XLSX_MIME;
    }

    private ExcelEntityDescriptor descriptor(String key) {
        ExcelEntityDescriptor d = registry.get(key);
        if (d == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz varlık türü: " + key);
        }
        return d;
    }

    // ============================================================ export & şablon

    public byte[] export(Long companyId, String key) {
        ExcelEntityDescriptor d = descriptor(key);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(safeSheetName(d.sheetName()));
            writeHeader(wb, sheet, d, false);
            List<String> headers = headerList(d);
            List<Map<String, String>> rows = d.exportRows(companyId);
            for (int i = 0; i < rows.size(); i++) {
                Row r = sheet.createRow(i + 1);
                Map<String, String> data = rows.get(i);
                for (int c = 0; c < headers.size(); c++) {
                    r.createCell(c).setCellValue(nz(data.get(headers.get(c))));
                }
            }
            autoSize(sheet, headers.size());
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Excel üretilemedi: " + e.getMessage());
        }
    }

    public byte[] template(String key) {
        ExcelEntityDescriptor d = descriptor(key);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(safeSheetName(d.sheetName()));
            writeHeader(wb, sheet, d, true);
            int rowIdx = 1;
            for (Map<String, String> sample : d.sampleRows()) {
                Row r = sheet.createRow(rowIdx++);
                List<String> headers = headerList(d);
                for (int c = 0; c < headers.size(); c++) {
                    r.createCell(c).setCellValue(nz(sample.get(headers.get(c))));
                }
            }
            autoSize(sheet, d.columns().size());
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Şablon üretilemedi: " + e.getMessage());
        }
    }

    public byte[] companySetupTemplate() {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (ExcelEntityDescriptor d : registry.values()) {
                Sheet sheet = wb.createSheet(safeSheetName(d.sheetName()));
                writeHeader(wb, sheet, d, true);
                autoSize(sheet, d.columns().size());
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Şablon üretilemedi: " + e.getMessage());
        }
    }

    // ============================================================ import (tek varlık)

    public ExcelImportResultDto importOne(Long companyId, Long userId, String key, InputStream in, boolean dryRun) {
        ExcelEntityDescriptor d = descriptor(key);
        ExcelImportResultDto result = new ExcelImportResultDto();
        result.setEntity(key);
        result.setDryRun(dryRun);
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            importSheet(companyId, userId, d, sheet, dryRun, result.getErrors(), result.getPreview(), result);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Excel dosyası okunamadı: " + e.getMessage());
        }
        return result;
    }

    // ============================================================ import (çoklu-sheet / şirket kurulumu)

    public CompanySetupImportResultDto importCompanySetup(Long companyId, Long userId, InputStream in, boolean dryRun) {
        CompanySetupImportResultDto result = new CompanySetupImportResultDto();
        result.setDryRun(dryRun);
        try (Workbook wb = WorkbookFactory.create(in)) {
            for (ExcelEntityDescriptor d : registry.values()) { // registry zaten dependencyStage sıralı
                CompanySetupImportResultDto.SheetResult sr = new CompanySetupImportResultDto.SheetResult();
                sr.setEntity(d.key());
                sr.setSheet(d.sheetName());
                Sheet sheet = findSheet(wb, d.sheetName());
                if (sheet == null) {
                    sr.setPresent(false);
                    result.getSheets().add(sr);
                    continue;
                }
                sr.setPresent(true);
                ExcelImportResultDto tmp = new ExcelImportResultDto();
                importSheet(companyId, userId, d, sheet, dryRun, sr.getErrors(), tmp.getPreview(), tmp);
                sr.setTotalRows(tmp.getImportedCount() + tmp.getFailedCount());
                sr.setImported(tmp.getImportedCount());
                sr.setFailed(tmp.getFailedCount());
                result.setTotalImported(result.getTotalImported() + tmp.getImportedCount());
                result.setTotalFailed(result.getTotalFailed() + tmp.getFailedCount());
                result.getSheets().add(sr);
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Excel dosyası okunamadı: " + e.getMessage());
        }
        return result;
    }

    // ============================================================ ortak sheet işleme

    private void importSheet(Long companyId, Long userId, ExcelEntityDescriptor d, Sheet sheet, boolean dryRun,
            List<ExcelImportResultDto.RowError> errors, List<Map<String, String>> preview, ExcelImportResultDto counters) {
        DataFormatter fmt = new DataFormatter();
        Row headerRow = sheet.getRow(sheet.getFirstRowNum());
        if (headerRow == null) {
            return;
        }
        // başlık metni -> sütun index
        Map<String, Integer> colIndex = new LinkedHashMap<>();
        for (Cell cell : headerRow) {
            String h = norm(fmt.formatCellValue(cell));
            if (!h.isEmpty()) {
                colIndex.putIfAbsent(h, cell.getColumnIndex());
            }
        }
        int imported = 0;
        int failed = 0;
        for (int r = headerRow.getRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || isBlank(row, fmt)) {
                continue;
            }
            int excelRow = r + 1;
            Map<String, String> data = new LinkedHashMap<>();
            for (ExcelColumn col : d.columns()) {
                Integer idx = colIndex.get(norm(col.header()));
                data.put(col.header(), idx == null ? "" : fmt.formatCellValue(row.getCell(idx)).trim());
            }
            // zorunlu alan kontrolü
            String missing = null;
            for (ExcelColumn col : d.columns()) {
                if (col.required() && data.getOrDefault(col.header(), "").isBlank()) {
                    missing = col.header();
                    break;
                }
            }
            if (missing != null) {
                errors.add(new ExcelImportResultDto.RowError(excelRow, "Zorunlu alan boş: " + missing));
                failed++;
                continue;
            }
            if (dryRun) {
                preview.add(data);
                imported++;
                continue;
            }
            try {
                d.importRow(companyId, userId, data);
                imported++;
            } catch (RuntimeException ex) {
                errors.add(new ExcelImportResultDto.RowError(excelRow, rootMessage(ex)));
                failed++;
            }
        }
        counters.setImportedCount(counters.getImportedCount() + imported);
        counters.setFailedCount(counters.getFailedCount() + failed);
    }

    // ============================================================ POI yardımcıları

    private List<String> headerList(ExcelEntityDescriptor d) {
        List<String> h = new ArrayList<>();
        for (ExcelColumn c : d.columns()) {
            h.add(c.header());
        }
        return h;
    }

    private void writeHeader(Workbook wb, Sheet sheet, ExcelEntityDescriptor d, boolean markRequired) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        Row h = sheet.createRow(0);
        List<ExcelColumn> cols = d.columns();
        for (int i = 0; i < cols.size(); i++) {
            Cell c = h.createCell(i);
            c.setCellValue(cols.get(i).header() + (markRequired && cols.get(i).required() ? " *" : ""));
            c.setCellStyle(style);
        }
    }

    private void autoSize(Sheet sheet, int cols) {
        for (int i = 0; i < cols; i++) {
            try {
                sheet.autoSizeColumn(i);
                int w = sheet.getColumnWidth(i);
                sheet.setColumnWidth(i, Math.min(Math.max(w + 512, 2600), 12000));
            } catch (RuntimeException ignored) {
                // headless font metrikleri yoksa autoSize atılır
            }
        }
    }

    private Sheet findSheet(Workbook wb, String name) {
        String target = norm(name);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            if (norm(wb.getSheetName(i)).equals(target)) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private boolean isBlank(Row row, DataFormatter fmt) {
        for (Cell c : row) {
            if (!fmt.formatCellValue(c).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String norm(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().toLowerCase(Locale.forLanguageTag("tr")).replaceAll("\\s+", " ").replace(" *", "");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String safeSheetName(String name) {
        String n = name.replaceAll("[\\\\/*?:\\[\\]]", "-");
        return n.length() > 31 ? n.substring(0, 31) : n;
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        String m = cur.getMessage();
        return (m == null || m.isBlank()) ? cur.getClass().getSimpleName() : m;
    }
}
