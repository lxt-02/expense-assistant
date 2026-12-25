package com.expenseassistant.zalo;

/** Sends one message to Zalo. Throws a runtime exception when Zalo did not accept it. */
public interface ZaloSender {

    void send(String chatId, String text);
}
