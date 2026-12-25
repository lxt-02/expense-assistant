package com.expenseassistant.ledger;

public class EntryNotFoundException extends RuntimeException {

    public EntryNotFoundException() {
        super("Entry not found");
    }
}
