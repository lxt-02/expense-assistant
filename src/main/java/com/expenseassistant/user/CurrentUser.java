package com.expenseassistant.user;

/** The user a web request acts for. Never taken from the request body (BR-01). */
public interface CurrentUser {

    Long id();
}
