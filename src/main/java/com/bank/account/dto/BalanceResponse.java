package com.bank.account.dto;

import com.bank.account.model.AccountType;
import java.math.BigDecimal;

public record BalanceResponse(String accountNumber, AccountType type, BigDecimal balance) { }