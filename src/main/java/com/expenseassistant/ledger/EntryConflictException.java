package com.expenseassistant.ledger;

public class EntryConflictException extends RuntimeException {

    public EntryConflictException(String message) {
        super(message);
    }
}
