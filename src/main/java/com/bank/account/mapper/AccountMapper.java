package com.bank.account.mapper;

import com.bank.account.dto.AccountRequest;
import com.bank.account.dto.AccountResponse;
import com.bank.account.dto.BalanceResponse;
import com.bank.account.model.Account;
import java.math.BigDecimal;
import java.util.List;

public final class AccountMapper {

    private AccountMapper() { }

    public static Account toEntity(AccountRequest request) {
        return Account.builder()
                .customerId(request.customerId())
                .type(request.type())
                .balance(request.initialBalance() != null ? request.initialBalance() : BigDecimal.ZERO)
                .allowedDayOfMonth(request.allowedDayOfMonth())
                .holders(request.holders() != null ? request.holders() : List.of())
                .authorizedSigners(request.authorizedSigners() != null
                        ? request.authorizedSigners() : List.of())
                .build();
    }

    public static AccountResponse toResponse(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getCustomerId(),
                account.getType(),
                account.getBalance(),
                account.getMaintenanceFee(),
                account.getMonthlyMovementLimit(),
                account.getMonthlyMovementCount(),
                account.getAllowedDayOfMonth(),
                account.getHolders(),
                account.getAuthorizedSigners());
    }

    public static BalanceResponse toBalance(Account account) {
        return new BalanceResponse(account.getAccountNumber(), account.getType(), account.getBalance());
    }
}