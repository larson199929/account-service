package com.bank.account.client;

import io.reactivex.rxjava3.core.Completable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

@Component
public class TransactionClient {

    private final WebClient webClient;

    public TransactionClient(WebClient.Builder builder,
                             @Value("${services.transaction.url}") String baseUrl) {
        this.webClient = builder.baseUrl(baseUrl).build();
    }

    public Completable register(TransactionDto transaction) {
        return Completable.fromPublisher(webClient.post()
                .uri("/api/v1/transactions")
                .bodyValue(transaction)
                .retrieve()
                .toBodilessEntity());
    }
}