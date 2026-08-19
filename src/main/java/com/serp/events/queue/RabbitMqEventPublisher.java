package com.serp.events.queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.serp.events.DomainEvent;
import com.serp.events.DomainEventPublisher;
import com.serp.service.SystemParameterService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * RabbitMQ teslimat kanali (bkz. serp-spec.md SS0.1/SS2A, `SYS_MESSAGE_
 * QUEUE_PROVIDER` ve SS15 ek gorev 15). Sadece SYS_MESSAGE_QUEUE_PROVIDER=
 * RABBITMQ (varsayilan) iken yayin yapar; broker erisilemezse hata
 * yutulur ve loglanir - is islemini asla bozmaz (webhook kanaliyla ayni
 * best-effort ilkesi).
 */
@Component
public class RabbitMqEventPublisher implements DomainEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RabbitMqEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final RabbitAdmin rabbitAdmin;
    private final SystemParameterService systemParameterService;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private volatile boolean topologyDeclared = false;

    public RabbitMqEventPublisher(
            RabbitTemplate rabbitTemplate, RabbitAdmin rabbitAdmin, SystemParameterService systemParameterService) {
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitAdmin = rabbitAdmin;
        this.systemParameterService = systemParameterService;
    }

    @Override
    public void publish(DomainEvent event) {
        String provider = systemParameterService.getString(event.companyId(), "SYS_MESSAGE_QUEUE_PROVIDER", "RABBITMQ");
        if (!"RABBITMQ".equalsIgnoreCase(provider)) {
            return; // Faz 1'de sadece RabbitMQ kapsaminda; KAFKA secilirse burada yayin yapilmaz.
        }
        try {
            ensureTopologyDeclared();
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("eventType", event.type().name());
            message.put("companyId", event.companyId());
            message.put("occurredAt", event.occurredAt().toString());
            message.put("data", event.payload());
            rabbitTemplate.convertAndSend(RabbitMqConfig.EXCHANGE, event.type().name(), objectMapper.writeValueAsString(message));
        } catch (Exception e) {
            log.warn("RabbitMQ'ya yayin yapilamadi (broker erisilemez olabilir): eventType={}, hata={}", event.type(), e.getMessage());
        }
    }

    /** RabbitAdmin.autoStartup=false oldugundan (bkz. RabbitMqConfig), topoloji ilk yayinda tembel bildirilir. */
    private synchronized void ensureTopologyDeclared() {
        if (!topologyDeclared) {
            rabbitAdmin.initialize();
            topologyDeclared = true;
        }
    }
}
