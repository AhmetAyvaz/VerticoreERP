package com.serp.web;

import com.serp.domain.order.PurchaseOrderAttachment;
import com.serp.repository.PurchaseOrderAttachmentRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * bkz. PROGRESS madde 157 - Satın Alma Siparişi ek dosyaları ({@link com.serp.service.EmployeeDocumentService}
 * deseni; yerel disk {@code {serp.uploads.base-path}/purchase-orders/{orderId}/}, UUID dosya adı).
 * bkz. [[isolated-backend-uploads-path-risk]] - kök CWD'ye bağlı.
 */
@RestController
@RequestMapping("/api/purchases/orders")
public class PurchaseOrderAttachmentController {

    private final PurchaseOrderAttachmentRepository attachmentRepository;
    private final PurchaseOrderRepository orderRepository;
    private final Path uploadRoot;

    public PurchaseOrderAttachmentController(PurchaseOrderAttachmentRepository attachmentRepository,
            PurchaseOrderRepository orderRepository,
            @Value("${serp.uploads.base-path:uploads}") String uploadsBasePath) {
        this.attachmentRepository = attachmentRepository;
        this.orderRepository = orderRepository;
        this.uploadRoot = Paths.get(uploadsBasePath, "purchase-orders");
    }

    private void assertOwnedOrder(Long orderId) {
        Long companyId = CurrentUser.get().companyId();
        orderRepository.findByIdAndCompanyIdAndIsDeletedFalse(orderId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Satın alma siparişi bulunamadı: " + orderId));
    }

    @GetMapping("/{orderId}/attachments")
    public List<AttachmentDto> list(@PathVariable Long orderId) {
        assertOwnedOrder(orderId);
        return attachmentRepository.findByPurchaseOrderIdOrderByIdAsc(orderId).stream()
                .map(a -> new AttachmentDto(a.getId(), a.getFileName(), a.getContentType(), a.getSizeBytes(),
                        a.getUploadedAt()))
                .toList();
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.SystemParameterService systemParameterService;

    @PostMapping("/{orderId}/attachments")
    @Transactional
    public AttachmentDto upload(@PathVariable Long orderId, @RequestParam("file") MultipartFile file) {
        assertOwnedOrder(orderId);
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleViolationException("Yüklenecek dosya seçilmedi.");
        }
        try {
            Path dir = uploadRoot.resolve(String.valueOf(orderId));
            Files.createDirectories(dir);
            String original = file.getOriginalFilename() == null ? "dosya" : file.getOriginalFilename();
            String ext = com.serp.service.UploadSafety.checkedExtension(original, file.getSize(),
                    systemParameterService.getInteger(com.serp.security.CurrentUser.get().companyId(), "SYS_UPLOAD_MAX_MB", 10),
                    systemParameterService.getString(com.serp.security.CurrentUser.get().companyId(), "SYS_UPLOAD_ALLOWED_EXTENSIONS", com.serp.service.UploadSafety.DEFAULT_ALLOWED));
            Path target = dir.resolve(UUID.randomUUID() + ext);
            file.transferTo(target);

            PurchaseOrderAttachment a = new PurchaseOrderAttachment();
            a.setCompanyId(CurrentUser.get().companyId());
            a.setPurchaseOrderId(orderId);
            a.setFileName(original);
            a.setStoredPath(target.toString());
            a.setContentType(file.getContentType());
            a.setSizeBytes(file.getSize());
            a.setUploadedBy(CurrentUser.get().userId());
            a.setUploadedAt(LocalDateTime.now());
            a = attachmentRepository.save(a);
            return new AttachmentDto(a.getId(), a.getFileName(), a.getContentType(), a.getSizeBytes(), a.getUploadedAt());
        } catch (IOException e) {
            throw new BusinessRuleViolationException("Dosya yüklenemedi: " + e.getMessage());
        }
    }

    @GetMapping("/attachments/{attachmentId}/download")
    public ResponseEntity<Resource> download(@PathVariable Long attachmentId) throws IOException {
        PurchaseOrderAttachment a = attachmentRepository.findById(attachmentId)
                .filter(x -> CurrentUser.get().companyId().equals(x.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Ek dosya bulunamadı."));
        Path path = Paths.get(a.getStoredPath());
        if (!Files.exists(path)) {
            throw new BusinessRuleViolationException("Dosya diskte bulunamadı.");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + a.getFileName() + "\"")
                .contentType(a.getContentType() != null
                        ? MediaType.parseMediaType(a.getContentType()) : MediaType.APPLICATION_OCTET_STREAM)
                .body(new InputStreamResource(Files.newInputStream(path)));
    }

    @DeleteMapping("/attachments/{attachmentId}")
    @Transactional
    public void delete(@PathVariable Long attachmentId) {
        PurchaseOrderAttachment a = attachmentRepository.findById(attachmentId)
                .filter(x -> CurrentUser.get().companyId().equals(x.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Ek dosya bulunamadı."));
        try {
            Files.deleteIfExists(Paths.get(a.getStoredPath()));
        } catch (IOException ignored) {
            // metadata yine de silinir (EmployeeDocumentService deseni).
        }
        attachmentRepository.delete(a);
    }

    public record AttachmentDto(Long id, String fileName, String contentType, Long sizeBytes, LocalDateTime uploadedAt) {}
}
