package com.serp.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless JWT tabanli guvenlik yapilandirmasi (bkz. serp-spec.md SS2A ve
 * SS15 ek gorev 12). /api/auth/** disindaki tum /api/** uclari icin gecerli
 * bir Bearer token gerektirir; RBAC (role_module_permissions) katmani ayrica
 * {@link com.serp.web.RbacGuardInterceptor} ile uygulanir.
 *
 * <p>/graphql bu zincirden muaf tutulur (permitAll): Spring GraphQL'in
 * WebMvc tasimasi istegi Servlet async olarak isleyebiliyor ve bu durumda
 * SecurityContextHolder'daki ThreadLocal baglam ikinci (ASYNC) dispatch'e
 * tasinmiyor - {@code AuthorizationFilter} bu ikinci gecistede kimliksiz
 * gorup 401 doner. Bunun yerine /graphql kimlik dogrulamasini kendi
 * senkron {@link com.serp.web.graphql.GraphQlAuthInterceptor}'inda (normal
 * REQUEST fazinda, RbacGuardInterceptor ile ayni kanitlanmis yontemle)
 * yapar; {@link com.serp.web.graphql.GraphQlEnabledInterceptor} ise
 * sadece SYS_GRAPHQL_ENABLED kontrolunu ve principal'in GraphQLContext'e
 * aktarilmasini ustlenir (bkz. SS15 ek gorev 13).
 *
 * <p>/error de permitAll'dir: yakalanmamis bir istisna Spring Boot'un
 * varsayilan hata yoluna dusebilir (JwtAuthenticationFilter ERROR
 * dispatch'inde varsayilan olarak calismaz) - bu izin olmadan gercek bir
 * 500 hatasi yanlislikla 401 olarak goruntuleniyordu. Asil onlem {@link
 * com.serp.web.GlobalExceptionHandler}'daki genel Exception yakalayicisidir
 * (bu, /error'a dusmeden once hatayi MVC katmaninda cozer); bu izin sadece
 * ek bir guvenlik agidir (bkz. SS15 ek gorev 16 dogrulamasi).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter)
            throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // bkz. kullanicinin E-Donusum master promptu bolum 4 - webhook uc noktalari
                // harici entegrator tarafindan cagrilir (bizim bir kullanicimiz DEGIL), kendi
                // kimlik dogrulamasini X-Signature/Bearer + E_INTEGRATION_WEBHOOK_SECRET ile
                // yapar (bkz. EInvoiceWebhookSecurityService/EInvoiceWebhookController).
                .authorizeHttpRequests(auth -> auth.requestMatchers(
                                "/api/auth/**", "/api/store/**", "/graphql", "/error", "/api/v1/efatura/webhook", "/api/v1/eirsaliye/webhook",
                                "/api/v1/edocument/inbound")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(eh -> eh.authenticationEntryPoint((request, response, authException) ->
                        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Kimlik doğrulama gerekli")));
        return http.build();
    }

    @Bean
    public JwtAuthenticationFilter jwtAuthenticationFilter(
            JwtService jwtService,
            com.serp.repository.UserSessionRepository userSessionRepository,
            com.serp.repository.UserRepository userRepository,
            com.serp.repository.UserCompanyMembershipRepository membershipRepository,
            com.serp.repository.CompanyRepository companyRepository,
            com.serp.service.SystemParameterService systemParameterService) {
        return new JwtAuthenticationFilter(jwtService, userSessionRepository, userRepository, membershipRepository, companyRepository, systemParameterService);
    }
}
