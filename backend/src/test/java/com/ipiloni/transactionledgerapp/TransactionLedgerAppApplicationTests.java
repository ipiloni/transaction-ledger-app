package com.ipiloni.transactionledgerapp;

import com.ipiloni.transactionledgerapp.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransactionLedgerAppApplicationTests extends AbstractIntegrationTest {

    @Test
    void contextLoads() {
        // The context starts against real PostgreSQL with schema.sql applied and ddl-auto=validate.
    }

    @Test
    void openApiDocumentIsPublicAndDescribesSecuredEndpoints() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/transactions")))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/transactions/{id}")))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/auth/login")))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/users/me")))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.statusCode").exists())
                .andExpect(jsonPath("$.paths['/api/v1/transactions'].get.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/transactions'].post.responses['422']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/register'].post.responses['401']").doesNotExist());
    }

    @Test
    void swaggerUiAndHealthArePublic() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() throws Exception {
        mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyResponseCarriesARequestId() throws Exception {
        mockMvc.perform(get("/actuator/health").header("X-Request-Id", "client-supplied-123"))
                .andExpect(header().string("X-Request-Id", "client-supplied-123"));
        mockMvc.perform(get("/actuator/health").header("X-Request-Id", "bad id\r\ninjected"))
                .andExpect(header().string("X-Request-Id",
                        org.hamcrest.Matchers.matchesPattern("^[0-9a-f-]{36}$")));
    }
}
