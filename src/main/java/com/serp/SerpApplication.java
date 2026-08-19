package com.serp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * UserDetailsServiceAutoConfiguration disarida birakilir: kimlik dogrulama
 * tamamen ozel JWT akisiyla yapilir (bkz. com.serp.security), Spring
 * Security'nin varsayilan bellek-ici kullanicisina ihtiyac yoktur.
 *
 * <p>@EnableScheduling: DELIVERY_NOTE_OVERDUE / CHECK_DUE_SOON webhook
 * olaylarini tarayan periyodik gorev icin (bkz. com.serp.events.webhook.
 * ScheduledWebhookEvents, SS15 ek gorev 14).
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableScheduling
public class SerpApplication {

    public static void main(String[] args) {
        SpringApplication.run(SerpApplication.class, args);
    }
}
