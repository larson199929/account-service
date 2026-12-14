package com.bank.account.config;

import com.bank.account.model.AccountType;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Parámetros de negocio de las cuentas, leídos del Config Server. */
@ConfigurationProperties(prefix = "account")
public record AccountProperties(
        BigDecimal checkingMaintenanceFee,
        int savingsMonthlyMovementLimit,
        Map<AccountType, BigDecimal> minimumOpeningAmount,
        Integer freeTransactionsPerMonth,
        BigDecimal transactionCommission,
        BigDecimal vipMinimumDailyAverage) {

    /** Monto mínimo para abrir una cuenta de ese tipo; si no está configurado es cero. */
    public BigDecimal minimumOpeningAmountFor(AccountType type) {
        if (minimumOpeningAmount == null) {
            return BigDecimal.ZERO;
        }
        return minimumOpeningAmount.getOrDefault(type, BigDecimal.ZERO);
    }

    /** Transacciones gratis por mes (20 por defecto). */
    public int freeTransactions() {
        return freeTransactionsPerMonth != null ? freeTransactionsPerMonth : 20;
    }

    /** Comisión por transacción después de las gratis (1.00 por defecto). */
    public BigDecimal commission() {
        return transactionCommission != null ? transactionCommission : BigDecimal.ONE;
    }

    /** Saldo promedio diario mínimo de la cuenta de ahorro VIP (0 por defecto). */
    public BigDecimal vipMinimumAverage() {
        return vipMinimumDailyAverage != null ? vipMinimumDailyAverage : BigDecimal.ZERO;
    }
}
