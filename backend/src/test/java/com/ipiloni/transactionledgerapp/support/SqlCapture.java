package com.ipiloni.transactionledgerapp.support;

import org.hibernate.resource.jdbc.spi.StatementInspector;

import java.util.ArrayList;
import java.util.List;

/**
 * Records the SQL Hibernate sends while a block runs, so tests can check the statements the application
 * really executes (how many, and their query plans) instead of hand-written copies. Registered for every
 * test through application-test.yml; it records nothing outside {@link #during}. Per thread, so the
 * statements of other threads never mix in.
 */
public class SqlCapture implements StatementInspector {

    private static final ThreadLocal<List<String>> CAPTURED = new ThreadLocal<>();

    @FunctionalInterface
    public interface Action {
        void run() throws Exception;
    }

    @Override
    public String inspect(String sql) {
        List<String> captured = CAPTURED.get();
        if (captured != null) {
            captured.add(sql);
        }
        return sql;
    }

    /** The statements Hibernate prepared while {@code action} ran, in order. */
    public static List<String> during(Action action) throws Exception {
        List<String> captured = new ArrayList<>();
        CAPTURED.set(captured);
        try {
            action.run();
        } finally {
            CAPTURED.remove();
        }
        return List.copyOf(captured);
    }
}
