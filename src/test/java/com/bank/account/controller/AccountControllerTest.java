package com.bank.account.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.bank.account.exception.BusinessException;
import com.bank.account.exception.NotFoundException;
import com.bank.account.model.Account;
import com.bank.account.model.AccountType;
import com.bank.account.service.AccountService;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Pruebas del controlador REST de cuentas. */
@WebFluxTest(AccountController.class)
class AccountControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private AccountService service;

    private Account account() {
        return Account.builder()
                .id("a1")
                .accountNumber("191-11111111")
                .customerId("c1")
                .type(AccountType.SAVINGS)
                .balance(new BigDecimal("100"))
                .holders(List.of())
                .authorizedSigners(List.of())
                .build();
    }

    @Test
    void create_returns201() {
        when(service.create(any(Account.class))).thenReturn(Single.just(account()));

        webTestClient.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"customerId\":\"c1\",\"type\":\"SAVINGS\",\"initialBalance\":100}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.accountNumber").isEqualTo("191-11111111");
    }

    @Test
    void find_withCustomerId_filtersByCustomer() {
        when(service.findByCustomerId("c1")).thenReturn(Flowable.just(account()));

        webTestClient.get().uri("/api/v1/accounts?customerId=c1")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$[0].id").isEqualTo("a1");
    }

    @Test
    void find_withoutParams_returnsAll() {
        when(service.findAll()).thenReturn(Flowable.just(account(), account()));

        webTestClient.get().uri("/api/v1/accounts")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.length()").isEqualTo(2);
    }

    @Test
    void deposit_returns200() {
        when(service.deposit(eq("a1"), any(BigDecimal.class))).thenReturn(Single.just(account()));

        webTestClient.post().uri("/api/v1/accounts/a1/deposits")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"amount\":50}")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void deposit_withNegativeAmount_returns400() {
        webTestClient.post().uri("/api/v1/accounts/a1/deposits")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"amount\":-5}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.code").isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void withdraw_whenInsufficient_returns400WithCode() {
        when(service.withdraw(eq("a1"), any(BigDecimal.class))).thenReturn(Single.error(
                new BusinessException("INSUFFICIENT_BALANCE", "Saldo insuficiente")));

        webTestClient.post().uri("/api/v1/accounts/a1/withdrawals")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"amount\":500}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.code").isEqualTo("INSUFFICIENT_BALANCE");
    }

    @Test
    void balance_returnsCurrentBalance() {
        when(service.findById("a1")).thenReturn(Single.just(account()));

        webTestClient.get().uri("/api/v1/accounts/a1/balance")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.balance").isEqualTo(100);
    }

    @Test
    void findById_whenMissing_returns404() {
        when(service.findById("x")).thenReturn(Single.error(new NotFoundException("No existe")));

        webTestClient.get().uri("/api/v1/accounts/x")
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void delete_returns204() {
        when(service.delete("a1")).thenReturn(Completable.complete());

        webTestClient.delete().uri("/api/v1/accounts/a1")
                .exchange()
                .expectStatus().isNoContent();
    }
}