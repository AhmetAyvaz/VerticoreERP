package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PartyContact entity (GÖREV bölüm 4.A / madde 44). */
@Getter
@Setter
@NoArgsConstructor
public class PartyContactDto {
    private Long id;
    private String fullName;
    private String jobTitle;
    private String email;
    private String phone;
    private String phoneExtension;
    private Boolean isPrimary;
}
