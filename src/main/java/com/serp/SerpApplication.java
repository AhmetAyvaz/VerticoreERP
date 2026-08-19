package com.serp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/**
 * UserDetailsServiceAutoConfiguration disarida birakilir: kimlik dogrulama
 * tamamen ozel JWT akisiyla yapilir (bkz. com.serp.security), Spring
 * Security'nin varsayilan bellek-ici kullanicisina ihtiyac yoktur.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class SerpApplication {

    public static void main(String[] args) {
        SpringApplication.run(SerpApplication.class, args);
    }
}
