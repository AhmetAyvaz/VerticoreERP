package com.serp.web.dto;

import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PostingRuleDto {
    private Long id;
    private String name;
    private String eventType;
    private String conditionJson;
    private Integer priority;
    private Boolean isActive;
    private List<PostingRuleLineDto> lines;
}
