package com.serp.web.dto;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 125 bölüm 3 - Template Studio. */
@Getter
@Setter
@NoArgsConstructor
public class EmailTemplateDto {
    private Long id;
    private String templateKey;
    private String subject;
    private String bodyHtml;
    private Boolean isActive;
    private LocalDateTime updatedAt;
}
