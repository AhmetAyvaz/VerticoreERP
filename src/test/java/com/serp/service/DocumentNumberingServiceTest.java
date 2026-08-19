package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DocumentNumberingServiceTest {

    @Mock
    private SystemParameterService systemParameterService;

    @Test
    void fallsBackToDefaultSchemeWhenFormatParamMissing() {
        DocumentNumberingService service = new DocumentNumberingService(systemParameterService);
        when(systemParameterService.getString(1L, "SALES_INV_NUMBERING_FORMAT", null)).thenReturn(null);

        String result = service.generate(1L, "SALES_INV_NUMBERING_FORMAT", "FAT", 7);

        assertThat(result).isEqualTo("FAT-%d-000007".formatted(LocalDate.now().getYear()));
    }

    @Test
    void appliesYearAndPaddedSequenceTokens() {
        DocumentNumberingService service = new DocumentNumberingService(systemParameterService);
        when(systemParameterService.getString(1L, "SALES_INV_NUMBERING_FORMAT", null)).thenReturn("FAT-{YYYY}/{SEQ:4}");

        String result = service.generate(1L, "SALES_INV_NUMBERING_FORMAT", "FAT", 42);

        assertThat(result).isEqualTo("FAT-%d/0042".formatted(LocalDate.now().getYear()));
    }

    @Test
    void appliesShortYearMonthDayTokensWithDefaultSequenceWidth() {
        DocumentNumberingService service = new DocumentNumberingService(systemParameterService);
        when(systemParameterService.getString(1L, "SALES_DN_NUMBERING_FORMAT", null)).thenReturn("IRS{YY}{MM}{DD}-{SEQ}");

        String result = service.generate(1L, "SALES_DN_NUMBERING_FORMAT", "IRS", 3);

        LocalDate today = LocalDate.now();
        String expected = "IRS%02d%02d%02d-000003".formatted(today.getYear() % 100, today.getMonthValue(), today.getDayOfMonth());
        assertThat(result).isEqualTo(expected);
    }
}
