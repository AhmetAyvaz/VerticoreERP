package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PartyCommunicationChannel entity (master prompt bölüm 7). */
@Getter
@Setter
@NoArgsConstructor
public class PartyCommunicationChannelDto {
    private Long id;
    private String contactType;
    private String email;
    private String phone;
    private String phoneExtension;
    private Boolean isDefault;
}
