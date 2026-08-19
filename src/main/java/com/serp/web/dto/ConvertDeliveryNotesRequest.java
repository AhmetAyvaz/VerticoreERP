package com.serp.web.dto;

import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ConvertDeliveryNotesRequest {
    private List<Long> deliveryNoteIds;
    private LocalDate invoiceDate;
}
