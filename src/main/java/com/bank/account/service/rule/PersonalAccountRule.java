package com.bank.account.service.rule;

import com.bank.account.client.CustomerDto;
import com.bank.account.client.CustomerType;
import com.bank.account.exception.BusinessException;
import com.bank.account.model.Account;
import com.bank.account.model.AccountType;
import com.bank.account.repository.AccountRepository;
import io.reactivex.rxjava3.core.Completable;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PersonalAccountRule implements AccountOpeningRule {

    private final AccountRepository repository;

    @Override
    public boolean supports(CustomerType customerType) {
        return customerType == CustomerType.PERSONAL;
    }

    @Override
    public Completable validate(CustomerDto customer, Account account) {
        if (account.getType() == AccountType.FIXED_TERM) {
            return Completable.complete();
        }
        return repository.countByCustomerIdAndType(customer.id(), account.getType())
                .flatMapCompletable(count -> count > 0
                        ? Completable.error(new BusinessException("ACCOUNT_LIMIT",
                        "Un cliente personal solo puede tener una cuenta " + account.getType()))
                        : Completable.complete());
    }
}