package com.bank.account.client;

import java.math.BigDecimal;

public record TransactionDto(
        String productId,
        String productType,
        String customerId,
        String type,
        BigDecimal amount,
        BigDecimal commission,
        String description) { }