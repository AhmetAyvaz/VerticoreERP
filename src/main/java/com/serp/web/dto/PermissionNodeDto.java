package com.serp.web.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PermissionNodeDto {
    private Long id;
    private Long parentId;
    private String level;
    private String key;
    private String label;
    private String module;
    private Integer sortOrder;
}
