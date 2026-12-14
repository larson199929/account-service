package com.bank.account.client;

import com.bank.account.exception.BusinessException;
import io.reactivex.rxjava3.core.Single;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Component
public class CustomerClient {

    private final WebClient webClient;

    public CustomerClient(WebClient.Builder builder,
                          @Value("${services.customer.url}") String baseUrl) {
        this.webClient = builder.baseUrl(baseUrl).build();
    }

    public Single<CustomerDto> findById(String customerId) {
        return Single.fromPublisher(webClient.get()
                .uri("/api/v1/customers/{id}", customerId)
                .retrieve()
                .onStatus(status -> status.value() == 404,
                        response -> Mono.error(new BusinessException("CUSTOMER_NOT_FOUND",
                                "El cliente " + customerId + " no existe")))
                .bodyToMono(CustomerDto.class));
    }
}