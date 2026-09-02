package com.serp.config;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * bkz. PROGRESS madde 127 FAZ 2 - spec §47-49. e-Defter ağır işlemleri için SINIRLI bir
 * thread pool. Yeni bir mesaj kuyruğu bağımlılığı EKLENMEDİ (RabbitMQ bu projede best-effort
 * publish-only) - Spring {@code @Async} + DB-destekli {@code edefter_jobs} tablosu yeterli.
 *
 * <p>Havuz doluysa (tüm thread'ler + kuyruk kapasitesi meşgul) {@link
 * ThreadPoolExecutor.CallerRunsPolicy} ile çağıran thread'de çalışır - iş KAYBEDİLMEZ; ancak
 * pratikte {@code EdefterJobService} zaten (period, operation) başına tek aktif job'a izin
 * verdiğinden bu sınır çok yüksek eşzamanlılık olmadan aşılmaz.
 */
@Configuration
public class EdefterAsyncConfig {

    public static final String EXECUTOR = "edefterJobTaskExecutor";

    @Bean(name = EXECUTOR)
    public Executor edefterJobExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("edefter-job-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
