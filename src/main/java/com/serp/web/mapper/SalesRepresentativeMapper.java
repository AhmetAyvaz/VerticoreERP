package com.serp.web.mapper;

import com.serp.domain.sales.SalesRepresentative;
import com.serp.web.dto.SalesRepresentativeDto;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 117 - SalesRepresentative entity → DTO. */
@Component
public class SalesRepresentativeMapper {

    public SalesRepresentativeDto toDto(SalesRepresentative r) {
        SalesRepresentativeDto d = new SalesRepresentativeDto();
        d.setId(r.getId());
        d.setCode(r.getCode());
        d.setFirstName(r.getFirstName());
        d.setLastName(r.getLastName());
        d.setFullName(fullName(r));
        d.setNationalId(r.getNationalId());
        d.setEmploymentType(r.getEmploymentType() == null ? null : r.getEmploymentType().name());
        d.setPhone(r.getPhone());
        d.setEmail(r.getEmail());
        d.setRegion(r.getRegion());
        d.setCommissionRate(r.getCommissionRate());
        d.setIsActive(r.getIsActive());
        return d;
    }

    public static String fullName(SalesRepresentative r) {
        String first = r.getFirstName() == null ? "" : r.getFirstName().trim();
        String last = r.getLastName() == null ? "" : r.getLastName().trim();
        return (first + " " + last).trim();
    }
}
