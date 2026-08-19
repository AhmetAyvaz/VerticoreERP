package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class UserDto {
    private Long id;
    private Long companyId;
    private String username;
    private String fullName;
    private String role;
    private String password;
    private Boolean isActive;
}
