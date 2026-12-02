package com.ipiloni.transactionledgerapp.config;

import com.ipiloni.transactionledgerapp.repository.UserRepository;
import com.ipiloni.transactionledgerapp.service.AuthService;
import com.ipiloni.transactionledgerapp.service.RecipientService;
import com.ipiloni.transactionledgerapp.service.TransactionService;
import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.http.MediaType;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The seeder is off in tests, so it is built here with the real services and run explicitly, with the
 * account application.yml ships (name, email and password), so those credentials must pass every rule.
 */
class DemoDataSeederIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private LedgerProperties shipped;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AuthService authService;
    @Autowired
    private RecipientService recipientService;
    @Autowired
    private TransactionService transactionService;

    private DemoDataSeeder seeder() {
        LedgerProperties.DemoData demo = shipped.demoData();
        LedgerProperties properties = new LedgerProperties(
                new LedgerProperties.DemoData(true, demo.fullName(), demo.email(), demo.password()));
        return new DemoDataSeeder(properties, userRepository, authService, recipientService, transactionService,
                jdbcTemplate);
    }

    private long count(String sql) {
        return jdbcTemplate.queryForObject(sql, Long.class);
    }

    @Test
    void createsTheDemoAccountWithItsHistoryOnceAndOnlyOnce() throws Exception {
        seeder().run(new DefaultApplicationArguments());
        seeder().run(new DefaultApplicationArguments());

        Set<String> payeeIbans = DemoDataSeeder.PAYEES.stream().map(DemoDataSeeder.Payee::iban).collect(Collectors.toSet());
        long toPayees = DemoDataSeeder.HISTORY.stream().filter(entry -> payeeIbans.contains(entry.iban())).count();
        assertThat(DemoDataSeeder.HISTORY).hasSizeGreaterThanOrEqualTo(50);
        assertThat(count("SELECT count(*) FROM users")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transactions")).isEqualTo(DemoDataSeeder.HISTORY.size());
        assertThat(count("SELECT count(*) FROM recipients")).isEqualTo(DemoDataSeeder.PAYEES.size());
        assertThat(count("SELECT count(*) FROM transactions WHERE counterparty_name IS NOT NULL")).isEqualTo(toPayees);
        assertThat(count("SELECT count(DISTINCT direction) FROM transactions")).isEqualTo(2);
        assertThat(count("SELECT count(DISTINCT currency) FROM transactions")).isGreaterThan(1);
        // Spread over about six months, all in the past, so the date filter has something to work with.
        assertThat(count("SELECT count(*) FROM transactions WHERE created_at > now()")).isZero();
        assertThat(count("SELECT count(*) FROM transactions WHERE created_at < now() - interval '150 days'")).isPositive();
        assertThat(count("SELECT count(DISTINCT date_trunc('month', created_at)) FROM transactions")).isGreaterThanOrEqualTo(6);

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(shipped.demoData().email(), shipped.demoData().password()))).andExpect(status().isOk());
    }
}
