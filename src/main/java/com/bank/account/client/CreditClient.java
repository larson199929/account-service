package com.bank.account.client;

import com.bank.account.exception.BusinessException;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/** Cliente HTTP de credit-service. */
@Component
public class CreditClient {

    private final WebClient webClient;

    public CreditClient(WebClient.Builder builder,
                        @Value("${services.credit.url:http://localhost:8083}") String baseUrl) {
        this.webClient = builder.baseUrl(baseUrl).build();
    }

    /** Indica si el cliente tiene al menos una tarjeta de crédito activa. */
    public Single<Boolean> hasActiveCreditCard(String customerId) {
        return Flowable.fromPublisher(webClient.get()
                        .uri(uri -> uri.path("/api/v1/credits").queryParam("customerId", customerId).build())
                        .retrieve()
                        .bodyToFlux(CreditDto.class))
                .any(credit -> "CREDIT_CARD".equals(credit.type()) && "ACTIVE".equals(credit.status()))
                .timeout(2, TimeUnit.SECONDS)
                .onErrorResumeNext(error -> Single.error(new BusinessException("CREDIT_SERVICE_UNAVAILABLE",
                        "No se pudo verificar la tarjeta de crédito del cliente")));
    }
}
