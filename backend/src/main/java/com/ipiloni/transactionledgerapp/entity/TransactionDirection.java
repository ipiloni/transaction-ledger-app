package com.ipiloni.transactionledgerapp.entity;

/**
 * Money flow from the account holder's point of view. Amounts are always positive;
 * the direction carries the sign.
 */
public enum TransactionDirection {
    /** Money leaving the account holder (outgoing payment). */
    DEBIT,
    /** Money arriving to the account holder (incoming payment). */
    CREDIT
}
