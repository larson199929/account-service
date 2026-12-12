package com.bank.account.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "account")
public record AccountProperties(
        BigDecimal checkingMaintenanceFee,
        int savingsMonthlyMovementLimit) { }