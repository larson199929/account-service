package com.bank.account.repository;

import com.bank.account.model.Account;
import com.bank.account.model.AccountType;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import org.springframework.data.repository.reactive.RxJava3CrudRepository;

public interface AccountRepository extends RxJava3CrudRepository<Account, String> {
    Flowable<Account> findByCustomerId(String customerId);

    Single<Long> countByCustomerIdAndType(String customerId, AccountType type);
}