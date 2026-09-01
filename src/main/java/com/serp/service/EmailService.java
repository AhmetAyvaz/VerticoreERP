package com.serp.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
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
 * host/port/kullanıcı/şifre/TLS değerleriyle PROGRAMATİK OLARAK kurulur; Spring'in otomatik
 * yapılandırdığı tekil, uygulama-genelinde-sabit bir mail bean'i KULLANILMAZ (bu, çok-şirketli
 * bir gelecekte her şirketin KENDİ SMTP sunucusunu kullanabilmesini de doğal olarak sağlar).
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

    public EmailService(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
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
        return send(companyId, toEmail, subject, bodyHtml, null, null, null);
    }

    /**
     * bkz. PROGRESS madde 119 bölüm 6 - Teklif PDF'ini ek olarak gönderme. {@code attachment}
     * null ise düz (eksiz) HTML e-posta gönderilir.
     */
    public SendResult send(Long companyId, String toEmail, String subject, String bodyHtml,
            byte[] attachment, String attachmentName, String attachmentContentType) {
        SmtpConfig config = readConfig(companyId);
        if (!config.isConfigured()) {
            return SendResult.notConfigured();
        }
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
            return new SendResult(true, null);
        } catch (MailException | MessagingException | java.io.UnsupportedEncodingException e) {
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
        props.put("mail.smtp.starttls.enable", config.tlsEnabled());
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        return sender;
    }

    private static String detail(Exception e) {
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
    }
}
