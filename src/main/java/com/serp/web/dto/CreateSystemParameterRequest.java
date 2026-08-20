package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreateSystemParameterRequest {
    private String paramKey;
    private String description;
    private String dataType;
    private String value;
}
