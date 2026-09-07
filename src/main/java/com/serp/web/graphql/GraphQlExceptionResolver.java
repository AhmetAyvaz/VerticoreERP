package com.serp.web.graphql;

import com.serp.service.ForbiddenOperationException;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.schema.DataFetchingEnvironment;
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.stereotype.Component;

/**
 * bkz. test.md SEC-06 - GraphQL resolver'larindaki modul-RBAC reddi ({@link
 * ForbiddenOperationException}) varsayilan olarak jenerik INTERNAL_ERROR'a donusuyordu;
 * burada temiz bir FORBIDDEN GraphQL hatasina cevrilir (REST 403 esdegeri).
 */
@Component
public class GraphQlExceptionResolver extends DataFetcherExceptionResolverAdapter {

    @Override
    protected GraphQLError resolveToSingleError(Throwable ex, DataFetchingEnvironment env) {
        if (ex instanceof ForbiddenOperationException) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.FORBIDDEN)
                    .message(ex.getMessage())
                    .build();
        }
        return null;
    }
}
