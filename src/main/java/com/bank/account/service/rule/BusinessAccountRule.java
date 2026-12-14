package com.bank.account.service.rule;

import com.bank.account.client.CustomerDto;
import com.bank.account.client.CustomerType;
import com.bank.account.exception.BusinessException;
import com.bank.account.model.Account;
import com.bank.account.model.AccountType;
import io.reactivex.rxjava3.core.Completable;
import org.springframework.stereotype.Component;

@Component
public class BusinessAccountRule implements AccountOpeningRule {

    @Override
    public boolean supports(CustomerType customerType) {
        return customerType == CustomerType.BUSINESS;
    }

    @Override
    public Completable validate(CustomerDto customer, Account account) {
        if (account.getType() != AccountType.CHECKING) {
            return Completable.error(new BusinessException("ACCOUNT_TYPE_NOT_ALLOWED",
                    "Un cliente empresarial solo puede abrir cuentas corrientes"));
        }
        boolean hasHolder = account.getHolders() != null && !account.getHolders().isEmpty();
        return hasHolder
                ? Completable.complete()
                : Completable.error(new BusinessException("HOLDER_REQUIRED",
                "La cuenta empresarial requiere al menos un titular"));
    }
}