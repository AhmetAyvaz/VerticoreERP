package com.serp.service;

import com.serp.domain.notification.EmailTemplate;
import com.serp.repository.CompanyRepository;
import com.serp.repository.EmailLogRepository;
import com.serp.repository.EmailTemplateRepository;
import com.serp.web.dto.EmailLogDto;
import com.serp.web.dto.EmailOrchestratorStatsDto;
import com.serp.web.dto.EmailTemplateDto;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 125 bölüm 3 - "Email Orchestrator & Template Studio".
 * {@link #render} kayıtlı+aktif şablon varsa onu {@code {{degisken}}} ikamesiyle döndürür;
 * yoksa {@code null} döner ve çağıran koddaki sabit HTML'e düşer (geriye dönük uyum).
 */
@Service
public class EmailTemplateService {

    private final EmailTemplateRepository templateRepository;
    private final EmailLogRepository logRepository;
    private final EmailService emailService;
    private final CompanyRepository companyRepository;

    public EmailTemplateService(
            EmailTemplateRepository templateRepository,
            EmailLogRepository logRepository,
            EmailService emailService,
            CompanyRepository companyRepository) {
        this.templateRepository = templateRepository;
        this.logRepository = logRepository;
        this.emailService = emailService;
        this.companyRepository = companyRepository;
    }

    public List<EmailTemplateDto> list(Long companyId) {
        return templateRepository.findByCompanyIdOrderByTemplateKeyAsc(companyId).stream().map(this::toDto).toList();
    }

    public EmailTemplateDto get(Long companyId, String key) {
        return templateRepository
                .findByCompanyIdAndTemplateKey(companyId, key)
                .map(this::toDto)
                .orElseThrow(() -> new IllegalArgumentException("E-posta şablonu bulunamadı: " + key));
    }

    @Transactional
    public EmailTemplateDto upsert(Long companyId, Long userId, String key, EmailTemplateDto req) {
        EmailTemplate t = templateRepository
                .findByCompanyIdAndTemplateKey(companyId, key)
                .orElseGet(() -> {
                    EmailTemplate n = new EmailTemplate();
                    n.setCompanyId(companyId);
                    n.setTemplateKey(key);
                    return n;
                });
        if (req.getSubject() != null && !req.getSubject().isBlank()) {
            t.setSubject(req.getSubject().trim());
        }
        if (req.getBodyHtml() != null) {
            t.setBodyHtml(req.getBodyHtml());
        }
        if (req.getIsActive() != null) {
            t.setIsActive(req.getIsActive());
        }
        if (t.getSubject() == null || t.getBodyHtml() == null) {
            throw new BusinessRuleViolationException("Konu ve içerik zorunludur.");
        }
        t.setUpdatedAt(LocalDateTime.now());
        t.setUpdatedBy(userId);
        return toDto(templateRepository.save(t));
    }

    public List<EmailLogDto> logs(Long companyId, int limit) {
        return logRepository
                .findByCompanyIdOrderBySentAtDesc(companyId, PageRequest.of(0, Math.min(Math.max(limit, 1), 500)))
                .stream()
                .map(l -> new EmailLogDto(
                        l.getId(), l.getSentAt(), l.getToEmail(), l.getTemplateKey(), l.getSubject(),
                        l.getDocumentNumber(), l.getStatus(), l.getErrorMessage()))
                .toList();
    }

    public EmailOrchestratorStatsDto stats(Long companyId) {
        EmailService.SmtpConfig cfg = emailService.readConfig(companyId);
        EmailService.SendResult conn = cfg.isConfigured()
                ? emailService.testConnection(companyId)
                : new EmailService.SendResult(false, "Yapılandırılmadı");
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        return new EmailOrchestratorStatsDto(
                cfg.isConfigured(),
                conn.success(),
                conn.errorMessage() == null ? "OK" : conn.errorMessage(),
                logRepository.countByCompanyIdAndStatusAndSentAtAfter(companyId, "SUCCESS", monthStart),
                logRepository.countByCompanyIdAndStatusAndSentAtAfter(companyId, "FAILED", monthStart),
                templateRepository.countByCompanyIdAndIsActiveTrue(companyId));
    }

    /**
     * bkz. PROGRESS madde 125 bölüm 3 - kayıtlı+aktif şablonu {{degisken}} ikamesiyle çözer.
     * Şablon yoksa/pasifse {@code null} döner (çağıran sabit HTML'e düşer).
     */
    public Rendered render(Long companyId, String key, Map<String, String> vars) {
        EmailTemplate t = templateRepository.findByCompanyIdAndTemplateKey(companyId, key).orElse(null);
        if (t == null || !Boolean.TRUE.equals(t.getIsActive())) {
            return null;
        }
        return new Rendered(substitute(t.getSubject(), vars), substitute(t.getBodyHtml(), vars));
    }

    public String companyName(Long companyId) {
        return companyRepository.findById(companyId).map(c -> c.getName()).orElse("");
    }

    private static String substitute(String text, Map<String, String> vars) {
        if (text == null) {
            return null;
        }
        String out = text;
        for (Map.Entry<String, String> e : vars.entrySet()) {
            out = out.replace("{{" + e.getKey() + "}}", e.getValue() == null ? "" : e.getValue());
        }
        return out;
    }

    private EmailTemplateDto toDto(EmailTemplate t) {
        EmailTemplateDto dto = new EmailTemplateDto();
        dto.setId(t.getId());
        dto.setTemplateKey(t.getTemplateKey());
        dto.setSubject(t.getSubject());
        dto.setBodyHtml(t.getBodyHtml());
        dto.setIsActive(t.getIsActive());
        dto.setUpdatedAt(t.getUpdatedAt());
        return dto;
    }

    public record Rendered(String subject, String html) {}
}
