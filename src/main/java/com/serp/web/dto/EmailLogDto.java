package com.serp.web.dto;

import java.time.LocalDateTime;

/** bkz. PROGRESS madde 125 bölüm 3 - Mail Gönderim Logları (Tab 3). */
public record EmailLogDto(
        Long id,
        LocalDateTime sentAt,
        String toEmail,
        String templateKey,
        String subject,
        String documentNumber,
        String status,
        String errorMessage) {}
