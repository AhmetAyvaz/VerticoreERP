package com.serp.repository;

import com.serp.domain.parameter.FieldDefinition;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FieldDefinitionRepository extends JpaRepository<FieldDefinition, Long> {

    List<FieldDefinition> findByCompanyIdAndScreenKeyInAndIsDeletedFalseOrderByScreenKeyAscDisplayOrderAsc(
            Long companyId, Collection<String> screenKeys);

    List<FieldDefinition> findByCompanyIdAndScreenKeyAndIsDeletedFalseOrderByDisplayOrderAsc(Long companyId, String screenKey);

    Optional<FieldDefinition> findByCompanyIdAndScreenKeyAndFieldKeyAndIsDeletedFalse(Long companyId, String screenKey, String fieldKey);

    Optional<FieldDefinition> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
}
