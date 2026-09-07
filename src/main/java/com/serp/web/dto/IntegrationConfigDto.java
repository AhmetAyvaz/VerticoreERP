package com.serp.web.dto;

import java.time.LocalDateTime;
import java.util.Map;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "Integration Hub" talimatı - entegrasyon yapılandırması DTO'su. {@code values} birleşik
 * alan haritası; sır alanları {@code ***} ile maskelenir (mevcut değer varsa) veya boş gelir.
 */
@Getter
@Setter
@NoArgsConstructor
public class IntegrationConfigDto {
    private Long id;
    private String category;
    private String providerCode;
    private String providerDisplayName;
    private String name;
    private boolean active;
    private boolean testMode;
    private boolean wired;
    /** credentials + settings birleşik; sırlar maskeli. */
    private Map<String, String> values;
    private LocalDateTime lastHealthCheckAt;
    private String lastHealthStatus;
    private Long version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
