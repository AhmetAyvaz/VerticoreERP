package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.serp.domain.parameter.SectorPreset;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PresetWizardServiceTest {

    @Mock
    private SystemParameterRepository systemParameterRepository;

    @Test
    void toptanciPresetEnablesOpenDeliveryNoteAndVanSalesButDisablesPos() {
        PresetWizardService service = new PresetWizardService(systemParameterRepository);
        when(systemParameterRepository.findByCompanyIdAndParamKey(any(), any())).thenReturn(Optional.empty());
        when(systemParameterRepository.save(any(SystemParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.applyPreset(1L, SectorPreset.TOPTANCI_DISTRIBUTOR);

        ArgumentCaptor<SystemParameter> captor = ArgumentCaptor.forClass(SystemParameter.class);
        verify(systemParameterRepository, org.mockito.Mockito.times(5)).save(captor.capture());

        assertThat(captor.getAllValues())
                .anySatisfy(p -> assertThat(p.getParamKey()).isEqualTo("POS_ENABLED"))
                .extracting(SystemParameter::getParamKey)
                .containsExactlyInAnyOrder(
                        "POS_ENABLED",
                        "SALES_OPEN_DELIVERY_NOTE_ENABLED",
                        "PURCH_OPEN_DELIVERY_NOTE_ENABLED",
                        "SALES_VAN_SALES_ENABLED",
                        "FIN_CHECK_NOTE_TRACKING_ENABLED");

        SystemParameter posParam = captor.getAllValues().stream()
                .filter(p -> "POS_ENABLED".equals(p.getParamKey()))
                .findFirst()
                .orElseThrow();
        assertThat(posParam.getParamValue()).isEqualTo("false");

        SystemParameter salesDnParam = captor.getAllValues().stream()
                .filter(p -> "SALES_OPEN_DELIVERY_NOTE_ENABLED".equals(p.getParamKey()))
                .findFirst()
                .orElseThrow();
        assertThat(salesDnParam.getParamValue()).isEqualTo("true");
    }
}
