package com.bank.account.client;

public record CustomerDto(String id, CustomerType type, String fullName) { }