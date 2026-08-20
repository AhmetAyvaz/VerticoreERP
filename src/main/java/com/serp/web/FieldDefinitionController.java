package com.serp.web;

import com.serp.domain.parameter.FieldDefinition;
import com.serp.domain.parameter.FieldScope;
import com.serp.domain.parameter.FieldType;
import com.serp.domain.parameter.ScreenRegistry;
import com.serp.repository.FieldDefinitionRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.CreateFieldDefinitionRequest;
import com.serp.web.dto.FieldDefinitionDto;
import com.serp.web.dto.FieldDefinitionMapper;
import com.serp.web.dto.UpdateFieldDefinitionRequest;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. serp-spec.md SS0.1/SS1/SS4/SS4.1/SS4.2/SS13 - Kurulum ekranlarindaki
 * "Alan Ayarlari" bolumunun CRUD uc noktasi. screen_key ile filtrelenebilir
 * (dogrudan tek ekran) ya da module ile (bir modulun tum ekranlari, bkz.
 * ScreenRegistry) - Kurulum ekranindaki "Ekran" dropdown'u module bazli
 * yuklenip istemci tarafinda filtrelenir.
 */
@RestController
@RequestMapping("/api/field-definitions")
public class FieldDefinitionController {

    private final FieldDefinitionRepository fieldDefinitionRepository;

    public FieldDefinitionController(FieldDefinitionRepository fieldDefinitionRepository) {
        this.fieldDefinitionRepository = fieldDefinitionRepository;
    }

    @GetMapping
    public List<FieldDefinitionDto> list(
            @RequestParam(required = false) String module, @RequestParam(required = false) String screenKey) {
        Long companyId = CurrentUser.get().companyId();
        if (screenKey != null) {
            return fieldDefinitionRepository
                    .findByCompanyIdAndScreenKeyAndIsDeletedFalseOrderByDisplayOrderAsc(companyId, screenKey)
                    .stream()
                    .map(FieldDefinitionMapper::toDto)
                    .toList();
        }
        if (module == null) {
            throw new IllegalArgumentException("module ya da screenKey parametresi zorunlu");
        }
        List<String> screenKeys = ScreenRegistry.screenKeysForModule(module);
        return fieldDefinitionRepository
                .findByCompanyIdAndScreenKeyInAndIsDeletedFalseOrderByScreenKeyAscDisplayOrderAsc(companyId, screenKeys)
                .stream()
                .map(FieldDefinitionMapper::toDto)
                .toList();
    }

    @PostMapping
    public ResponseEntity<FieldDefinitionDto> create(@RequestBody CreateFieldDefinitionRequest req) {
        Long companyId = CurrentUser.get().companyId();

        ScreenRegistry.ScreenInfo screen = ScreenRegistry.byKey(req.getScreenKey())
                .orElseThrow(() -> new IllegalArgumentException("Gecersiz ekran: " + req.getScreenKey()));

        String fieldLabel = req.getFieldLabel() == null ? "" : req.getFieldLabel().trim();
        if (fieldLabel.isBlank()) {
            throw new IllegalArgumentException("Alan adi bos olamaz");
        }
        String fieldKey = slugify(fieldLabel);

        if (fieldDefinitionRepository
                .findByCompanyIdAndScreenKeyAndFieldKeyAndIsDeletedFalse(companyId, screen.screenKey(), fieldKey)
                .isPresent()) {
            throw new IllegalStateException("Bu ekranda ayni adli bir alan zaten var: " + fieldLabel);
        }

        FieldScope scope;
        FieldType type;
        try {
            scope = FieldScope.valueOf(req.getFieldScope());
            type = FieldType.valueOf(req.getFieldType());
        } catch (Exception e) {
            throw new IllegalArgumentException("Gecersiz kapsam/tip");
        }

        FieldDefinition field = new FieldDefinition();
        field.setCompanyId(companyId);
        field.setScreenKey(screen.screenKey());
        field.setScreenLabel(screen.screenLabel());
        field.setFieldKey(fieldKey);
        field.setFieldLabel(fieldLabel);
        field.setDescription(req.getDescription());
        field.setFieldScope(scope);
        field.setFieldType(type);
        field.setDropdownOptions(type == FieldType.DROPDOWN ? req.getDropdownOptions() : null);
        field.setIsActive(req.getIsActive() == null || req.getIsActive());
        field.setIsRequired(Boolean.TRUE.equals(req.getIsRequired()));
        field.setMinValue(req.getMinValue());
        field.setMaxValue(req.getMaxValue());
        field.setExactLength(req.getExactLength());
        field.setFormatPattern(req.getFormatPattern());
        field.setShowInReport(req.getShowInReport() == null || req.getShowInReport());
        field.setIsDeleted(false);
        field.setCreatedBy(CurrentUser.get().userId());
        field.setCreatedAt(LocalDateTime.now());
        field.setUpdatedAt(LocalDateTime.now());

        return ResponseEntity.status(HttpStatus.CREATED).body(FieldDefinitionMapper.toDto(fieldDefinitionRepository.save(field)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<FieldDefinitionDto> update(@PathVariable Long id, @RequestBody UpdateFieldDefinitionRequest req) {
        Long companyId = CurrentUser.get().companyId();
        return fieldDefinitionRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(field -> {
                    field.setDescription(req.getDescription());
                    if (field.getFieldType() == FieldType.DROPDOWN) {
                        field.setDropdownOptions(req.getDropdownOptions());
                    }
                    if (req.getIsActive() != null) {
                        if (Boolean.TRUE.equals(field.getIsLocked()) && !req.getIsActive().equals(field.getIsActive())) {
                            throw new IllegalStateException(
                                    field.getFieldLabel() + " sistem tarafindan kilitlenmis, Aktif durumu degistirilemez");
                        }
                        field.setIsActive(req.getIsActive());
                    }
                    if (req.getIsRequired() != null) field.setIsRequired(req.getIsRequired());
                    field.setMinValue(req.getMinValue());
                    field.setMaxValue(req.getMaxValue());
                    field.setExactLength(req.getExactLength());
                    field.setFormatPattern(req.getFormatPattern());
                    if (req.getShowInReport() != null) field.setShowInReport(req.getShowInReport());
                    field.setUpdatedAt(LocalDateTime.now());
                    return ResponseEntity.ok(FieldDefinitionMapper.toDto(fieldDefinitionRepository.save(field)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private String slugify(String label) {
        String normalized = label
                .toLowerCase()
                .replace('ı', 'i')
                .replace('ş', 's')
                .replace('ğ', 'g')
                .replace('ü', 'u')
                .replace('ö', 'o')
                .replace('ç', 'c');
        String slug = normalized.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return slug.isBlank() ? "alan" : slug;
    }
}
