package com.serp.service;

import com.serp.domain.hr.EmployeeDocument;
import com.serp.domain.hr.EmployeeDocumentType;
import com.serp.repository.EmployeeDocumentRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.A - "Sözleşme & Dosya
 * Yükleme": Ehliyet, Kimlik Fotokopisi ve İş Sözleşmesi. Bu projede henüz bir bulut depolama
 * entegrasyonu (S3 vb.) YOK (grep ile doğrulandı - hiçbir serviste {@code MultipartFile}
 * kalıcı olarak saklanmıyor) - bilinçli kapsam kararı: dosyalar YEREL DİSKTE (proje kökü
 * altında {@code uploads/hr/employees/{employeeId}/}), rastgele UUID dosya adıyla (orijinal
 * ad çakışmasını/path traversal riskini önlemek için) saklanır, metadata bu tabloya yazılır.
 */
@Service
public class EmployeeDocumentService {

    /** bkz. PROGRESS madde 131 (test.md CODE-08) - yükleme kök dizini CWD'ye bağlı sabit yerine
     * konfigüre edilebilir (izole test/çoklu-instance ortamları için); varsayılan eski davranış. */
    private final Path uploadRoot;

    private final EmployeeDocumentRepository employeeDocumentRepository;
    private final com.serp.repository.EmployeeRepository employeeRepository;

    public EmployeeDocumentService(
            EmployeeDocumentRepository employeeDocumentRepository,
            com.serp.repository.EmployeeRepository employeeRepository,
            @Value("${serp.uploads.base-path:uploads}") String uploadsBasePath) {
        this.employeeDocumentRepository = employeeDocumentRepository;
        this.employeeRepository = employeeRepository;
        this.uploadRoot = Paths.get(uploadsBasePath, "hr", "employees");
    }

    /** Personel kaydı oturumdaki şirkete ait değilse "bulunamadı" (başka şirketin belgelerine erişim yok). */
    private void requireOwnEmployee(Long employeeId) {
        employeeRepository.findById(employeeId)
                .filter(e -> com.serp.security.TenantGuard.sameCompany(e.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + employeeId));
    }

    @org.springframework.beans.factory.annotation.Autowired
    private SystemParameterService systemParameterService;

    public List<EmployeeDocument> list(Long employeeId) {
        requireOwnEmployee(employeeId);
        return employeeDocumentRepository.findByEmployeeId(employeeId);
    }

    @Transactional
    public EmployeeDocument upload(Long employeeId, EmployeeDocumentType docType, MultipartFile file) {
        requireOwnEmployee(employeeId);
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleViolationException("Yüklenecek dosya seçilmedi");
        }
        try {
            Path dir = uploadRoot.resolve(String.valueOf(employeeId));
            Files.createDirectories(dir);
            String originalName = file.getOriginalFilename() == null ? "dosya" : file.getOriginalFilename();
            String extension = UploadSafety.checkedExtension(originalName, file.getSize(),
                    systemParameterService.getInteger(com.serp.security.CurrentUser.get().companyId(), "SYS_UPLOAD_MAX_MB", 10),
                    systemParameterService.getString(com.serp.security.CurrentUser.get().companyId(), "SYS_UPLOAD_ALLOWED_EXTENSIONS", UploadSafety.DEFAULT_ALLOWED));
            String storedFileName = UUID.randomUUID() + extension;
            Path target = dir.resolve(storedFileName);
            file.transferTo(target);

            EmployeeDocument document = new EmployeeDocument();
            document.setEmployeeId(employeeId);
            document.setDocType(docType);
            document.setFileName(originalName);
            document.setStoredPath(target.toString());
            document.setContentType(file.getContentType());
            document.setFileSize(file.getSize());
            document.setUploadedAt(LocalDateTime.now());
            return employeeDocumentRepository.save(document);
        } catch (IOException e) {
            throw new BusinessRuleViolationException("Dosya yüklenemedi: " + e.getMessage());
        }
    }

    public EmployeeDocument get(Long documentId) {
        EmployeeDocument document = employeeDocumentRepository.findById(documentId).orElseThrow(() -> new IllegalArgumentException("Dosya bulunamadı: id=" + documentId));
        requireOwnEmployee(document.getEmployeeId());
        return document;
    }

    public InputStream openStream(EmployeeDocument document) {
        try {
            return Files.newInputStream(Paths.get(document.getStoredPath()));
        } catch (IOException e) {
            throw new IllegalArgumentException("Dosya diskte bulunamadı: " + document.getStoredPath());
        }
    }

    @Transactional
    public void delete(Long documentId) {
        EmployeeDocument document = get(documentId);
        try {
            Files.deleteIfExists(Paths.get(document.getStoredPath()));
        } catch (IOException e) {
            // bkz. sınıf yorumu - disk temizleme başarısız olsa bile metadata kaydı silinir
            // (kullanıcı için "dosya kayboldu" durumu yerine tutarlı liste davranışı tercih
            // edilir - artık dosyaların diskte kalması Faz 2 kapsamındaki bir temizlik görevi).
        }
        employeeDocumentRepository.deleteById(documentId);
    }
}
