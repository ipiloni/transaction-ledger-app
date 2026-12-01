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
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Creates the demo account on startup, so the app can be tried without registering: a user, a few
 * saved recipients and a short history. It goes through the same services as real requests, so the
 * demo data obeys every rule (validation, password policy, idempotency). Skipped when the email
 * already exists.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty(name = "ledger.demo-data.enabled")
public class DemoDataSeeder implements ApplicationRunner {

    /** A demo movement; {@code payee} is non-null when the counterparty is also saved as a recipient. */
    record Entry(TransactionDirection direction, String amount, String currency, String description, String iban,
                 String payee) {
    }

    static final List<Entry> HISTORY = List.of(
            new Entry(TransactionDirection.CREDIT, "2850.00", "EUR", "Salary, November", "DE89370400440532013000", "Acme Studio"),
            new Entry(TransactionDirection.DEBIT, "450.00", "EUR", "Flat rent, December", "GB82WEST12345698765432", "Northside Lettings"),
            new Entry(TransactionDirection.DEBIT, "62.35", "EUR", "Weekly groceries", "NL91ABNA0417164300", "Market Hall Grocers"),
            new Entry(TransactionDirection.DEBIT, "29.90", "EUR", "Monthly membership", "FR1420041010050500013M02606", "Pulse Gym"),
            new Entry(TransactionDirection.DEBIT, "120.00", "USD", "Online design course", "ES9121000418450200051332", null));

    private final LedgerProperties.DemoData demo;
    private final UserRepository userRepository;
    private final AuthService authService;
    private final RecipientService recipientService;
    private final TransactionService transactionService;

    public DemoDataSeeder(LedgerProperties properties, UserRepository userRepository, AuthService authService,
                          RecipientService recipientService, TransactionService transactionService) {
        this.demo = properties.demoData();
        this.userRepository = userRepository;
        this.authService = authService;
        this.recipientService = recipientService;
        this.transactionService = transactionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.existsByEmail(demo.email())) {
            log.debug("Demo account already present");
            return;
        }
        UUID owner = authService.register(new RegisterRequest(demo.fullName(), demo.email(), demo.password())).id();
        for (Entry entry : HISTORY) {
            if (entry.payee() != null) {
                recipientService.create(owner, new CreateRecipientRequest(entry.payee(), entry.iban()));
            }
        }
        for (int i = 0; i < HISTORY.size(); i++) {
            Entry entry = HISTORY.get(i);
            transactionService.create(owner, "demo-seed-" + i, new CreateTransactionRequest(entry.direction(),
                    new BigDecimal(entry.amount()), entry.currency(), entry.description(), entry.iban()));
        }
        log.info("Demo account created id={}", owner);
    }
}
