package com.serp.events.webhook;

import com.serp.domain.company.Company;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventDispatcher;
import com.serp.events.DomainEventType;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CompanyRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.service.SystemParameterService;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * DELIVERY_NOTE_OVERDUE ve CHECK_DUE_SOON, tek bir is aksiyonuna degil
 * zamana bagli oldugundan (bkz. serp-spec.md SS12, SS1.14
 * SALES_DN_INVOICING_DEADLINE_DAYS, SS4.7 FIN_CHECK_DUE_REMINDER_DAYS)
 * periyodik olarak taranir. Faz 1'de her sirket icin kendi parametre
 * degerleriyle gunde bir kez calisir (test/demo icin uygulama
 * baslangicindan 1 dakika sonra da bir kez tetiklenir).
 */
@Component
public class ScheduledWebhookEvents {

    private static final long ONE_DAY_MS = 24 * 60 * 60 * 1000L;

    private final CompanyRepository companyRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final CheckNoteRepository checkNoteRepository;
    private final SystemParameterService systemParameterService;
    private final DomainEventDispatcher domainEventDispatcher;

    public ScheduledWebhookEvents(
            CompanyRepository companyRepository,
            DeliveryNoteRepository deliveryNoteRepository,
            CheckNoteRepository checkNoteRepository,
            SystemParameterService systemParameterService,
            DomainEventDispatcher domainEventDispatcher) {
        this.companyRepository = companyRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.checkNoteRepository = checkNoteRepository;
        this.systemParameterService = systemParameterService;
        this.domainEventDispatcher = domainEventDispatcher;
    }

    @Scheduled(initialDelay = 60_000, fixedRate = ONE_DAY_MS)
    public void scanOverdueDeliveryNotesAndDueSoonChecks() {
        for (Company company : companyRepository.findAll()) {
            scanOverdueDeliveryNotes(company.getId());
            scanChecksDueSoon(company.getId());
        }
    }

    private void scanOverdueDeliveryNotes(Long companyId) {
        // Giden irsaliye SALES_, gelen irsaliye PURCH_ takip süresine tabidir.
        int salesDays = systemParameterService.getInteger(companyId, "SALES_DN_INVOICING_DEADLINE_DAYS", 7);
        int purchDays = systemParameterService.getInteger(companyId, "PURCH_DN_INVOICING_DEADLINE_DAYS", 7);
        LocalDate cutoff = LocalDate.now().minusDays(Math.min(salesDays, purchDays));
        for (DeliveryNote deliveryNote :
                deliveryNoteRepository.findByCompanyIdAndStatusAndDeliveryDateBefore(companyId, DeliveryNoteStatus.OPEN, cutoff)) {
            int deadlineDays = deliveryNote.getDirection() == com.serp.domain.common.Direction.PURCHASE ? purchDays : salesDays;
            if (!deliveryNote.getDeliveryDate().isBefore(LocalDate.now().minusDays(deadlineDays))) {
                continue;
            }
            domainEventDispatcher.publish(DomainEvent.of(
                    DomainEventType.DELIVERY_NOTE_OVERDUE,
                    companyId,
                    Map.of(
                            "deliveryNoteId", deliveryNote.getId(),
                            "deliveryNoteNumber", deliveryNote.getDeliveryNoteNumber(),
                            "deliveryDate", deliveryNote.getDeliveryDate().toString())));
        }
    }

    private void scanChecksDueSoon(Long companyId) {
        int reminderDays = systemParameterService.getInteger(companyId, "FIN_CHECK_DUE_REMINDER_DAYS", 5);
        LocalDate today = LocalDate.now();
        LocalDate reminderCutoff = today.plusDays(reminderDays);
        for (CheckNote checkNote : checkNoteRepository.findByCompanyIdAndStatusAndDueDateBetween(
                companyId, CheckStatus.PORTFOYDE, today, reminderCutoff)) {
            domainEventDispatcher.publish(DomainEvent.of(
                    DomainEventType.CHECK_DUE_SOON,
                    companyId,
                    Map.of(
                            "checkNoteId", checkNote.getId(),
                            "instrumentNumber",
                            checkNote.getInstrumentNumber() == null ? "" : checkNote.getInstrumentNumber(),
                            "dueDate", checkNote.getDueDate().toString(),
                            "amount", checkNote.getAmount())));
        }
    }
}
