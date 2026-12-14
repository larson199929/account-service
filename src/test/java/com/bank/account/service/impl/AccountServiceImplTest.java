package com.bank.account.service.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.bank.account.service.rule.AccountOpeningRule;
import com.bank.account.service.rule.BusinessAccountRule;
import com.bank.account.service.rule.PersonalAccountRule;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.functions.Predicate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Pruebas unitarias del servicio de cuentas y sus reglas. */
@ExtendWith(MockitoExtension.class)
class AccountServiceImplTest {

    private static final CustomerDto PERSONAL =
            new CustomerDto("c1", CustomerType.PERSONAL, "Juan Perez", CustomerProfile.STANDARD);
    private static final CustomerDto BUSINESS =
            new CustomerDto("c2", CustomerType.BUSINESS, "Empresa SAC", CustomerProfile.STANDARD);
    private static final String CURRENT_PERIOD = YearMonth.now().toString();

    @Mock
    private AccountRepository repository;

    @Mock
    private CustomerClient customerClient;

    @Mock
    private TransactionClient transactionClient;

    @Mock
    private CreditClient creditClient;

    private AccountServiceImpl service;

    @BeforeEach
    void setUp() {
        List<AccountOpeningRule> rules =
                List.of(new PersonalAccountRule(repository), new BusinessAccountRule());
        AccountProperties properties = new AccountProperties(new BigDecimal("15.00"), 2,
                Map.of(AccountType.SAVINGS, new BigDecimal("50")), 3, new BigDecimal("2.00"),
                new BigDecimal("500"));
        service = new AccountServiceImpl(repository, customerClient, transactionClient, rules,
                properties, creditClient);
    }

    private static Predicate<Throwable> hasCode(String code) {
        return e -> e instanceof BusinessException be && code.equals(be.getCode());
    }

    private void saveReturnsArgument() {
        when(repository.save(any(Account.class)))
                .thenAnswer(invocation -> Single.just(invocation.getArgument(0)));
    }

    private Account newAccount(String customerId, AccountType type) {
        return Account.builder()
                .customerId(customerId)
                .type(type)
                .balance(new BigDecimal("100"))
                .holders(List.of())
                .build();
    }

    private Account savings(BigDecimal balance, int count, String period) {
        return Account.builder()
                .id("a1")
                .accountNumber("191-11111111")
                .customerId("c1")
                .type(AccountType.SAVINGS)
                .balance(balance)
                .monthlyMovementLimit(2)
                .monthlyMovementCount(count)
                .currentPeriod(period)
                .build();
    }

    @Test
    void create_personalSavings_whenFirst_isCreatedWithDefaults() {
        when(customerClient.findById("c1")).thenReturn(Single.just(PERSONAL));
        when(repository.countByCustomerIdAndType("c1", AccountType.SAVINGS))
                .thenReturn(Single.just(0L));
        saveReturnsArgument();

        service.create(newAccount("c1", AccountType.SAVINGS)).test()
                .assertValue(a -> a.getAccountNumber().startsWith("191-")
                        && a.getMaintenanceFee().signum() == 0
                        && a.getMonthlyMovementLimit() == 2
                        && a.getMonthlyMovementCount() == 0);
    }

    @Test
    void create_personalSavings_belowMinimumOpeningAmount_returnsError() {
        Account account = newAccount("c1", AccountType.SAVINGS);
        account.setBalance(new BigDecimal("10"));
        when(customerClient.findById("c1")).thenReturn(Single.just(PERSONAL));
        when(repository.countByCustomerIdAndType("c1", AccountType.SAVINGS))
                .thenReturn(Single.just(0L));

        service.create(account).test()
                .assertError(hasCode("MINIMUM_OPENING_AMOUNT"));
        verify(repository, never()).save(any());
    }

    @Test
    void create_personalSavings_whenAlreadyHasOne_returnsAccountLimit() {
        when(customerClient.findById("c1")).thenReturn(Single.just(PERSONAL));
        when(repository.countByCustomerIdAndType("c1", AccountType.SAVINGS))
                .thenReturn(Single.just(1L));

        service.create(newAccount("c1", AccountType.SAVINGS)).test()
                .assertError(hasCode("ACCOUNT_LIMIT"));
        verify(repository, never()).save(any());
    }

    @Test
    void create_personalFixedTerm_withoutAllowedDay_returnsError() {
        when(customerClient.findById("c1")).thenReturn(Single.just(PERSONAL));

        service.create(newAccount("c1", AccountType.FIXED_TERM)).test()
                .assertError(hasCode("ALLOWED_DAY_REQUIRED"));
    }

    @Test
    void create_businessSavings_returnsTypeNotAllowed() {
        when(customerClient.findById("c2")).thenReturn(Single.just(BUSINESS));

        service.create(newAccount("c2", AccountType.SAVINGS)).test()
                .assertError(hasCode("ACCOUNT_TYPE_NOT_ALLOWED"));
    }

    @Test
    void create_businessChecking_withoutHolders_returnsHolderRequired() {
        when(customerClient.findById("c2")).thenReturn(Single.just(BUSINESS));

        service.create(newAccount("c2", AccountType.CHECKING)).test()
                .assertError(hasCode("HOLDER_REQUIRED"));
    }

    @Test
    void create_businessChecking_withHolder_chargesMaintenanceFee() {
        Account account = newAccount("c2", AccountType.CHECKING);
        account.setHolders(List.of("Ana Torres"));
        when(customerClient.findById("c2")).thenReturn(Single.just(BUSINESS));
        saveReturnsArgument();

        service.create(account).test()
                .assertValue(a -> a.getMaintenanceFee().compareTo(new BigDecimal("15.00")) == 0
                        && a.getMonthlyMovementLimit() == null);
    }

    @Test
    void deposit_whenAllowed_updatesBalanceAndRegistersTransaction() {
        when(repository.findById("a1"))
                .thenReturn(Maybe.just(savings(new BigDecimal("100"), 0, CURRENT_PERIOD)));
        saveReturnsArgument();
        when(transactionClient.register(any(TransactionDto.class)))
                .thenReturn(Completable.complete());

        service.deposit("a1", new BigDecimal("50")).test()
                .assertValue(a -> a.getBalance().compareTo(new BigDecimal("150")) == 0
                        && a.getMonthlyMovementCount() == 1);
        verify(transactionClient).register(any(TransactionDto.class));
    }

    @Test
    void deposit_whenSavingsLimitReached_returnsError() {
        when(repository.findById("a1"))
                .thenReturn(Maybe.just(savings(new BigDecimal("100"), 2, CURRENT_PERIOD)));

        service.deposit("a1", new BigDecimal("50")).test()
                .assertError(hasCode("MOVEMENT_LIMIT_REACHED"));
    }

    @Test
    void deposit_whenNewMonth_resetsCounter() {
        when(repository.findById("a1"))
                .thenReturn(Maybe.just(savings(new BigDecimal("100"), 2, "2000-01")));
        saveReturnsArgument();
        when(transactionClient.register(any(TransactionDto.class)))
                .thenReturn(Completable.complete());

        service.deposit("a1", new BigDecimal("10")).test()
                .assertValue(a -> a.getMonthlyMovementCount() == 1
                        && CURRENT_PERIOD.equals(a.getCurrentPeriod()));
    }

    @Test
    void deposit_fixedTerm_onOtherDay_returnsDayNotAllowed() {
        int otherDay = LocalDate.now().getDayOfMonth() % 28 + 1;
        Account fixedTerm = savings(new BigDecimal("100"), 0, CURRENT_PERIOD);
        fixedTerm.setType(AccountType.FIXED_TERM);
        fixedTerm.setMonthlyMovementLimit(1);
        fixedTerm.setAllowedDayOfMonth(otherDay);
        when(repository.findById("a1")).thenReturn(Maybe.just(fixedTerm));

        service.deposit("a1", new BigDecimal("10")).test()
                .assertError(hasCode("DAY_NOT_ALLOWED"));
    }

    @Test
    void withdraw_whenInsufficientBalance_returnsError() {
        when(repository.findById("a1"))
                .thenReturn(Maybe.just(savings(new BigDecimal("100"), 0, CURRENT_PERIOD)));

        service.withdraw("a1", new BigDecimal("500")).test()
                .assertError(hasCode("INSUFFICIENT_BALANCE"));
        verify(repository, never()).save(any());
    }

    @Test
    void withdraw_whenAllowed_reducesBalance() {
        when(repository.findById("a1"))
                .thenReturn(Maybe.just(savings(new BigDecimal("100"), 0, CURRENT_PERIOD)));
        saveReturnsArgument();
        when(transactionClient.register(any(TransactionDto.class)))
                .thenReturn(Completable.complete());

        service.withdraw("a1", new BigDecimal("30")).test()
                .assertValue(a -> a.getBalance().compareTo(new BigDecimal("70")) == 0);
    }

    @Test
    void findById_whenMissing_returnsNotFound() {
        when(repository.findById("x")).thenReturn(Maybe.empty());

        service.findById("x").test().assertError(NotFoundException.class);
    }

    @Test
    void findByCustomerId_returnsAccounts() {
        when(repository.findByCustomerId("c1"))
                .thenReturn(Flowable.just(savings(BigDecimal.ONE, 0, CURRENT_PERIOD)));

        service.findByCustomerId("c1").test().assertValueCount(1);
    }

    @Test
    void update_changesHoldersButKeepsBalance() {
        Account changes = Account.builder().holders(List.of("Luis Diaz")).build();
        when(repository.findById("a1"))
                .thenReturn(Maybe.just(savings(new BigDecimal("100"), 0, CURRENT_PERIOD)));
        saveReturnsArgument();

        service.update("a1", changes).test()
                .assertValue(a -> a.getHolders().contains("Luis Diaz")
                        && a.getBalance().compareTo(new BigDecimal("100")) == 0);
    }

    @Test
    void delete_whenExists_deletesAccount() {
        Account account = savings(BigDecimal.ONE, 0, CURRENT_PERIOD);
        when(repository.findById("a1")).thenReturn(Maybe.just(account));
        when(repository.delete(account)).thenReturn(Completable.complete());

        service.delete("a1").test().assertComplete();
    }

    @Test
    void create_vipSavings_withoutCreditCard_returnsCreditCardRequired() {
        CustomerDto vip = new CustomerDto("c1", CustomerType.PERSONAL, "Ana Vip", CustomerProfile.VIP);
        when(customerClient.findById("c1")).thenReturn(Single.just(vip));
        when(repository.countByCustomerIdAndType("c1", AccountType.SAVINGS))
                .thenReturn(Single.just(0L));
        when(creditClient.hasActiveCreditCard("c1")).thenReturn(Single.just(false));

        service.create(newAccount("c1", AccountType.SAVINGS)).test()
                .assertError(hasCode("CREDIT_CARD_REQUIRED"));
        verify(repository, never()).save(any());
    }

    @Test
    void create_vipSavings_withCreditCard_setsMinimumDailyAverage() {
        CustomerDto vip = new CustomerDto("c1", CustomerType.PERSONAL, "Ana Vip", CustomerProfile.VIP);
        Account account = newAccount("c1", AccountType.SAVINGS);
        account.setBalance(new BigDecimal("1000"));
        when(customerClient.findById("c1")).thenReturn(Single.just(vip));
        when(repository.countByCustomerIdAndType("c1", AccountType.SAVINGS))
                .thenReturn(Single.just(0L));
        when(creditClient.hasActiveCreditCard("c1")).thenReturn(Single.just(true));
        saveReturnsArgument();

        service.create(account).test()
                .assertValue(a -> a.getProfile() == CustomerProfile.VIP
                        && a.getMinimumDailyAverage().compareTo(new BigDecimal("500")) == 0);
    }

    @Test
    void create_pymeChecking_withCreditCard_hasNoMaintenanceFee() {
        CustomerDto pyme = new CustomerDto("c2", CustomerType.BUSINESS, "Pyme SAC", CustomerProfile.PYME);
        Account account = newAccount("c2", AccountType.CHECKING);
        account.setHolders(List.of("Ana Torres"));
        when(customerClient.findById("c2")).thenReturn(Single.just(pyme));
        when(creditClient.hasActiveCreditCard("c2")).thenReturn(Single.just(true));
        saveReturnsArgument();

        service.create(account).test()
                .assertValue(a -> a.getMaintenanceFee().signum() == 0);
    }

    @Test
    void deposit_afterFreeTransactions_chargesCommission() {
        Account checking = savings(new BigDecimal("100"), 3, CURRENT_PERIOD);
        checking.setType(AccountType.CHECKING);
        checking.setMonthlyMovementLimit(null);
        when(repository.findById("a1")).thenReturn(Maybe.just(checking));
        saveReturnsArgument();
        when(transactionClient.register(any(TransactionDto.class)))
                .thenReturn(Completable.complete());

        service.deposit("a1", new BigDecimal("50")).test()
                .assertValue(a -> a.getBalance().compareTo(new BigDecimal("148.00")) == 0);
    }

    @Test
    void transfer_toThirdParty_movesBalanceAndRegistersBothMovements() {
        Account source = savings(new BigDecimal("100"), 0, CURRENT_PERIOD);
        Account target = savings(new BigDecimal("20"), 0, CURRENT_PERIOD);
        target.setId("a2");
        target.setAccountNumber("191-22222222");
        target.setCustomerId("c9");
        when(repository.findById("a1")).thenReturn(Maybe.just(source));
        when(repository.findByAccountNumber("191-22222222")).thenReturn(Maybe.just(target));
        saveReturnsArgument();
        when(transactionClient.register(any(TransactionDto.class)))
                .thenReturn(Completable.complete());

        service.transfer("a1", "191-22222222", new BigDecimal("30")).test()
                .assertValue(a -> a.getBalance().compareTo(new BigDecimal("70")) == 0);
        verify(transactionClient, org.mockito.Mockito.times(2)).register(any(TransactionDto.class));
    }

    @Test
    void transfer_whenTargetMissing_returnsNotFound() {
        when(repository.findById("a1"))
                .thenReturn(Maybe.just(savings(new BigDecimal("100"), 0, CURRENT_PERIOD)));
        when(repository.findByAccountNumber("191-00000000")).thenReturn(Maybe.empty());

        service.transfer("a1", "191-00000000", BigDecimal.TEN).test()
                .assertError(NotFoundException.class);
    }
}
