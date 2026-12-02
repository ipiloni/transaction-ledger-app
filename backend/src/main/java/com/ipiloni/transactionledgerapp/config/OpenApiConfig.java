package com.ipiloni.transactionledgerapp.config;

import com.ipiloni.transactionledgerapp.exception.ErrorCode;
import com.ipiloni.transactionledgerapp.exception.ErrorResponse;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "Transaction Ledger API",
        version = "v1",
        description = """
                Record and review financial transactions securely.

                **Authentication workflow:** `POST /api/v1/auth/register` creates an account, \
                `POST /api/v1/auth/login` returns a JWT; send it as `Authorization: Bearer <token>` \
                (use the *Authorize* button). Tokens expire after one hour by default.

                **Ownership:** every transaction belongs to the authenticated user. No endpoint accepts \
                a user id; data of other users is never visible (foreign ids return 404).

                **Errors:** every error has the same body: `code`, `statusCode`, `message`, `timestamp`, \
                plus `errors` (one entry per rejected field) when the error concerns specific fields. \
                Clients should branch on `code`. The `X-Request-Id` response header correlates a \
                request with server logs."""))
@SecurityScheme(name = OpenApiConfig.BEARER_AUTH, type = SecuritySchemeType.HTTP, scheme = "bearer",
        bearerFormat = "JWT")
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";
    private static final String ERROR_SCHEMA_REF = "#/components/schemas/ErrorResponse";

    /** Error responses every operation can produce, documented once instead of on each endpoint. */
    private static final Map<String, String> COMMON_ERRORS = new TreeMap<>(Map.of(
            "400", "Validation failed or malformed request (VALIDATION_FAILED, MALFORMED_REQUEST, INVALID_PARAMETER)",
            "429", "Rate limit exceeded (TOO_MANY_REQUESTS); see Retry-After",
            "500", "Unexpected error (INTERNAL_ERROR)",
            "503", "Database unavailable or circuit open (SERVICE_UNAVAILABLE); see Retry-After"));

    @Bean
    OpenApiCustomizer uniformErrorResponses() {
        return openApi -> {
            ResolvedSchema resolved = ModelConverters.getInstance()
                    .resolveAsResolvedSchema(new AnnotatedType(ErrorResponse.class));
            Schema<?> errorSchema = resolved.schema;
            Schema<?> codeProperty = (Schema<?>) errorSchema.getProperties().get("code");
            codeProperty.setDescription("Stable machine-readable error code. One of: " + errorCodes());
            resolved.referencedSchemas.forEach(openApi.getComponents()::addSchemas); // FieldViolation
            openApi.getComponents().addSchemas("ErrorResponse", errorSchema);
            markResponseFieldsRequired(openApi.getComponents());
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(this::addErrorResponses));
        };
    }

    /**
     * Response records always carry every field, so the contract says so: generated clients (the
     * frontend's TypeScript types) then get non-optional fields instead of guarding against absent ones.
     */
    private static void markResponseFieldsRequired(Components components) {
        components.getSchemas().forEach((name, raw) -> {
            Schema<?> schema = raw; // springdoc keeps its schemas in a raw map
            if (name.endsWith("Response") && schema.getProperties() != null) {
                schema.setRequired(schema.getProperties().keySet().stream()
                        .filter(field -> !OMITTED_WHEN_EMPTY.contains(field))
                        .toList());
            }
        });
    }

    /** Response fields left out when empty (@JsonInclude NON_EMPTY): ErrorResponse.errors. */
    private static final Set<String> OMITTED_WHEN_EMPTY = Set.of("errors");

    private void addErrorResponses(Operation operation) {
        ApiResponses responses = operation.getResponses();
        COMMON_ERRORS.forEach((status, description) -> responses.putIfAbsent(status, errorResponse(description)));
        if (operation.getSecurity() != null && !operation.getSecurity().isEmpty()) {
            responses.putIfAbsent("401", errorResponse("Missing, invalid or expired token (UNAUTHORIZED)"));
        }
        // Error bodies are documented with the shared schema even where an endpoint declared only a description.
        responses.forEach((status, response) -> {
            if (status.startsWith("4") || status.startsWith("5")) {
                response.setContent(errorContent());
            }
        });
    }

    private static ApiResponse errorResponse(String description) {
        return new ApiResponse().description(description).content(errorContent());
    }

    private static Content errorContent() {
        return new Content().addMediaType(APPLICATION_JSON_VALUE,
                new MediaType().schema(new Schema<ErrorResponse>().$ref(ERROR_SCHEMA_REF)));
    }

    private static String errorCodes() {
        return Arrays.stream(ErrorCode.values()).map(Enum::name).collect(Collectors.joining(", "));
    }
}
