package com.ipiloni.transactionledgerapp.config;

import com.ipiloni.transactionledgerapp.dto.CreateRecipientRequest;
import com.ipiloni.transactionledgerapp.dto.CreateTransactionRequest;
import com.ipiloni.transactionledgerapp.dto.RegisterRequest;
import com.ipiloni.transactionledgerapp.entity.TransactionDirection;
import com.ipiloni.transactionledgerapp.repository.UserRepository;
import com.ipiloni.transactionledgerapp.service.AuthService;
import com.ipiloni.transactionledgerapp.service.RecipientService;
import com.ipiloni.transactionledgerapp.service.TransactionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Creates the demo account on startup, so the app can be tried without registering: a user, a few
 * saved recipients and about six months of history (salary, rent, bills, groceries and a few one-offs
 * in EUR, USD and GBP), enough to try the date filter, sorting, paging and the totals.
 *
 * <p>Users, recipients and transactions are created through the same services as real requests, so
 * the demo data obeys every rule (validation, password policy, idempotency). The only shortcut is the
 * date: the API always stamps a transaction with the current time, so each one is moved back to its
 * place in the history with a direct UPDATE right after it is recorded. Skipped when the email
 * already exists.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty(name = "ledger.demo-data.enabled")
public class DemoDataSeeder implements ApplicationRunner {

    /** A saved recipient of the demo account. */
    record Payee(String name, String iban) {
    }

    /** A demo movement, {@code daysAgo} days before startup at {@code hour}:00 UTC. */
    record Entry(int daysAgo, int hour, TransactionDirection direction, String amount, String currency,
                 String description, String iban) {
    }

    static final Payee EMPLOYER = new Payee("Acme Studio", "DE89370400440532013000");
    static final Payee LANDLORD = new Payee("Northside Lettings", "GB82WEST12345698765432");
    static final Payee GROCER = new Payee("Market Hall Grocers", "NL91ABNA0417164300");
    static final Payee GYM = new Payee("Pulse Gym", "FR1420041010050500013M02606");
    static final Payee MOBILE = new Payee("Brightline Mobile", "IE29AIBK93115212345678");
    static final Payee POWER = new Payee("City Power", "AT611904300234573201");
    static final List<Payee> PAYEES = List.of(EMPLOYER, LANDLORD, GROCER, GYM, MOBILE, POWER);

    private static final int MONTHS = 6;
    private static final String[] GROCERIES = {"62.35", "48.10", "71.80", "55.20", "39.95", "84.60", "58.75", "44.30",
        "67.15", "52.40", "76.05", "41.85", "63.90", "49.50", "88.25", "57.60", "45.15", "69.70"};
    private static final String[] POWER_BILLS = {"48.20", "52.75", "61.30", "70.90", "66.45", "58.10"};

    /** Oldest first: six monthly cycles plus a few one-offs, 52 entries in all. */
    static final List<Entry> HISTORY = history();

    private final LedgerProperties.DemoData demo;
    private final UserRepository userRepository;
    private final AuthService authService;
    private final RecipientService recipientService;
    private final TransactionService transactionService;
    private final JdbcTemplate jdbcTemplate;

    public DemoDataSeeder(LedgerProperties properties, UserRepository userRepository, AuthService authService,
                          RecipientService recipientService, TransactionService transactionService,
                          JdbcTemplate jdbcTemplate) {
        this.demo = properties.demoData();
        this.userRepository = userRepository;
        this.authService = authService;
        this.recipientService = recipientService;
        this.transactionService = transactionService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.existsByEmail(demo.email())) {
            log.debug("Demo account already present");
            return;
        }
        UUID owner = authService.register(new RegisterRequest(demo.fullName(), demo.email(), demo.password())).id();
        for (Payee payee : PAYEES) {
            recipientService.create(owner, new CreateRecipientRequest(payee.name(), payee.iban()));
        }
        Instant today = Instant.now().truncatedTo(ChronoUnit.DAYS);
        for (int i = 0; i < HISTORY.size(); i++) {
            Entry entry = HISTORY.get(i);
            UUID id = transactionService.create(owner, "demo-seed-" + i, new CreateTransactionRequest(
                    entry.direction(), new BigDecimal(entry.amount()), entry.currency(), entry.description(),
                    entry.iban())).transaction().id();
            Instant createdAt = today.minus(entry.daysAgo(), ChronoUnit.DAYS).plus(entry.hour(), ChronoUnit.HOURS);
            jdbcTemplate.update("UPDATE transactions SET created_at = ? WHERE id = ?", Timestamp.from(createdAt), id);
        }
        log.info("Demo account created id={} transactions={}", owner, HISTORY.size());
    }

    private static List<Entry> history() {
        List<Entry> entries = new ArrayList<>();
        for (int month = 0; month < MONTHS; month++) {
            int start = month * 30;
            entries.add(new Entry(start + 1, 9, TransactionDirection.CREDIT, "2850.00", "EUR", "Monthly salary",
                    EMPLOYER.iban()));
            entries.add(new Entry(start + 2, 10, TransactionDirection.DEBIT, "950.00", "EUR", "Flat rent",
                    LANDLORD.iban()));
            entries.add(new Entry(start + 5, 18, TransactionDirection.DEBIT, "29.90", "EUR", "Monthly membership",
                    GYM.iban()));
            entries.add(new Entry(start + 8, 8, TransactionDirection.DEBIT, "19.99", "EUR", "Mobile plan",
                    MOBILE.iban()));
            entries.add(new Entry(start + 12, 11, TransactionDirection.DEBIT, POWER_BILLS[month], "EUR",
                    "Electricity bill", POWER.iban()));
            for (int week = 0; week < 3; week++) {
                entries.add(new Entry(start + 3 + week * 9, 17 + week, TransactionDirection.DEBIT,
                        GROCERIES[month * 3 + week], "EUR", "Weekly groceries", GROCER.iban()));
            }
        }
        entries.add(new Entry(20, 15, TransactionDirection.CREDIT, "640.00", "EUR", "Freelance logo design",
                "ES9121000418450200051332"));
        entries.add(new Entry(45, 13, TransactionDirection.DEBIT, "120.00", "USD", "Online design course",
                "PL61109010140000071219812874"));
        entries.add(new Entry(75, 16, TransactionDirection.CREDIT, "35.50", "EUR", "Refund, headphones",
                "BE68539007547034"));
        entries.add(new Entry(110, 12, TransactionDirection.DEBIT, "84.00", "GBP", "Concert tickets, London",
                "GB29NWBK60161331926819"));
        entries.sort(Comparator.comparingInt(Entry::daysAgo).reversed());
        return List.copyOf(entries);
    }
}
