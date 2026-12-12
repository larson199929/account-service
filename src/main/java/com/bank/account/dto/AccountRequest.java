package com.bank.account.dto;

import com.bank.account.model.AccountType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;

public record AccountRequest(
        @NotBlank String customerId,
        @NotNull AccountType type,
        @PositiveOrZero BigDecimal initialBalance,
        @Min(1) @Max(28) Integer allowedDayOfMonth,
        List<String> holders,
        List<String> authorizedSigners) { }