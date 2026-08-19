package com.serp.events.webhook;

import com.serp.domain.webhook.WebhookSubscription;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventPublisher;
import com.serp.repository.WebhookSubscriptionRepository;
import com.serp.service.SystemParameterService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Webhook teslimat kanali (bkz. serp-spec.md SS12 ve SS15 ek gorev 14).
 * SYS_WEBHOOK_ENABLED=false ise devre disidir. Faz 1'de senkron, kisa
 * zaman asimli, best-effort teslimat yapilir (yeniden deneme/kuyruklama
 * Faz 2 kapsaminda dusunulebilir).
 */
@Component
public class WebhookEventPublisher implements DomainEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(WebhookEventPublisher.class);

    private final WebhookSubscriptionRepository webhookSubscriptionRepository;
    private final SystemParameterService systemParameterService;
    private final RestClient restClient;

    public WebhookEventPublisher(
            WebhookSubscriptionRepository webhookSubscriptionRepository, SystemParameterService systemParameterService) {
        this.webhookSubscriptionRepository = webhookSubscriptionRepository;
        this.systemParameterService = systemParameterService;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout((int) Duration.ofSeconds(3).toMillis());
        requestFactory.setReadTimeout((int) Duration.ofSeconds(5).toMillis());
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public void publish(DomainEvent event) {
        boolean enabled = systemParameterService.getBoolean(event.companyId(), "SYS_WEBHOOK_ENABLED", true);
        if (!enabled) {
            return;
        }

        List<WebhookSubscription> subscriptions =
                webhookSubscriptionRepository.findByCompanyIdAndEventTypeAndIsActiveTrue(event.companyId(), event.type());
        for (WebhookSubscription subscription : subscriptions) {
            deliver(subscription, event);
        }
    }

    private void deliver(WebhookSubscription subscription, DomainEvent event) {
        try {
            restClient
                    .post()
                    .uri(subscription.getTargetUrl())
                    .body(Map.of(
                            "eventType", event.type().name(),
                            "companyId", event.companyId(),
                            "occurredAt", event.occurredAt().toString(),
                            "data", event.payload()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn(
                    "Webhook teslimati basarisiz: url={}, eventType={}, hata={}",
                    subscription.getTargetUrl(), event.type(), e.getMessage());
        }
    }
}
