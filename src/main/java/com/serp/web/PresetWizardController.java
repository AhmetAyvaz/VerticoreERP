package com.serp.web;

import com.serp.domain.parameter.SectorPreset;
import com.serp.security.CurrentUser;
import com.serp.service.PresetWizardService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. serp-spec.md SS10.1 (Sektorel Profil Secim Sayfasi - /settings/preset-wizard). */
@RestController
@RequestMapping("/api/settings/preset-wizard")
public class PresetWizardController {

    private final PresetWizardService presetWizardService;

    public PresetWizardController(PresetWizardService presetWizardService) {
        this.presetWizardService = presetWizardService;
    }

    @PostMapping
    public void apply(@RequestParam SectorPreset preset) {
        presetWizardService.applyPreset(CurrentUser.get().companyId(), preset);
    }
}
