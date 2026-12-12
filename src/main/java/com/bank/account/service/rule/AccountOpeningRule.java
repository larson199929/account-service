package com.bank.account.service.rule;

import com.bank.account.client.CustomerDto;
import com.bank.account.client.CustomerType;
import com.bank.account.model.Account;
import io.reactivex.rxjava3.core.Completable;

public interface AccountOpeningRule {
    boolean supports(CustomerType customerType);

    Completable validate(CustomerDto customer, Account account);
}