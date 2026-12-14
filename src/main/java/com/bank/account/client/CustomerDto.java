package com.bank.account.client;

import com.bank.account.model.CustomerProfile;

/** Datos del cliente que account-service necesita de customer-service. */
public record CustomerDto(String id, CustomerType type, String fullName, CustomerProfile profile) { }
