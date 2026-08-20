package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PostingRuleLineDto {
    private String accountCode;
    private String side;
    private String amountBasis;
    private Integer lineOrder;
}
