package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PartyAddress entity (PROGRESS.md madde 34). */
@Getter
@Setter
@NoArgsConstructor
public class PartyAddressDto {
    private Long id;
    private String partyType;
    private Long partyId;
    private String title;
    private String addressType;
    private String country;
    private String city;
    private String district;
    private String neighborhood;
    private String fullAddress;
    private String postalCode;
    private Boolean isDefault;
}
