package com.serp.web.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserSessionDto {
    private Long id;
    private String deviceLabel;
    private String ipAddress;
    private LocalDateTime createdAt;
    private LocalDateTime lastSeenAt;
    private boolean current;
}
