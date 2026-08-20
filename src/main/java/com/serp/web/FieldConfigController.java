package com.serp.web;

import com.serp.repository.FieldDefinitionRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.FieldDefinitionDto;
import com.serp.web.dto.FieldDefinitionMapper;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md ilke #9 (parametre-tabanli menu gorunurlugu) ile ayni
 * desen (GET /api/config/menu) - gercek form/liste ekranlarinin bir
 * screen_key icin field_definitions kurallarini okumasi icin salt-okunur,
 * dar kapsamli config uc noktasi. Kurulum ekranindaki tam CRUD (Ekle/
 * Duzenle) FieldDefinitionController'da (/api/field-definitions) kalir;
 * bu ayrim /api/config/menu ile /api uc noktalari arasindaki ayni
 * "genel config okuma" / "yonetim CRUD'u" boluntusunu izler.
 */
@RestController
public class FieldConfigController {

    private final FieldDefinitionRepository fieldDefinitionRepository;

    public FieldConfigController(FieldDefinitionRepository fieldDefinitionRepository) {
        this.fieldDefinitionRepository = fieldDefinitionRepository;
    }

    @GetMapping("/api/config/fields")
    public List<FieldDefinitionDto> getFields(@RequestParam("screen_key") String screenKey) {
        Long companyId = CurrentUser.get().companyId();
        return fieldDefinitionRepository
                .findByCompanyIdAndScreenKeyAndIsDeletedFalseOrderByDisplayOrderAsc(companyId, screenKey)
                .stream()
                .map(FieldDefinitionMapper::toDto)
                .toList();
    }
}
