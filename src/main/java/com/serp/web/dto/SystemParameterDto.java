package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class SystemParameterDto {
    private Long id;
    private String paramKey;
    private String paramValue;
    private String dataType;
    private String module;
    private String description;
    private Boolean isActiveLogic;
    private String displayTitle;
    private String enumOptions;
    private String unitLabel;
    /** bkz. test.md SEC-01 - true ise paramValue gercek deger degil, maske ("********"). */
    private boolean secretMasked;
    /** bkz. test.md FP-01 - parametre kod katalogunda tanimli mi. */
    private boolean known;
    /** bkz. test.md FP-01 - katalogda en az bir tuketici sinif var mi (yoksa "baglanmamis"). */
    private boolean bound;
    /** Bu parametreyi okuyan sinif(lar) - "paket.Sinif" biciminde. */
    private java.util.List<String> consumedBy;
}
