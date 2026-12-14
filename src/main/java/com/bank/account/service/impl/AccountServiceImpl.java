package com.bank.account.service.impl;

import com.bank.account.client.CreditClient;
import com.bank.account.client.CustomerClient;
import com.bank.account.client.CustomerDto;
import com.bank.account.client.CustomerType;
import com.bank.account.client.TransactionClient;
import com.bank.account.client.TransactionDto;
import com.bank.account.config.AccountProperties;
import com.bank.account.exception.BusinessException;
import com.bank.account.exception.NotFoundException;
import com.bank.account.model.Account;
import com.bank.account.model.AccountType;
import com.bank.account.model.CustomerProfile;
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

/** Lógica de negocio de las cuentas bancarias. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {

    private final AccountRepository repository;
    private final CustomerClient customerClient;
    private final TransactionClient transactionClient;
    private final List<AccountOpeningRule> rules;
    private final AccountProperties properties;
    private final CreditClient creditClient;

    /** Abre una cuenta validando tipo de cliente, perfil (VIP/PYME) y monto mínimo. */
    @Override
    public Single<Account> create(Account account) {
        return customerClient.findById(account.getCustomerId())
                .flatMap(customer -> selectRule(customer.type())
                        .validate(customer, account)
                        .andThen(Completable.defer(() -> validateProfile(customer, account)))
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

    /** Deposita un monto (cobra comisión si ya pasó las transacciones gratis) y registra el movimiento. */
    @Override
    public Single<Account> deposit(String id, BigDecimal amount) {
        return findById(id)
                .flatMap(account -> {
                    BigDecimal commission = applyMovement(account, amount, false);
                    return repository.save(account)
                            .flatMap(saved -> registerTransaction(saved, "DEPOSIT", amount, commission,
                                    "Depósito en cuenta " + saved.getAccountNumber()).toSingleDefault(saved));
                })
                .doOnSuccess(a -> log.info("Depósito de {} en cuenta {}", amount, a.getAccountNumber()));
    }

    /** Retira un monto si hay saldo suficiente (incluida la comisión) y registra el movimiento. */
    @Override
    public Single<Account> withdraw(String id, BigDecimal amount) {
        return findById(id)
                .flatMap(account -> {
                    BigDecimal commission = applyMovement(account, amount, true);
                    return repository.save(account)
                            .flatMap(saved -> registerTransaction(saved, "WITHDRAWAL", amount, commission,
                                    "Retiro de cuenta " + saved.getAccountNumber()).toSingleDefault(saved));
                })
                .doOnSuccess(a -> log.info("Retiro de {} en cuenta {}", amount, a.getAccountNumber()));
    }

    /**
     * Transfiere a otra cuenta del banco (propia o de terceros) usando su número de cuenta.
     * La salida cuenta como movimiento de la cuenta origen; la entrada solo suma saldo al destino.
     */
    @Override
    public Single<Account> transfer(String sourceId, String targetAccountNumber, BigDecimal amount) {
        return findById(sourceId)
                .flatMap(source -> repository.findByAccountNumber(targetAccountNumber)
                        .switchIfEmpty(Single.error(new NotFoundException(
                                "Cuenta destino no encontrada: " + targetAccountNumber)))
                        .flatMap(target -> {
                            if (source.getId().equals(target.getId())) {
                                throw new BusinessException("SAME_ACCOUNT",
                                        "No se puede transferir a la misma cuenta");
                            }
                            String kind = source.getCustomerId().equals(target.getCustomerId())
                                    ? "propia" : "a terceros";
                            BigDecimal commission = applyMovement(source, amount, true);
                            target.setBalance(target.getBalance().add(amount));
                            return repository.save(source)
                                    .flatMap(savedSource -> repository.save(target)
                                            .flatMap(savedTarget -> registerTransaction(savedSource, "TRANSFER_OUT",
                                                    amount, commission, "Transferencia " + kind + " a "
                                                            + savedTarget.getAccountNumber())
                                                    .andThen(registerTransaction(savedTarget, "TRANSFER_IN",
                                                            amount, BigDecimal.ZERO, "Transferencia " + kind
                                                                    + " desde " + savedSource.getAccountNumber()))
                                                    .toSingleDefault(savedSource)));
                        }))
                .doOnSuccess(a -> log.info("Transferencia de {} desde cuenta {} a {}",
                        amount, a.getAccountNumber(), targetAccountNumber));
    }

    private AccountOpeningRule selectRule(CustomerType type) {
        return rules.stream()
                .filter(rule -> rule.supports(type))
                .findFirst()
                .orElseThrow(() -> new BusinessException("RULE_NOT_FOUND",
                        "Tipo de cliente no soportado: " + type));
    }

    /** VIP (ahorro) y PYME (corriente) necesitan una tarjeta de crédito activa al abrir la cuenta. */
    private Completable validateProfile(CustomerDto customer, Account account) {
        CustomerProfile profile = customer.profile() != null ? customer.profile() : CustomerProfile.STANDARD;
        account.setProfile(profile);
        boolean vipSavings = profile == CustomerProfile.VIP && account.getType() == AccountType.SAVINGS;
        boolean pymeChecking = profile == CustomerProfile.PYME && account.getType() == AccountType.CHECKING;
        if (!vipSavings && !pymeChecking) {
            return Completable.complete();
        }
        return creditClient.hasActiveCreditCard(customer.id())
                .flatMapCompletable(hasCard -> hasCard
                        ? Completable.complete()
                        : Completable.error(new BusinessException("CREDIT_CARD_REQUIRED",
                        "El perfil " + profile + " requiere una tarjeta de crédito activa para abrir esta cuenta")));
    }

    private Account initialize(Account account) {
        BigDecimal minimum = properties.minimumOpeningAmountFor(account.getType());
        if (account.getBalance().compareTo(minimum) < 0) {
            throw new BusinessException("MINIMUM_OPENING_AMOUNT",
                    "El monto mínimo de apertura para " + account.getType() + " es " + minimum);
        }
        account.setAccountNumber(generateAccountNumber());
        account.setCurrentPeriod(YearMonth.now().toString());
        account.setMonthlyMovementCount(0);
        account.setCreatedAt(LocalDateTime.now());
        switch (account.getType()) {
            case SAVINGS -> {
                account.setMaintenanceFee(BigDecimal.ZERO);
                account.setMonthlyMovementLimit(properties.savingsMonthlyMovementLimit());
                account.setAllowedDayOfMonth(null);
                if (account.getProfile() == CustomerProfile.VIP) {
                    account.setMinimumDailyAverage(properties.vipMinimumAverage());
                }
            }
            case CHECKING -> {
                account.setMaintenanceFee(account.getProfile() == CustomerProfile.PYME
                        ? BigDecimal.ZERO : properties.checkingMaintenanceFee());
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

    /**
     * Aplica un movimiento: valida límites, cobra comisión si ya se usaron las transacciones gratis
     * del mes y actualiza el saldo. Devuelve la comisión cobrada.
     */
    private BigDecimal applyMovement(Account account, BigDecimal amount, boolean outgoing) {
        String period = YearMonth.now().toString();
        if (!period.equals(account.getCurrentPeriod())) {
            account.setCurrentPeriod(period);
            account.setMonthlyMovementCount(0);
        }
        int count = account.getMonthlyMovementCount();
        validateMovementLimits(account, count);

        BigDecimal commission = count >= properties.freeTransactions() ? properties.commission() : BigDecimal.ZERO;
        BigDecimal newBalance = outgoing
                ? account.getBalance().subtract(amount).subtract(commission)
                : account.getBalance().add(amount).subtract(commission);
        if (newBalance.signum() < 0) {
            throw new BusinessException("INSUFFICIENT_BALANCE",
                    "Saldo insuficiente en la cuenta " + account.getAccountNumber());
        }
        if (outgoing && account.getMinimumDailyAverage() != null
                && newBalance.compareTo(account.getMinimumDailyAverage()) < 0) {
            throw new BusinessException("VIP_MINIMUM_BALANCE",
                    "La cuenta VIP debe mantener al menos " + account.getMinimumDailyAverage());
        }
        account.setBalance(newBalance);
        account.setMonthlyMovementCount(count + 1);
        return commission;
    }

    private void validateMovementLimits(Account account, int count) {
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
    }

    private String generateAccountNumber() {
        return "191-" + ThreadLocalRandom.current().nextInt(10_000_000, 100_000_000);
    }

    /** Envía el movimiento a transaction-service. */
    private Completable registerTransaction(Account account, String type, BigDecimal amount,
                                            BigDecimal commission, String description) {
        return transactionClient.register(new TransactionDto(
                account.getId(),
                "ACCOUNT",
                account.getCustomerId(),
                type,
                amount,
                commission,
                description));
    }
}
