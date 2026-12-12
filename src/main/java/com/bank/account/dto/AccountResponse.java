package com.bank.account.dto;

import com.bank.account.model.AccountType;
import java.math.BigDecimal;
import java.util.List;

public record AccountResponse(
        String id,
        String accountNumber,
        String customerId,
        AccountType type,
        BigDecimal balance,
        BigDecimal maintenanceFee,
        Integer monthlyMovementLimit,
        Integer monthlyMovementCount,
        Integer allowedDayOfMonth,
        List<String> holders,
        List<String> authorizedSigners) { }