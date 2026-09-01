package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.excel.ExcelService;
import com.serp.web.dto.CompanySetupImportResultDto;
import com.serp.web.dto.ExcelImportResultDto;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. PROGRESS madde 120 bölüm 3/4 - generic Excel Import/Export/Şablon + çoklu-sheet Şirket
 * Kurulumu REST API. Kasıtlı olarak `/api/settings/**` altında: {@code RbacGuardInterceptor}
 * bu prefix'i `SYSTEM` modülüne map eder → GET (export/şablon) = SYSTEM VIEW, POST (import) =
 * SYSTEM EDIT (pratikte admin/yönetici). Generic bir `/api/excel/**` yolu hiçbir modüle map
 * olmaz ve RBAC'ı tamamen atlardı.
 */
@RestController
@RequestMapping("/api/settings/excel")
public class SettingsExcelController {

    private final ExcelService excelService;

    public SettingsExcelController(ExcelService excelService) {
        this.excelService = excelService;
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam String entity) {
        byte[] body = excelService.export(CurrentUser.get().companyId(), entity);
        return file(body, entity + "_Dışa_Aktarım.xlsx");
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> template(@RequestParam String entity) {
        byte[] body = excelService.template(entity);
        return file(body, entity + "_Şablon.xlsx");
    }

    @PostMapping("/import")
    public ExcelImportResultDto importOne(
            @RequestParam String entity,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @RequestParam("file") MultipartFile file) {
        var u = CurrentUser.get();
        try {
            return excelService.importOne(u.companyId(), u.userId(), entity, file.getInputStream(), dryRun);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dosya okunamadı: " + e.getMessage());
        }
    }

    @GetMapping("/company-setup-template")
    public ResponseEntity<byte[]> companySetupTemplate() {
        return file(excelService.companySetupTemplate(), "Şirket_Kurulum_Şablonu.xlsx");
    }

    @PostMapping("/company-setup-import")
    public CompanySetupImportResultDto companySetupImport(
            @RequestParam(defaultValue = "false") boolean dryRun,
            @RequestParam("file") MultipartFile file) {
        var u = CurrentUser.get();
        try {
            return excelService.importCompanySetup(u.companyId(), u.userId(), file.getInputStream(), dryRun);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dosya okunamadı: " + e.getMessage());
        }
    }

    private ResponseEntity<byte[]> file(byte[] body, String filename) {
        String encoded = java.net.URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + encoded + "\"; filename*=UTF-8''" + encoded)
                .contentType(MediaType.parseMediaType(excelService.xlsxMime()))
                .body(body);
    }
}
