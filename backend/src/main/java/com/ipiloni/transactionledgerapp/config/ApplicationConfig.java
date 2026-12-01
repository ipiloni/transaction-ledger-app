package com.ipiloni.transactionledgerapp.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.type.LogicalType;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties({AppProperties.class, LedgerProperties.class})
public class ApplicationConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Strict JSON input: unknown properties (e.g. a smuggled "userId") are rejected, numbers or
     * booleans sent as strings (e.g. {@code "amount": "100"}) are not silently converted and enums
     * cannot be given as ordinals.
     */
    @Bean
    JsonMapperBuilderCustomizer strictJsonInput() {
        return builder -> {
            builder.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
            builder.enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS); // "direction": 1 must not mean CREDIT
            for (LogicalType type : new LogicalType[]{LogicalType.Float, LogicalType.Integer, LogicalType.Boolean}) {
                builder.withCoercionConfig(type, config -> config
                        .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail));
            }
        };
    }

    /** Refuses pathological payloads early: huge strings or numbers and deep nesting. */
    @Bean
    JsonFactoryBuilderCustomizer boundedJsonInput() {
        return builder -> builder.streamReadConstraints(StreamReadConstraints.builder()
                .maxStringLength(4_096)
                .maxNumberLength(64)
                .maxNestingDepth(10)
                .build());
    }
}
