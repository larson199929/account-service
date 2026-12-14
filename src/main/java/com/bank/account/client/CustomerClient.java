package com.bank.account.client;

import com.bank.account.exception.BusinessException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.rxjava3.circuitbreaker.operator.CircuitBreakerOperator;
import io.reactivex.rxjava3.core.Single;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Cliente HTTP de customer-service protegido con Circuit Breaker (Resilience4j)
 * y un timeout de 2 segundos.
 */
@Slf4j
@Component
public class CustomerClient {

    private final WebClient webClient;
    private final CircuitBreaker circuitBreaker;
    private final long timeoutMillis;

    public CustomerClient(WebClient.Builder builder,
                          @Value("${services.customer.url}") String baseUrl,
                          @Value("${resilience.customer.timeout-ms:2000}") long timeoutMillis,
                          @Value("${resilience.customer.failure-rate-threshold:50}") float failureRate,
                          @Value("${resilience.customer.sliding-window-size:10}") int windowSize,
                          @Value("${resilience.customer.wait-open-seconds:10}") long waitOpenSeconds,
                          @Value("${resilience.customer.half-open-calls:3}") int halfOpenCalls) {
        this.webClient = builder.baseUrl(baseUrl).build();
        this.timeoutMillis = timeoutMillis;
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .failureRateThreshold(failureRate)
                .slidingWindowSize(windowSize)
                .minimumNumberOfCalls(Math.min(5, windowSize))
                .waitDurationInOpenState(Duration.ofSeconds(waitOpenSeconds))
                .permittedNumberOfCallsInHalfOpenState(halfOpenCalls)
                // un 404 (cliente no existe) es regla de negocio, no una falla del servicio
                .ignoreExceptions(BusinessException.class)
                .build();
        this.circuitBreaker = CircuitBreaker.of("customerService", config);
        this.circuitBreaker.getEventPublisher()
                .onStateTransition(event -> log.warn("Circuit breaker customerService: {}",
                        event.getStateTransition()));
    }

    /**
     * Busca un cliente por id. Si tarda más del timeout cuenta como falla;
     * con el circuito abierto responde al instante con un error claro.
     */
    public Single<CustomerDto> findById(String customerId) {
        return Single.fromPublisher(webClient.get()
                        .uri("/api/v1/customers/{id}", customerId)
                        .retrieve()
                        .onStatus(status -> status.value() == 404,
                                response -> Mono.error(new BusinessException("CUSTOMER_NOT_FOUND",
                                        "El cliente " + customerId + " no existe")))
                        .bodyToMono(CustomerDto.class))
                .timeout(timeoutMillis, TimeUnit.MILLISECONDS)
                .compose(CircuitBreakerOperator.of(circuitBreaker))
                .onErrorResumeNext(this::fallback);
    }

    private Single<CustomerDto> fallback(Throwable error) {
        if (error instanceof BusinessException) {
            return Single.error(error);
        }
        if (error instanceof CallNotPermittedException) {
            return Single.error(new BusinessException("CUSTOMER_SERVICE_UNAVAILABLE",
                    "customer-service no está disponible, intenta en unos segundos"));
        }
        if (error instanceof TimeoutException) {
            return Single.error(new BusinessException("CUSTOMER_SERVICE_TIMEOUT",
                    "customer-service no respondió en " + timeoutMillis + " ms"));
        }
        log.error("Error llamando a customer-service", error);
        return Single.error(new BusinessException("CUSTOMER_SERVICE_ERROR",
                "No se pudo consultar customer-service"));
    }
}
