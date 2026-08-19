package com.serp.events;

import java.time.Instant;
import java.util.Map;

/** Is olayi (bkz. SS12): webhook ve mesaj kuyrugu kanallarinin ortak tasidigi veri. */
public record DomainEvent(DomainEventType type, Long companyId, Map<String, Object> payload, Instant occurredAt) {

    public static DomainEvent of(DomainEventType type, Long companyId, Map<String, Object> payload) {
        return new DomainEvent(type, companyId, payload, Instant.now());
    }
}
