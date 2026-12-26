package com.expenseassistant.zalo.api;

/** {@code code} is the error code of Zalo or the HTTP status, 0 when there was no answer. */
class ZaloApiException extends RuntimeException {

    private final int code;

    ZaloApiException(int code, String message) {
        super(message);
        this.code = code;
    }

    int getCode() {
        return code;
    }
}
