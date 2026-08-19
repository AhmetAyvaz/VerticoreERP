package com.serp.web.graphql;

import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.SystemParameterService;
import graphql.GraphqlErrorException;
import org.springframework.graphql.server.WebGraphQlInterceptor;
import org.springframework.graphql.server.WebGraphQlRequest;
import org.springframework.graphql.server.WebGraphQlResponse;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * SYS_GRAPHQL_ENABLED parametresini kontrol eder ve {@link GraphQlAuthInterceptor}
 * tarafindan (senkron Servlet REQUEST fazinda) zaten dogrulanmis principal'i
 * GraphQLContext'e yerlestirir - boylece resolver'lar {@code @ContextValue}
 * ile okuyabilir (bkz. SS15 ek gorev 13).
 *
 * <p>Kimlik dogrulama reddi kasitli olarak burada YAPILMAZ: Spring GraphQL'in
 * WebMvc tasimasi istegi Servlet async olarak isliyor ve bu reaktif zincirden
 * (Mono.error) firlatilan hatalarin WebMvc async donusumu tutarsiz sonuc
 * veriyor (bazen dogru GraphQL hata govdesi, bazen ham istisna). Bu yuzden
 * reddetme islemi, guvenilir sekilde calisan senkron {@link
 * GraphQlAuthInterceptor#preHandle} icinde yapilir; buraya sadece zaten
 * dogrulanmis istekler ulasir.
 */
@Component
public class GraphQlEnabledInterceptor implements WebGraphQlInterceptor {

    public static final String PRINCIPAL_CONTEXT_KEY = "principal";

    private final SystemParameterService systemParameterService;

    public GraphQlEnabledInterceptor(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    @Override
    public Mono<WebGraphQlResponse> intercept(WebGraphQlRequest request, Chain chain) {
        return Mono.defer(() -> {
            AuthenticatedPrincipal principal =
                    (AuthenticatedPrincipal) request.getAttributes().get(GraphQlAuthInterceptor.PRINCIPAL_ATTRIBUTE);
            if (principal == null) {
                return Mono.error(GraphqlErrorException.newErrorException()
                        .message("Kimlik dogrulama gerekli (Authorization: Bearer <token>)")
                        .build());
            }

            boolean enabled = systemParameterService.getBoolean(principal.companyId(), "SYS_GRAPHQL_ENABLED", true);
            if (!enabled) {
                return Mono.error(GraphqlErrorException.newErrorException()
                        .message("GraphQL bu sirket icin devre disi (SYS_GRAPHQL_ENABLED=false)")
                        .build());
            }

            request.configureExecutionInput((executionInput, builder) ->
                    builder.graphQLContext(ctxBuilder -> ctxBuilder.put(PRINCIPAL_CONTEXT_KEY, principal)).build());
            return chain.next(request);
        });
    }
}
