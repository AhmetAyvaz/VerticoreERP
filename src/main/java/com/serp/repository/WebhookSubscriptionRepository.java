package com.serp.repository;

import com.serp.domain.webhook.WebhookSubscription;
import com.serp.events.DomainEventType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookSubscriptionRepository extends JpaRepository<WebhookSubscription, Long> {

    List<WebhookSubscription> findByCompanyIdAndEventTypeAndIsActiveTrue(Long companyId, DomainEventType eventType);
}
