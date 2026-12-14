package com.bank.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** Datos de una transferencia: número de la cuenta destino y monto. */
public record TransferRequest(@NotBlank String targetAccountNumber,
                              @NotNull @Positive BigDecimal amount) { }
