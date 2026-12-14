package com.bank.account.service;

import com.bank.account.model.Account;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import java.math.BigDecimal;

public interface AccountService {
    Single<Account> create(Account account);

    Flowable<Account> findAll();

    Flowable<Account> findByCustomerId(String customerId);

    Single<Account> findById(String id);

    Single<Account> update(String id, Account account);

    Completable delete(String id);

    Single<Account> deposit(String id, BigDecimal amount);

    Single<Account> withdraw(String id, BigDecimal amount);

    Single<Account> transfer(String sourceId, String targetAccountNumber, BigDecimal amount);
}