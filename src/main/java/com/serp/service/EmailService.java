package com.serp.service;

import com.serp.domain.notification.EmailLog;
import com.serp.repository.EmailLogRepository;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDateTime;
import java.util.Properties;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * bkz. kullanıcının "PARAMETRİK SMTP E-MAİL VE SMS AYARLARI MODÜLÜ (KODA HİÇBİR ŞEY GÖMME)"
 * talimatı bölüm 3 - GERÇEK SMTP gönderimi. `application.yml`de {@code spring.mail.*} STATİK
 * yapılandırması KASITLI OLARAK YOKTUR (bkz. pom.xml yorumu) - {@link JavaMailSenderImpl} HER
 * gönderimde, o şirketin {@code system_parameters}'inde (V68 migration) o AN kayıtlı olan
 * host/port/kullanıcı/şifre/TLS değerleriyle PROGRAMATİK OLARAK kurulur.
 *
 * <p>bkz. PROGRESS madde 125 bölüm 3 - Timeout düzeltmesi: {@code connectiontimeout=10000},
 * {@code timeout=10000} (socket read - JavaMail'de ayrı "greeting timeout" yok, bu değer
 * karşılamayı da kapsar), {@code writetimeout=10000}; port 465 için {@code ssl.enable}
 * (implicit TLS), diğer portlarda {@code starttls}. Ayrıca her gönderim {@code email_logs}'a
 * yazılır ve {@link #testConnection} gerçek bir SMTP handshake'i dener.
 */
@Service
public class EmailService {

    public record SmtpConfig(String host, int port, String username, String password, boolean tlsEnabled, String fromName, String fromEmail) {
        public boolean isConfigured() {
            return host != null && !host.isBlank() && fromEmail != null && !fromEmail.isBlank();
        }
    }

    public record SendResult(boolean success, String errorMessage) {
        public static SendResult notConfigured() {
            return new SendResult(false, "SMTP ayarları yapılandırılmadı - Sistem > E-Mail (SMTP) Ayarları ekranından Host ve Gönderen E-Posta girin.");
        }
    }

    private final SystemParameterService systemParameterService;
    private final EmailLogRepository emailLogRepository;

    public EmailService(SystemParameterService systemParameterService, EmailLogRepository emailLogRepository) {
        this.systemParameterService = systemParameterService;
        this.emailLogRepository = emailLogRepository;
    }

    public SmtpConfig readConfig(Long companyId) {
        return new SmtpConfig(
                systemParameterService.getString(companyId, "SMTP_HOST", ""),
                systemParameterService.getInteger(companyId, "SMTP_PORT", 587),
                systemParameterService.getString(companyId, "SMTP_USERNAME", ""),
                systemParameterService.getString(companyId, "SMTP_PASSWORD", ""),
                systemParameterService.getBoolean(companyId, "SMTP_TLS_ENABLED", true),
                systemParameterService.getString(companyId, "SMTP_FROM_NAME", "VertiCore SERP"),
                systemParameterService.getString(companyId, "SMTP_FROM_EMAIL", ""));
    }

    public SendResult send(Long companyId, String toEmail, String subject, String bodyHtml) {
        return send(companyId, toEmail, subject, bodyHtml, null, null, null, null, null);
    }

    /** bkz. PROGRESS madde 119 bölüm 6 - PDF ekli gönderim. */
    public SendResult send(Long companyId, String toEmail, String subject, String bodyHtml,
            byte[] attachment, String attachmentName, String attachmentContentType) {
        return send(companyId, toEmail, subject, bodyHtml, attachment, attachmentName, attachmentContentType, null, null);
    }

    /**
     * bkz. PROGRESS madde 125 bölüm 3 - {@code templateKey}/{@code documentNumber} verilirse
     * {@code email_logs} kaydına da yazılır (Tab 3). Gönderim sonucu (başarılı/hata) her durumda
     * loglanır.
     */
    public SendResult send(Long companyId, String toEmail, String subject, String bodyHtml,
            byte[] attachment, String attachmentName, String attachmentContentType,
            String templateKey, String documentNumber) {
        SmtpConfig config = readConfig(companyId);
        if (!config.isConfigured()) {
            SendResult r = SendResult.notConfigured();
            writeLog(companyId, toEmail, templateKey, subject, documentNumber, r);
            return r;
        }
        SendResult result;
        try {
            JavaMailSenderImpl sender = buildSender(config);
            MimeMessage message = sender.createMimeMessage();
            boolean multipart = attachment != null && attachment.length > 0;
            MimeMessageHelper helper = new MimeMessageHelper(message, multipart, "UTF-8");
            helper.setFrom(config.fromEmail(), config.fromName());
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(bodyHtml, true);
            if (multipart) {
                String name = attachmentName == null || attachmentName.isBlank() ? "belge.pdf" : attachmentName;
                String ct = attachmentContentType == null || attachmentContentType.isBlank()
                        ? "application/pdf" : attachmentContentType;
                helper.addAttachment(name, new org.springframework.core.io.ByteArrayResource(attachment), ct);
            }
            sender.send(message);
            result = new SendResult(true, null);
        } catch (MailException | MessagingException | java.io.UnsupportedEncodingException e) {
            result = new SendResult(false, detail(e));
        }
        writeLog(companyId, toEmail, templateKey, subject, documentNumber, result);
        return result;
    }

    /** bkz. PROGRESS madde 125 bölüm 3 - "Bağlantıyı Test Et": GERÇEK SMTP handshake + auth denemesi. */
    public SendResult testConnection(Long companyId) {
        SmtpConfig config = readConfig(companyId);
        if (config.host() == null || config.host().isBlank()) {
            return new SendResult(false, "SMTP Host boş - önce Host/Port/Kullanıcı bilgilerini girin.");
        }
        try {
            buildSender(config).testConnection();
            return new SendResult(true, "Bağlantı ve kimlik doğrulama başarılı (" + config.host() + ":" + config.port() + ").");
        } catch (MessagingException e) {
            return new SendResult(false, detail(e));
        }
    }

    private JavaMailSenderImpl buildSender(SmtpConfig config) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(config.host());
        sender.setPort(config.port());
        sender.setUsername(config.username());
        sender.setPassword(config.password());
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", config.username() != null && !config.username().isBlank());
        // bkz. madde 125 bölüm 3 - port 465 = implicit SSL (STARTTLS DEĞİL); 587/25 = STARTTLS.
        if (config.port() == 465) {
            props.put("mail.smtp.ssl.enable", "true");
            props.put("mail.smtp.starttls.enable", "false");
        } else {
            props.put("mail.smtp.ssl.enable", "false");
            props.put("mail.smtp.starttls.enable", config.tlsEnabled());
        }
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        return sender;
    }

    private void writeLog(Long companyId, String toEmail, String templateKey, String subject,
            String documentNumber, SendResult result) {
        try {
            EmailLog log = new EmailLog();
            log.setCompanyId(companyId);
            log.setToEmail(toEmail == null ? "" : (toEmail.length() > 320 ? toEmail.substring(0, 320) : toEmail));
            log.setTemplateKey(templateKey);
            log.setSubject(subject == null ? null : (subject.length() > 500 ? subject.substring(0, 500) : subject));
            log.setDocumentNumber(documentNumber);
            log.setStatus(result.success() ? "SUCCESS" : "FAILED");
            log.setErrorMessage(result.errorMessage());
            log.setSentAt(LocalDateTime.now());
            emailLogRepository.save(log);
        } catch (RuntimeException ignored) {
            // loglama, asıl gönderim akışını ASLA bozmaz.
        }
    }

    private static String detail(Exception e) {
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
    }
}
