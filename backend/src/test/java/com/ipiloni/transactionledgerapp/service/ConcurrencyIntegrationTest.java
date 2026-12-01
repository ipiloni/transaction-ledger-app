package com.ipiloni.transactionledgerapp.service;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Races resolved by database constraints rather than application locks. */
class ConcurrencyIntegrationTest extends AbstractIntegrationTest {

    private static final int THREADS = 8;

    /** Starts all tasks at the same instant to maximize contention. */
    private List<MockHttpServletResponse> runConcurrently(List<Callable<MockHttpServletResponse>> tasks)
            throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (Callable<MockHttpServletResponse> task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get());
            }
            return responses;
        }
    }

    @Test
    void simultaneousRegistrationsWithTheSameEmailCreateExactlyOneUser() throws Exception {
        List<Callable<MockHttpServletResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                    .content(registration("race@example.com", PASSWORD))).andReturn().getResponse());
        }

        List<MockHttpServletResponse> responses = runConcurrently(tasks);

        assertThat(responses).extracting(MockHttpServletResponse::getStatus)
                .containsOnly(201, 409)
                .filteredOn(status -> status == 201).hasSize(1);
        assertThat(responses).filteredOn(response -> response.getStatus() == 409)
                .allSatisfy(response -> assertThat(response.getContentAsString()).contains("EMAIL_ALREADY_REGISTERED"));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(1);
    }

    @Test
    void concurrentCreationsByDifferentUsersStayIsolated() throws Exception {
        TestUser alice = registerAndLogin("alice@example.com");
        TestUser bob = registerAndLogin("bob@example.com");
        List<Callable<MockHttpServletResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            TestUser user = i % 2 == 0 ? alice : bob;
            tasks.add(() -> createTransaction(user, transactionJson("1", "EUR")).andReturn().getResponse());
        }

        List<MockHttpServletResponse> responses = runConcurrently(tasks);

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(201);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions WHERE user_id = ?", Long.class,
                alice.id())).isEqualTo(THREADS / 2);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions WHERE user_id = ?", Long.class,
                bob.id())).isEqualTo(THREADS / 2);
    }

    @Test
    void concurrentRetriesWithTheSameIdempotencyKeyCreateOneTransaction() throws Exception {
        TestUser alice = registerAndLogin("alice@example.com");
        List<Callable<MockHttpServletResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> mockMvc.perform(post("/api/v1/transactions").header("Authorization", alice.bearer())
                            .header("Idempotency-Key", "concurrent-key-1").contentType(MediaType.APPLICATION_JSON)
                            .content(transactionJson("42", "EUR")))
                    .andReturn().getResponse());
        }

        List<MockHttpServletResponse> responses = runConcurrently(tasks);

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(201, 200)
                .filteredOn(status -> status == 201).hasSize(1);
        List<String> ids = new ArrayList<>();
        for (MockHttpServletResponse response : responses) {
            ids.add(jsonMapper.readTree(response.getContentAsString()).get("id").asString());
        }
        assertThat(ids).containsOnly(ids.getFirst());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Long.class)).isEqualTo(1);
    }
}
