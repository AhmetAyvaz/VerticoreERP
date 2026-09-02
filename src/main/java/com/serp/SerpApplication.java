package com.serp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * UserDetailsServiceAutoConfiguration disarida birakilir: kimlik dogrulama
 * tamamen ozel JWT akisiyla yapilir (bkz. com.serp.security), Spring
 * Security'nin varsayilan bellek-ici kullanicisina ihtiyac yoktur.
 *
 * <p>@EnableScheduling: DELIVERY_NOTE_OVERDUE / CHECK_DUE_SOON webhook
 * olaylarini tarayan periyodik gorev icin (bkz. com.serp.events.webhook.
 * ScheduledWebhookEvents, SS15 ek gorev 14).
 *
 * <p>@EnableAsync: bkz. PROGRESS madde 127 FAZ 2 - e-Defter ağır işlemleri (precheck /
 * numaralandırma / XML üretimi / imza / gönderim) HTTP isteği içinde çalışmaz; sınırlı bir
 * thread pool'da (bkz. {@code com.serp.config.EdefterAsyncConfig}) yürütülür, kullanıcı 202 +
 * job_id ile durumu poll eder (spec §47-49).
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableScheduling
@EnableAsync
public class SerpApplication {

    public static void main(String[] args) {
        SpringApplication.run(SerpApplication.class, args);
    }
}
