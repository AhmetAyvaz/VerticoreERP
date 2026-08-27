package com.serp.web.dto;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class AuditLogDto {
    private Long id;
    private String severity;
    private String eventType;
    private String message;
    private String relatedEntity;
    private Long relatedId;
    private Long createdBy;
    private String createdByUsername;
    private LocalDateTime createdAt;
    private String ipAddress;
    private String userAgent;
    private String actionType;
    private String module;
    private String page;
    private String entityBefore;
    private String entityAfter;
}
