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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The seeder is off in tests, so it is built here with the real services and run explicitly. */
class DemoDataSeederIntegrationTest extends AbstractIntegrationTest {

    private static final String EMAIL = "demo.user@example.com";
    private static final String DEMO_PASSWORD = "Ledger-Demo-2026";

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AuthService authService;
    @Autowired
    private RecipientService recipientService;
    @Autowired
    private TransactionService transactionService;

    private DemoDataSeeder seeder() {
        LedgerProperties properties = new LedgerProperties(
                new LedgerProperties.DemoData(true, "Demo User", EMAIL, DEMO_PASSWORD));
        return new DemoDataSeeder(properties, userRepository, authService, recipientService, transactionService);
    }

    private long count(String sql) {
        return jdbcTemplate.queryForObject(sql, Long.class);
    }

    @Test
    void createsTheDemoAccountWithItsHistoryOnceAndOnlyOnce() throws Exception {
        seeder().run(new DefaultApplicationArguments());
        seeder().run(new DefaultApplicationArguments());

        long payees = DemoDataSeeder.HISTORY.stream().filter(entry -> entry.payee() != null).count();
        assertThat(count("SELECT count(*) FROM users")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM transactions")).isEqualTo(DemoDataSeeder.HISTORY.size());
        assertThat(count("SELECT count(*) FROM recipients")).isEqualTo(payees);
        assertThat(count("SELECT count(*) FROM transactions WHERE counterparty_name IS NOT NULL")).isEqualTo(payees);
        assertThat(count("SELECT count(DISTINCT direction) FROM transactions")).isEqualTo(2);

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(EMAIL, DEMO_PASSWORD))).andExpect(status().isOk());
    }
}
