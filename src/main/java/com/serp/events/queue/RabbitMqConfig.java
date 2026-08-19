package com.serp.events.queue;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * SS0.1/SS2A: "Mesaj kuyrugu ... RabbitMQ (varsayilan; Kafka'ya
 * gecilebilir)" - bkz. SS15 ek gorev 15. Tek bir topic exchange
 * ({@code serp.events}) ve tum olaylari toplayan bir kuyruk
 * ({@code serp.events.queue}, routing key {@code #}) tanimlanir; Faz 1'de
 * tuketici (consumer) yok, sadece uretici (producer) tarafi kapsam
 * dahilindedir.
 *
 * <p>RabbitAdmin'in autoStartup'i kapatilir: aksi halde, gercek bir
 * RabbitMQ broker'i yoksa (SYS_MESSAGE_QUEUE_PROVIDER parametresinden
 * bagimsiz olarak, salt bu bean'lerin varligi yuzunden) uygulama
 * baslangicinda topoloji bildirimi denemesi baglanti hatasiyla
 * basarisiz olur. Bunun yerine RabbitMqEventPublisher, ilk mesaj
 * gonderiminde topolojiyi tembel (lazy) olarak bildirir.
 */
@Configuration
public class RabbitMqConfig {

    public static final String EXCHANGE = "serp.events";
    public static final String QUEUE = "serp.events.queue";

    @Bean
    public TopicExchange serpEventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue serpEventsQueue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    public Binding serpEventsBinding(Queue serpEventsQueue, TopicExchange serpEventsExchange) {
        return BindingBuilder.bind(serpEventsQueue).to(serpEventsExchange).with("#");
    }

    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        RabbitAdmin rabbitAdmin = new RabbitAdmin(connectionFactory);
        rabbitAdmin.setAutoStartup(false);
        return rabbitAdmin;
    }
}
