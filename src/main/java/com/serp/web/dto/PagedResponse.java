package com.serp.web.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-PERF-006]) - sunucu-taraflı sayfalama/arama yanıt zarfı.
 * Liste endpoint'lerine opt-in `?page=&size=&q=` eklenir; parametre yoksa eski (tam liste)
 * davranış korunur (sıfır regresyon).
 */
public record PagedResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public static <S, T> PagedResponse<T> of(Page<S> page, List<T> mappedContent) {
        return new PagedResponse<>(mappedContent, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
