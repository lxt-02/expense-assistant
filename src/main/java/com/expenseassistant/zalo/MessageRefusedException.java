package com.expenseassistant.zalo;

/** Zalo will never accept this message, so it is not sent again. */
public class MessageRefusedException extends RuntimeException {

    public MessageRefusedException(String message) {
        super(message);
    }
}
