package com.serp.web;

import com.serp.domain.hr.EmployeeDocument;
import com.serp.domain.hr.EmployeeDocumentType;
import com.serp.service.EmployeeDocumentService;
import com.serp.web.dto.hr.EmployeeDocumentDto;
import java.io.InputStream;
import java.util.List;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.A - "Sözleşme & Dosya
 * Yükleme" (Personel detay modalındaki Attachment List). */
@RestController
@RequestMapping("/api/hr")
public class EmployeeDocumentController {

    private final EmployeeDocumentService employeeDocumentService;

    public EmployeeDocumentController(EmployeeDocumentService employeeDocumentService) {
        this.employeeDocumentService = employeeDocumentService;
    }

    @GetMapping("/employees/{employeeId}/documents")
    public List<EmployeeDocumentDto> list(@PathVariable Long employeeId) {
        return employeeDocumentService.list(employeeId).stream().map(this::toDto).toList();
    }

    @PostMapping(value = "/employees/{employeeId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public EmployeeDocumentDto upload(
            @PathVariable Long employeeId, @RequestParam("docType") String docType, @RequestParam("file") MultipartFile file) {
        EmployeeDocument document = employeeDocumentService.upload(employeeId, EmployeeDocumentType.valueOf(docType), file);
        return toDto(document);
    }

    /** bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
     * bölüm 3 (madde 86) - "Önizleme" (Preview) aksiyonu: `inline=true` gönderilirse tarayıcı
     * desteklenen türleri (PDF/görsel) YENİ sekmede DOĞRUDAN render eder (`Content-Disposition:
     * inline`); varsayılan (parametre yoksa) davranış DEĞİŞMEDİ - "İndir" (Download) hâlâ
     * `attachment` ile zorunlu indirmeyi tetikler. */
    @GetMapping("/documents/{id}/download")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean inline) {
        EmployeeDocument document = employeeDocumentService.get(id);
        InputStream stream = employeeDocumentService.openStream(document);
        ContentDisposition disposition = inline
                ? ContentDisposition.inline().filename(document.getFileName()).build()
                : ContentDisposition.attachment().filename(document.getFileName()).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(document.getContentType() != null ? MediaType.parseMediaType(document.getContentType()) : MediaType.APPLICATION_OCTET_STREAM)
                .body(new InputStreamResource(stream));
    }

    @DeleteMapping("/documents/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        employeeDocumentService.delete(id);
        return ResponseEntity.noContent().build();
    }

    private EmployeeDocumentDto toDto(EmployeeDocument d) {
        EmployeeDocumentDto dto = new EmployeeDocumentDto();
        dto.setId(d.getId());
        dto.setEmployeeId(d.getEmployeeId());
        dto.setDocType(d.getDocType() == null ? null : d.getDocType().name());
        dto.setFileName(d.getFileName());
        dto.setContentType(d.getContentType());
        dto.setFileSize(d.getFileSize());
        dto.setUploadedAt(d.getUploadedAt());
        return dto;
    }
}
