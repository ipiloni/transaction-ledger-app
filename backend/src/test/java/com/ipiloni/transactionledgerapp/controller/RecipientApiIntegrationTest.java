package com.ipiloni.transactionledgerapp.controller;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Saved recipients: normalization, uniqueness, limits, ownership (BOLA) and their name in the history. */
class RecipientApiIntegrationTest extends AbstractIntegrationTest {

    private static final String RENT_IBAN = "GB82WEST12345698765432";

    private TestUser jane;

    @BeforeEach
    void setUpUser() throws Exception {
        jane = registerAndLogin("jane@example.com");
    }

    private ResultActions save(TestUser user, String name, String iban) throws Exception {
        return mockMvc.perform(post("/api/v1/recipients").header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"iban\":\"" + iban + "\"}"));
    }

    private ResultActions list(TestUser user) throws Exception {
        return mockMvc.perform(get("/api/v1/recipients").header("Authorization", user.bearer()));
    }

    private ResultActions remove(TestUser user, String id) throws Exception {
        return mockMvc.perform(delete("/api/v1/recipients/" + id).header("Authorization", user.bearer()));
    }

    @Test
    void savedRecipientsAreNormalizedAndListedByName() throws Exception {
        save(jane, "  Northside Lettings ", "gb82 west 1234 5698 7654 32")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.name").value("Northside Lettings"))
                .andExpect(jsonPath("$.iban").value(RENT_IBAN));
        save(jane, "Market Hall Grocers", "NL91ABNA0417164300").andExpect(status().isCreated());

        list(jane)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Market Hall Grocers"))
                .andExpect(jsonPath("$[1].name").value("Northside Lettings"));
    }

    @Test
    void theSameIbanCannotBeSavedTwiceButAnotherUserMaySaveIt() throws Exception {
        save(jane, "Rent", RENT_IBAN).andExpect(status().isCreated());
        save(jane, "Rent again", RENT_IBAN).andExpect(errorBody("RECIPIENT_ALREADY_SAVED", 409));

        TestUser bob = registerAndLogin("bob@example.com");
        save(bob, "My landlord", RENT_IBAN).andExpect(status().isCreated());
    }

    @Test
    void invalidNamesAndIbansAreRejected() throws Exception {
        save(jane, "", RENT_IBAN).andExpect(errorBody("VALIDATION_FAILED", 400));
        save(jane, "Rent", "GB00WEST12345698765432").andExpect(errorBody("VALIDATION_FAILED", 400));
        save(jane, "a".repeat(101), RENT_IBAN).andExpect(errorBody("VALIDATION_FAILED", 400));
        save(jane, "Line\\nbreak", RENT_IBAN).andExpect(errorBody("VALIDATION_FAILED", 400));
    }

    @Test
    void theNumberOfSavedRecipientsIsCapped() throws Exception {
        for (int i = 0; i < 100; i++) {
            jdbcTemplate.update("INSERT INTO recipients (id, user_id, name, iban, created_at) VALUES (?, ?, ?, ?, now())",
                    UUID.randomUUID(), jane.id(), "Payee " + i, "DE89370400440532" + String.format("%06d", i));
        }

        save(jane, "One too many", RENT_IBAN).andExpect(errorBody("RECIPIENT_LIMIT_REACHED", 422));
    }

    @Test
    void recipientsAreSeenAndDeletedOnlyByTheirOwner() throws Exception {
        String id = json(save(jane, "Rent", RENT_IBAN)).get("id").asString();
        TestUser mallory = registerAndLogin("mallory@example.com");

        list(mallory).andExpect(jsonPath("$.length()").value(0));
        remove(mallory, id).andExpect(errorBody("RECIPIENT_NOT_FOUND", 404));
        list(jane).andExpect(jsonPath("$.length()").value(1));

        remove(jane, id).andExpect(status().isNoContent());
        remove(jane, id).andExpect(errorBody("RECIPIENT_NOT_FOUND", 404));
        list(jane).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aTransactionWithASavedRecipientKeepsItsName() throws Exception {
        save(jane, "Northside Lettings", RENT_IBAN).andExpect(status().isCreated());

        createTransaction(jane, "{\"direction\":\"DEBIT\",\"amount\":450,\"currency\":\"EUR\",\"description\":\"Rent\","
                + "\"counterpartyIban\":\"" + RENT_IBAN + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.counterpartyName").value("Northside Lettings"));
        listTransactions(jane, "").andExpect(jsonPath("$.content[0].counterpartyName").value("Northside Lettings"));
    }

    @Test
    void recipientsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/recipients")).andExpect(errorBody("UNAUTHORIZED", 401));
        mockMvc.perform(delete("/api/v1/recipients/" + UUID.randomUUID())).andExpect(errorBody("UNAUTHORIZED", 401));
    }
}
