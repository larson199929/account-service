package com.bank.account.controller;

import com.bank.account.dto.AccountRequest;
import com.bank.account.dto.AccountResponse;
import com.bank.account.dto.AmountRequest;
import com.bank.account.dto.BalanceResponse;
import com.bank.account.dto.TransferRequest;
import com.bank.account.mapper.AccountMapper;
import com.bank.account.service.AccountService;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Single<AccountResponse> create(@Valid @RequestBody AccountRequest request) {
        return service.create(AccountMapper.toEntity(request)).map(AccountMapper::toResponse);
    }

    @GetMapping
    public Flowable<AccountResponse> find(@RequestParam(required = false) String customerId) {
        Flowable<com.bank.account.model.Account> accounts = customerId == null
                ? service.findAll()
                : service.findByCustomerId(customerId);
        return accounts.map(AccountMapper::toResponse);
    }

    @GetMapping("/{id}")
    public Single<AccountResponse> findById(@PathVariable String id) {
        return service.findById(id).map(AccountMapper::toResponse);
    }

    @PutMapping("/{id}")
    public Single<AccountResponse> update(@PathVariable String id,
                                          @Valid @RequestBody AccountRequest request) {
        return service.update(id, AccountMapper.toEntity(request)).map(AccountMapper::toResponse);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Completable delete(@PathVariable String id) {
        return service.delete(id);
    }

    @PostMapping("/{id}/deposits")
    public Single<AccountResponse> deposit(@PathVariable String id,
                                           @Valid @RequestBody AmountRequest request) {
        return service.deposit(id, request.amount()).map(AccountMapper::toResponse);
    }

    @PostMapping("/{id}/withdrawals")
    public Single<AccountResponse> withdraw(@PathVariable String id,
                                            @Valid @RequestBody AmountRequest request) {
        return service.withdraw(id, request.amount()).map(AccountMapper::toResponse);
    }

    @PostMapping("/{id}/transfers")
    public Single<AccountResponse> transfer(@PathVariable String id,
                                            @Valid @RequestBody TransferRequest request) {
        return service.transfer(id, request.targetAccountNumber(), request.amount())
                .map(AccountMapper::toResponse);
    }

    @GetMapping("/{id}/balance")
    public Single<BalanceResponse> balance(@PathVariable String id) {
        return service.findById(id).map(AccountMapper::toBalance);
    }
}