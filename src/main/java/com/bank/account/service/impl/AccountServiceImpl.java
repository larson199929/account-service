package com.bank.account.service.impl;

import com.bank.account.client.CustomerClient;
import com.bank.account.client.CustomerType;
import com.bank.account.client.TransactionClient;
import com.bank.account.client.TransactionDto;
import com.bank.account.config.AccountProperties;
import com.bank.account.exception.BusinessException;
import com.bank.account.exception.NotFoundException;
import com.bank.account.model.Account;
import com.bank.account.model.AccountType;
import com.bank.account.repository.AccountRepository;
import com.bank.account.service.AccountService;
import com.bank.account.service.rule.AccountOpeningRule;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Single;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {

    private final AccountRepository repository;
    private final CustomerClient customerClient;
    private final List<AccountOpeningRule> rules;
    private final AccountProperties properties;
    private final TransactionClient transactionClient;

    @Override
    public Single<Account> create(Account account) {
        return customerClient.findById(account.getCustomerId())
                .flatMap(customer -> selectRule(customer.type())
                        .validate(customer, account)
                        .andThen(Single.defer(() -> repository.save(initialize(account)))))
                .doOnSuccess(a -> log.info("Cuenta {} creada para cliente {}",
                        a.getAccountNumber(), a.getCustomerId()));
    }

    @Override
    public Flowable<Account> findAll() {
        return repository.findAll();
    }

    @Override
    public Flowable<Account> findByCustomerId(String customerId) {
        return repository.findByCustomerId(customerId);
    }

    @Override
    public Single<Account> findById(String id) {
        return repository.findById(id)
                .switchIfEmpty(Single.error(new NotFoundException("Cuenta no encontrada: " + id)));
    }

    @Override
    public Single<Account> update(String id, Account changes) {
        return findById(id)
                .map(current -> {
                    current.setHolders(changes.getHolders());
                    current.setAuthorizedSigners(changes.getAuthorizedSigners());
                    if (current.getType() == AccountType.FIXED_TERM && changes.getAllowedDayOfMonth() != null) {
                        current.setAllowedDayOfMonth(changes.getAllowedDayOfMonth());
                    }
                    return current;
                })
                .flatMap(repository::save);
    }

    @Override
    public Completable delete(String id) {
        return findById(id).flatMapCompletable(repository::delete);
    }

    /** Deposita un monto y registra el movimiento. */
    @Override
    public Single<Account> deposit(String id, BigDecimal amount) {
        return findById(id)
                .map(account -> applyMovement(account, amount))
                .flatMap(repository::save)
                .flatMap(saved -> registerTransaction(saved, "DEPOSIT", amount).toSingleDefault(saved))
                .doOnSuccess(a -> log.info("Depósito de {} en cuenta {}", amount, a.getAccountNumber()));
    }

    /** Retira un monto si hay saldo suficiente y registra el movimiento. */
    @Override
    public Single<Account> withdraw(String id, BigDecimal amount) {
        return findById(id)
                .map(account -> {
                    if (account.getBalance().compareTo(amount) < 0) {
                        throw new BusinessException("INSUFFICIENT_BALANCE",
                                "Saldo insuficiente en la cuenta " + account.getAccountNumber());
                    }
                    return applyMovement(account, amount.negate());
                })
                .flatMap(repository::save)
                .flatMap(saved -> registerTransaction(saved, "WITHDRAWAL", amount).toSingleDefault(saved))
                .doOnSuccess(a -> log.info("Retiro de {} en cuenta {}", amount, a.getAccountNumber()));
    }

    private AccountOpeningRule selectRule(CustomerType type) {
        return rules.stream()
                .filter(rule -> rule.supports(type))
                .findFirst()
                .orElseThrow(() -> new BusinessException("RULE_NOT_FOUND",
                        "Tipo de cliente no soportado: " + type));
    }

    private Account initialize(Account account) {
        account.setAccountNumber(generateAccountNumber());
        account.setCurrentPeriod(YearMonth.now().toString());
        account.setMonthlyMovementCount(0);
        account.setCreatedAt(LocalDateTime.now());
        switch (account.getType()) {
            case SAVINGS -> {
                account.setMaintenanceFee(BigDecimal.ZERO);
                account.setMonthlyMovementLimit(properties.savingsMonthlyMovementLimit());
                account.setAllowedDayOfMonth(null);
            }
            case CHECKING -> {
                account.setMaintenanceFee(properties.checkingMaintenanceFee());
                account.setMonthlyMovementLimit(null);
                account.setAllowedDayOfMonth(null);
            }
            case FIXED_TERM -> {
                if (account.getAllowedDayOfMonth() == null) {
                    throw new BusinessException("ALLOWED_DAY_REQUIRED",
                            "La cuenta a plazo fijo requiere allowedDayOfMonth (1-28)");
                }
                account.setMaintenanceFee(BigDecimal.ZERO);
                account.setMonthlyMovementLimit(1);
            }
            default -> throw new BusinessException("ACCOUNT_TYPE_INVALID", "Tipo de cuenta inválido");
        }
        return account;
    }

    private Account applyMovement(Account account, BigDecimal delta) {
        String period = YearMonth.now().toString();
        if (!period.equals(account.getCurrentPeriod())) {
            account.setCurrentPeriod(period);
            account.setMonthlyMovementCount(0);
        }
        int count = account.getMonthlyMovementCount();
        switch (account.getType()) {
            case SAVINGS -> {
                if (count >= account.getMonthlyMovementLimit()) {
                    throw new BusinessException("MOVEMENT_LIMIT_REACHED",
                            "La cuenta de ahorro alcanzó su límite de movimientos del mes");
                }
            }
            case FIXED_TERM -> {
                if (LocalDate.now().getDayOfMonth() != account.getAllowedDayOfMonth()) {
                    throw new BusinessException("DAY_NOT_ALLOWED",
                            "La cuenta a plazo fijo solo permite movimientos el día "
                                    + account.getAllowedDayOfMonth());
                }
                if (count >= 1) {
                    throw new BusinessException("MOVEMENT_LIMIT_REACHED",
                            "La cuenta a plazo fijo ya tuvo su movimiento de este mes");
                }
            }
            default -> {
                // CHECKING: sin límite de movimientos
            }
        }
        account.setBalance(account.getBalance().add(delta));
        account.setMonthlyMovementCount(count + 1);
        return account;
    }

    private String generateAccountNumber() {
        return "191-" + ThreadLocalRandom.current().nextInt(10_000_000, 100_000_000);
    }

    /** Envía el movimiento a transaction-service. */
    private Completable registerTransaction(Account account, String type, BigDecimal amount) {
        return transactionClient.register(new TransactionDto(
                account.getId(),
                "ACCOUNT",
                account.getCustomerId(),
                type,
                amount,
                BigDecimal.ZERO,
                type + " en cuenta " + account.getAccountNumber()));
    }
}