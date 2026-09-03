package com.serp.config;

import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * bkz. PROGRESS madde 131 (test.md BUG-08) - {@code BigDecimal} JSON serileştirmesi bilimsel
 * notasyon ({@code 5E+1}) yerine düz ondalık ({@code 50}) yazılır. Fiyat motoru yanıtları ve
 * {@code pricing_snapshot} JSON'unun entegratör/JS parser'larıyla ve insan-okuması ile uyumu.
 */
@Configuration
public class JacksonConfig {

    @Bean
    Jackson2ObjectMapperBuilderCustomizer bigDecimalPlainCustomizer() {
        return builder -> builder.featuresToEnable(SerializationFeature.WRITE_BIGDECIMAL_AS_PLAIN);
    }
}
