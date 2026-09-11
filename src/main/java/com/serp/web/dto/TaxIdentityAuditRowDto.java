package com.serp.web.dto;

/**
 * bkz. GIB_GONDERIM_DENETIM_RAPORU.md BULGA-4 - {@link com.serp.service.DataQualityAuditService}
 * ile üretilen tek seferlik VKN/TCKN sağlama denetimi satırı.
 */
public class TaxIdentityAuditRowDto {

    private String partyType;
    private Long partyId;
    private String companyName;
    private String taxNumber;
    private String reason;

    public TaxIdentityAuditRowDto() {}

    public TaxIdentityAuditRowDto(String partyType, Long partyId, String companyName, String taxNumber, String reason) {
        this.partyType = partyType;
        this.partyId = partyId;
        this.companyName = companyName;
        this.taxNumber = taxNumber;
        this.reason = reason;
    }

    public String getPartyType() {
        return partyType;
    }

    public void setPartyType(String partyType) {
        this.partyType = partyType;
    }

    public Long getPartyId() {
        return partyId;
    }

    public void setPartyId(Long partyId) {
        this.partyId = partyId;
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = companyName;
    }

    public String getTaxNumber() {
        return taxNumber;
    }

    public void setTaxNumber(String taxNumber) {
        this.taxNumber = taxNumber;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
