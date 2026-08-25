package com.serp.web.dto.hr;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.A - "Sözleşme & Dosya
 * Yükleme". */
@Getter
@Setter
public class EmployeeDocumentDto {
    private Long id;
    private Long employeeId;
    private String docType;
    private String fileName;
    private String contentType;
    private Long fileSize;
    private LocalDateTime uploadedAt;
}
