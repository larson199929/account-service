package com.bank.account.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "accounts")
public class Account {
    @Id
    private String id;
    @Indexed(unique = true)
    private String accountNumber;
    private String customerId;
    private AccountType type;
    private BigDecimal balance;
    private BigDecimal maintenanceFee;
    private Integer monthlyMovementLimit;
    private Integer allowedDayOfMonth;
    private String currentPeriod;
    private Integer monthlyMovementCount;
    private List<String> holders;
    private List<String> authorizedSigners;
    private LocalDateTime createdAt;
    private CustomerProfile profile;
    private BigDecimal minimumDailyAverage;
}