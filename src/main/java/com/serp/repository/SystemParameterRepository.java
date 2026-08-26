package com.serp.repository;

import com.serp.domain.parameter.SystemParameter;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SystemParameterRepository extends JpaRepository<SystemParameter, Long> {

    Optional<SystemParameter> findByCompanyIdAndParamKey(Long companyId, String paramKey);

    List<SystemParameter> findByCompanyId(Long companyId);

    List<SystemParameter> findByCompanyIdAndModuleOrderByParamKey(Long companyId, String module);

    List<SystemParameter> findByCompanyIdOrderByModuleAscParamKeyAsc(Long companyId);
}
